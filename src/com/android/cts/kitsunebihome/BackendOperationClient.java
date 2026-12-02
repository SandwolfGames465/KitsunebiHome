package com.android.cts.kitsunebihome;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import java.io.Closeable;
import java.util.concurrent.*;

/** Pinned Binder client. No discovery, authorization, retry, rebind or provider fallback.
 * Binder transaction interruption is not assumed effective: one worker, no queue,
 * connection invalidation on any ambiguous result, separate bounded cancellation worker.
 */
final class BackendOperationClient implements Closeable,IBinder.DeathRecipient {
    interface Deadline {long milliseconds(BackendOperations.Request request);}
    private static final ThreadFactory THREADS=new ThreadFactory(){
        public Thread newThread(Runnable r){Thread t=new Thread(r,"typed-backend-binder");t.setDaemon(true);return t;}
    };
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(),THREADS);
    private final ThreadPoolExecutor canceller=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(),THREADS);
    private final IBinder remote;
    private final Deadline deadline;
    private boolean closed;
    private Pending active;
    BackendOperationClient(IBinder binder)throws RemoteException{
        this(binder,new Deadline(){public long milliseconds(BackendOperations.Request r){return r.timeoutMs();}});
    }
    BackendOperationClient(IBinder binder,Deadline d)throws RemoteException{
        if(binder==null||d==null)throw new IllegalArgumentException();
        remote=binder;deadline=d;
        try{remote.linkToDeath(this,0);}
        catch(RemoteException e){closed=true;worker.shutdownNow();canceller.shutdownNow();throw e;}
    }
    BackendOperations.Reply execute(final BackendOperations.Request request){
        if(request==null)return reply(BackendOperations.Outcome.REFUSED,false);
        long ms=Math.min(request.timeoutMs(),deadline.milliseconds(request));
        if(ms<=0)return reply(BackendOperations.Outcome.REFUSED,false);
        final Pending pending=new Pending(request);
        synchronized(this){
            if(closed)return reply(BackendOperations.Outcome.REFUSED,false);
            if(active!=null)return reply(BackendOperations.Outcome.BUSY,false);
            active=pending;
            try{pending.future=worker.submit(pending);}
            catch(RejectedExecutionException busy){active=null;return reply(BackendOperations.Outcome.BUSY,false);}
        }
        try{return pending.future.get(ms,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){close();return reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,pending.dispatched);}
        catch(InterruptedException e){Thread.currentThread().interrupt();close();return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,pending.dispatched);}
        catch(CancellationException|ExecutionException e){close();return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,pending.dispatched);}
        finally{synchronized(this){if(pending.finished&&active==pending)active=null;}}
    }
    public void binderDied(){invalidate(false);}
    public void close(){invalidate(true);}
    private void invalidate(boolean cancelRemote){
        Pending p;
        synchronized(this){if(closed)return;closed=true;p=active;}
        if(p!=null&&p.future!=null)p.future.cancel(true);
        try{remote.unlinkToDeath(this,0);}catch(RuntimeException ignored){}
        if(cancelRemote)try{
            canceller.execute(new Runnable(){public void run(){
                Parcel data=Parcel.obtain(),response=Parcel.obtain();
                try{
                    if(!remote.isBinderAlive())return;
                    data.writeInterfaceToken(BackendOperationWire.DESCRIPTOR);
                    remote.transact(BackendOperationBinder.CANCEL,data,response,0);
                    // Cancellation is a best-effort request, never completion evidence.
                }catch(Exception ignored){}finally{data.recycle();response.recycle();}
            }});
        }catch(RejectedExecutionException ignored){}
        worker.shutdownNow();canceller.shutdown();
    }
    private static BackendOperations.Reply reply(BackendOperations.Outcome o,boolean sent){
        return new BackendOperations.Reply(o,sent,null,new byte[0]);
    }
    private final class Pending implements Callable<BackendOperations.Reply>{
        final BackendOperations.Request request;
        volatile boolean dispatched,finished;
        volatile Future<BackendOperations.Reply> future;
        Pending(BackendOperations.Request r){request=r;}
        public BackendOperations.Reply call(){
            Parcel data=Parcel.obtain(),response=Parcel.obtain();
            try{
                BackendOperationWire.writeRequest(data,request);
                synchronized(BackendOperationClient.this){
                    if(closed)return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,false);
                    // Mark immediately before handing control to Binder. No mid-call backend switch.
                    dispatched=true;
                }
                if(!remote.transact(BackendOperationBinder.EXECUTE,data,response,0)){
                    invalidate(false);return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,true);
                }
                BackendOperations.Reply result=BackendOperationWire.readReply(response);
                if(result.requiresReconciliation())invalidate(false);
                synchronized(BackendOperationClient.this){
                    if(closed)return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,true);
                }
                return result;
            }catch(Exception|LinkageError failure){
                invalidate(false);return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,dispatched);
            }finally{
                data.recycle();response.recycle();finished=true;
                synchronized(BackendOperationClient.this){if(active==this)active=null;}
            }
        }
    }
}
