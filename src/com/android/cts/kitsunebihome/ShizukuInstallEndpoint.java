package com.android.cts.kitsunebihome;

import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;

/** Fixed-command installer host. No Binder export, binding or authorization entry point. */
final class ShizukuInstallEndpoint implements Closeable {
    interface ProcessFactory {Process start(String[] argv)throws IOException;}
    private static final ThreadFactory THREADS=new ThreadFactory(){
        public Thread newThread(Runnable r){Thread t=new Thread(r,"typed-install-host");t.setDaemon(true);return t;}
    };
    private final ThreadPoolExecutor worker=pool(),reader=pool(),reaper=pool();
    private final ProcessFactory factory;
    private final int user;
    private final long timeout;
    private final BackendOperationTarget target;
    private boolean closed,busy;
    private Run active;
    private static ThreadPoolExecutor pool(){
        return new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new SynchronousQueue<Runnable>(),THREADS);
    }
    ShizukuInstallEndpoint(BackendOperationTarget t){
        this(new ProcessFactory(){public Process start(String[] args)throws IOException{
            return new ProcessBuilder(args).redirectErrorStream(true).start();
        }},requireHost(t),UpdaterShellTransport.TIMEOUT_MS,t);
    }
    private static int requireHost(BackendOperationTarget t){
        if(t==null||t.hosting!=BackendOperationTarget.Hosting.SHIZUKU||!t.executionIdentityMatches())
            throw new SecurityException("Verified Shizuku host required");
        return t.userId;
    }
    /** Package-private deterministic process seam. Never obtained from Binder metadata. */
    ShizukuInstallEndpoint(ProcessFactory f,int u,long ms){this(f,u,ms,null);}
    private ShizukuInstallEndpoint(ProcessFactory f,int u,long ms,BackendOperationTarget t){
        if(f==null||u<0||u>21474||ms<1||ms>UpdaterShellTransport.TIMEOUT_MS)throw new IllegalArgumentException();
        factory=f;user=u;timeout=ms;target=t;
    }
    boolean boundTo(BackendOperationTarget t){return t!=null&&target==t&&t.executionIdentityMatches();}
    static String[] argv(UpdaterShell.Operation operation,int user){
        if(user<0||user>21474)throw new IllegalArgumentException("Invalid target user");
        UpdaterShell.Operation op=UpdaterShell.Operation.decode(operation.wireId(),operation.size,operation.session);
        String[] args=op.args();
        String[] result=new String[args.length+1+(op.kind==UpdaterShell.Kind.CREATE?2:0)];
        result[0]="/system/bin/pm";System.arraycopy(args,0,result,1,args.length);
        if(op.kind==UpdaterShell.Kind.CREATE){
            result[result.length-2]="--user";result[result.length-1]=Integer.toString(user);
        }
        return result;
    }
    UpdaterShell.Reply execute(ShizukuInstallWire.Request request){
        if(request==null)return unknown();
        final Run run;
        synchronized(this){
            if(closed||busy||target!=null&&!target.executionIdentityMatches())return unknown();
            busy=true;run=new Run(request);active=run;
            try{run.future=worker.submit(run);}catch(RejectedExecutionException unavailable){
                busy=false;active=null;return unknown();
            }
        }
        try{return run.future.get(timeout,TimeUnit.MILLISECONDS);}
        catch(InterruptedException stopped){Thread.currentThread().interrupt();close();return unknown();}
        catch(ExecutionException|CancellationException|TimeoutException failed){close();return unknown();}
        finally{synchronized(this){if(run.finished&&active==run){active=null;busy=false;}}}
    }
    private static UpdaterShell.Reply unknown(){return new UpdaterShell.Reply("",false);}
    public void close(){
        final Run run;
        synchronized(this){if(closed)return;closed=true;run=active;}
        if(run!=null){
            if(run.future!=null)run.future.cancel(true);
            try{reaper.execute(new Runnable(){public void run(){run.dispose();}});}
            catch(RejectedExecutionException ignored){}
        }
        worker.shutdownNow();reader.shutdownNow();reaper.shutdown();
    }
    private final class Run implements Callable<UpdaterShell.Reply>{
        final ShizukuInstallWire.Request request;
        volatile Process process;
        volatile boolean finished;
        volatile Future<UpdaterShell.Reply> future;
        Run(ShizukuInstallWire.Request r){request=r;}
        void dispose(){
            Process p=process;
            if(p!=null){p.destroy();try{p.getOutputStream().close();}catch(IOException ignored){}
                try{p.getInputStream().close();}catch(IOException ignored){}}
            try{request.close();}catch(IOException ignored){}
        }
        public UpdaterShell.Reply call(){
            Future<String> output=null;
            try{
                synchronized(ShizukuInstallEndpoint.this){if(closed)return unknown();}
                final Process p=factory.start(argv(request.operation,user));process=p;
                synchronized(ShizukuInstallEndpoint.this){if(closed){p.destroy();return unknown();}}
                output=reader.submit(new Callable<String>(){public String call()throws Exception{
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                    try(InputStream in=p.getInputStream()){
                        byte[] buffer=new byte[4096];int n;
                        while((n=in.read(buffer))!=-1){
                            if(n==0||n>UpdaterShell.OUTPUT_LIMIT-bytes.size())throw new IOException("Unbounded installer output");
                            bytes.write(buffer,0,n);
                        }
                    }
                    return bytes.toString("UTF-8");
                }});
                try(OutputStream stdin=p.getOutputStream()){
                    if(request.input!=null){
                        try(InputStream input=new android.os.ParcelFileDescriptor.AutoCloseInputStream(request.input)){
                            byte[] b=new byte[32768];long count=0;int n;
                            while((n=input.read(b))!=-1){
                                if(n==0||n>request.operation.size-count)throw new IOException("Invalid install stream size");
                                stdin.write(b,0,n);count+=n;
                            }
                            if(count!=request.operation.size)throw new IOException("Truncated install stream");
                        }
                    }
                }
                int code=p.waitFor();String text=output.get();
                synchronized(ShizukuInstallEndpoint.this){if(closed)return unknown();}
                return new UpdaterShell.Reply(text,code==0);
            }catch(InterruptedException stopped){Thread.currentThread().interrupt();return unknown();}
            catch(Exception failure){return unknown();}
            finally{
                if(output!=null)output.cancel(true);
                dispose();finished=true;
                synchronized(ShizukuInstallEndpoint.this){if(active==this){busy=false;active=null;}}
            }
        }
    }
}
