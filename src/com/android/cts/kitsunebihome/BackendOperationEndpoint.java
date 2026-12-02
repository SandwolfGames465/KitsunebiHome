package com.android.cts.kitsunebihome;

import java.io.*;
import java.util.concurrent.*;

/** Own-process typed endpoint, not a root authorizer or an IPC export.
 * Its process inherits endpoint identity. App UID alone confers no privileges.
 * One worker, no queue, bounded capture. Timed-out work never grows a replacement worker.
 */
final class BackendOperationEndpoint implements Closeable {
    interface ProcessFactory { Process start(BackendOperations.Request request)throws IOException; }
    interface Deadline { long milliseconds(BackendOperations.Request request); }
    private static final ThreadFactory THREADS=new ThreadFactory(){
        public Thread newThread(Runnable r){Thread t=new Thread(r,"typed-backend-operation");t.setDaemon(true);return t;}
    };
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(),THREADS);
    private final ThreadPoolExecutor killer=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(),THREADS);
    private final ProcessFactory factory;
    private final Deadline deadline;
    private final BackendOperations.Capabilities capabilities;
    private final BackendOperationTarget target;
    private Run current;
    private boolean closed;

    /** Production own-process endpoint does not acquire another identity. */
    BackendOperationEndpoint(BackendOperations.Capabilities caps){
        this(caps,ownFactory(),fixedDeadline(),null);
    }
    /** Future service host supplies only a locally verified immutable target. */
    BackendOperationEndpoint(BackendOperations.Capabilities caps,BackendOperationTarget target){
        this(caps,targetFactory(target),fixedDeadline(),target);
    }
    private static ProcessFactory ownFactory(){
        int uid=android.os.Process.myUid(),appId=uid%100000;
        if(uid<0||appId<10000||appId>19999)throw new SecurityException("Own ordinary app process required");
        return new ProcessFactory(){public Process start(BackendOperations.Request r)throws IOException{
            return new ProcessBuilder(r.argv()).redirectErrorStream(true).start();
        }};
    }
    private static ProcessFactory targetFactory(final BackendOperationTarget target){
        if(target==null||!target.executionIdentityMatches())throw new SecurityException("Verified host required");
        return new ProcessFactory(){public Process start(BackendOperations.Request r)throws IOException{
            return new ProcessBuilder(r.argvForVerifiedTarget(target)).redirectErrorStream(true).start();
        }};
    }
    private static Deadline fixedDeadline(){
        return new Deadline(){public long milliseconds(BackendOperations.Request r){return r.timeoutMs();}};
    }
    /** Package-private test seam; never wire-facing or accepted as a verified host binding. */
    BackendOperationEndpoint(BackendOperations.Capabilities caps,ProcessFactory f,Deadline d){
        this(caps,f,d,null);
    }
    private BackendOperationEndpoint(BackendOperations.Capabilities caps,ProcessFactory f,Deadline d,BackendOperationTarget t){
        if(caps==null||f==null||d==null)throw new IllegalArgumentException();
        capabilities=caps;factory=f;deadline=d;target=t;
    }
    boolean boundTo(BackendOperationTarget t){return t!=null&&target==t&&t.executionIdentityMatches();}
    BackendOperations.Reply execute(final BackendOperations.Request request){
        if(target!=null&&!target.executionIdentityMatches()){close();return reply(BackendOperations.Outcome.REFUSED,false,null,new byte[0]);}
        if(request==null)return reply(BackendOperations.Outcome.REFUSED,false,null,new byte[0]);
        if(!capabilities.supports(request))return reply(BackendOperations.Outcome.UNSUPPORTED,false,null,new byte[0]);
        final long limit=Math.min(request.timeoutMs(),deadline.milliseconds(request));
        if(limit<=0)return reply(BackendOperations.Outcome.REFUSED,false,null,new byte[0]);
        final Run run=new Run(request);
        synchronized(this){
            if(closed)return reply(BackendOperations.Outcome.REFUSED,false,null,new byte[0]);
            if(current!=null)return reply(BackendOperations.Outcome.BUSY,false,null,new byte[0]);
            current=run;
            try { run.future=worker.submit(run); }
            catch(RejectedExecutionException busy){
                current=null;return reply(BackendOperations.Outcome.BUSY,false,null,new byte[0]);
            }
        }
        try {return run.future.get(limit,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){return run.abort(BackendOperations.Outcome.TIMED_OUT_UNKNOWN);}
        catch(InterruptedException e){Thread.currentThread().interrupt();return run.abort(BackendOperations.Outcome.DISCONNECTED_UNKNOWN);}
        catch(CancellationException|ExecutionException e){return run.abort(BackendOperations.Outcome.DISCONNECTED_UNKNOWN);}
        finally {
            // The worker, not Future.isDone(), releases ownership. Interrupted work may still run.
            synchronized(this){if(run.finished&&current==run)current=null;}
        }
    }
    /** Cancellation terminates only this owned process and invalidates this endpoint.
     * It is not transaction cancellation evidence. No replacement backend may be inferred. */
    public void close(){
        Run run;
        synchronized(this){closed=true;run=current;}
        if(run!=null)run.abort(BackendOperations.Outcome.DISCONNECTED_UNKNOWN);
        worker.shutdownNow();
        killer.shutdown();
    }
    private BackendOperations.Reply disconnected(boolean sent){
        synchronized(this){closed=true;}
        return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,sent,null,new byte[0]);
    }
    private static BackendOperations.Reply reply(BackendOperations.Outcome o,boolean sent,Integer code,byte[] out){
        return new BackendOperations.Reply(o,sent,code,out);
    }
    private final class Run implements Callable<BackendOperations.Reply> {
        final BackendOperations.Request request;
        Future<BackendOperations.Reply> future;
        Process process;
        boolean stopped,dispatched;
        volatile boolean finished;
        Run(BackendOperations.Request r){request=r;}
        synchronized BackendOperations.Reply abort(BackendOperations.Outcome reason){
            stopped=true;
            synchronized(BackendOperationEndpoint.this){closed=true;}
            final Process owned=process;
            if(owned!=null)try{
                killer.execute(new Runnable(){public void run(){owned.destroy();}});
            }catch(RejectedExecutionException ignored){}
            if(future!=null)future.cancel(true);
            return reply(reason,dispatched,null,new byte[0]);
        }
        public BackendOperations.Reply call(){
            try{
                synchronized(this){
                    if(stopped)return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,false,null,new byte[0]);
                    // Creation may dispatch before start() returns. Treat that interval as unknown.
                    dispatched=true;
                }
                Process started=factory.start(request);
                synchronized(this){process=started;if(stopped){started.destroy();return disconnected(true);}}
                started.getOutputStream().close(); // these typed operations have no stdin
                ByteArrayOutputStream captured=new ByteArrayOutputStream();
                try(InputStream in=started.getInputStream()){
                    byte[] buffer=new byte[4096];int n;
                    while((n=in.read(buffer))!=-1){
                        if(n==0)throw new IOException("No output progress");
                        if(n>BackendOperations.MAX_OUTPUT_BYTES-captured.size()){
                            started.destroy();
                            return disconnected(true);
                        }
                        captured.write(buffer,0,n);
                        synchronized(this){if(stopped)return disconnected(true);}
                    }
                }
                int code=started.waitFor();
                synchronized(this){
                    if(stopped)return disconnected(true);
                }
                return reply(BackendOperations.Outcome.COMPLETED,true,code,captured.toByteArray());
            }catch(Exception failure){
                boolean sent;synchronized(this){sent=dispatched;}
                return disconnected(sent);
            }finally{
                synchronized(this){if(process!=null)process.destroy();}
                finished=true;
                synchronized(BackendOperationEndpoint.this){if(current==this)current=null;}
            }
        }
    }
}
