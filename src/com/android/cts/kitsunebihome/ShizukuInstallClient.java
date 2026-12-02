package com.android.cts.kitsunebihome;

import android.os.*;
import java.io.*;
import java.util.concurrent.*;

/** Pinned installer Binder and pipe workers. No lookup, binding, authorization or retry. */
final class ShizukuInstallClient implements Closeable,IBinder.DeathRecipient {
    private static final ThreadFactory THREADS=new ThreadFactory(){
        public Thread newThread(Runnable r){Thread t=new Thread(r,"typed-install-client");t.setDaemon(true);return t;}
    };
    private static ThreadPoolExecutor pool(){
        return new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new SynchronousQueue<Runnable>(),THREADS);
    }
    private final ThreadPoolExecutor worker=pool(),feeder=pool(),canceller=pool();
    private final IBinder remote;
    private final long timeout;
    private boolean closed;
    private Pending active;
    ShizukuInstallClient(IBinder b)throws RemoteException{this(b,UpdaterShellTransport.TIMEOUT_MS);}
    ShizukuInstallClient(IBinder b,long ms)throws RemoteException{
        if(b==null||ms<1||ms>UpdaterShellTransport.TIMEOUT_MS)throw new IllegalArgumentException();
        remote=b;timeout=ms;
        try{b.linkToDeath(this,0);}catch(RemoteException e){closed=true;worker.shutdownNow();feeder.shutdownNow();canceller.shutdownNow();throw e;}
    }
    UpdaterShell.Reply execute(UpdaterShell.Operation operation,InputStream input){
        if(operation==null||(operation.kind==UpdaterShell.Kind.WRITE)!=(input!=null))return unknown();
        final Pending pending=new Pending(operation,input);
        synchronized(this){
            if(closed||active!=null)return unknown();
            active=pending;
            try{pending.future=worker.submit(pending);}
            catch(RejectedExecutionException busy){active=null;return unknown();}
        }
        try{return pending.future.get(timeout,TimeUnit.MILLISECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();close();return unknown();}
        catch(ExecutionException|TimeoutException|CancellationException e){close();return unknown();}
        finally{synchronized(this){if(pending.finished&&active==pending)active=null;}}
    }
    private static UpdaterShell.Reply unknown(){return new UpdaterShell.Reply("",false);}
    public void binderDied(){invalidate(false);}
    public void close(){invalidate(true);}
    private void invalidate(boolean notifyHost){
        final Pending pending;
        synchronized(this){if(closed)return;closed=true;pending=active;}
        if(pending!=null)pending.abort();
        try{remote.unlinkToDeath(this,0);}catch(RuntimeException ignored){}
        if(notifyHost)try{canceller.execute(new Runnable(){public void run(){
            Parcel data=Parcel.obtain(),reply=Parcel.obtain();
            try{
                data.writeInterfaceToken(ShizukuInstallWire.DESCRIPTOR);
                remote.transact(ShizukuInstallBinder.CANCEL,data,reply,0);
            }catch(Exception ignored){}finally{data.recycle();reply.recycle();}
        }});}catch(RejectedExecutionException ignored){}
        worker.shutdownNow();feeder.shutdownNow();canceller.shutdown();
    }
    private final class Pending implements Callable<UpdaterShell.Reply>{
        final UpdaterShell.Operation operation;
        final InputStream input;
        volatile ParcelFileDescriptor read,write;
        volatile Future<?> feeding;
        volatile Future<UpdaterShell.Reply> future;
        volatile boolean finished;
        Pending(UpdaterShell.Operation o,InputStream in){operation=o;input=in;}
        void closePipes(){
            ParcelFileDescriptor r=read,w=write;
            try{if(r!=null)r.close();}catch(IOException ignored){}
            try{if(w!=null)w.close();}catch(IOException ignored){}
        }
        void abort(){closePipes();if(feeding!=null)feeding.cancel(true);if(future!=null)future.cancel(true);}
        public UpdaterShell.Reply call(){
            Parcel data=Parcel.obtain(),reply=Parcel.obtain();
            try{
                if(input!=null){
                    ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();read=pipe[0];write=pipe[1];
                    synchronized(ShizukuInstallClient.this){if(closed)return unknown();}
                    feeding=feeder.submit(new Callable<Void>(){public Void call()throws Exception{
                        try(OutputStream out=new ParcelFileDescriptor.AutoCloseOutputStream(write)){
                            byte[] b=new byte[32768];long count=0;int n;
                            while((n=input.read(b))!=-1){
                                if(n==0||n>operation.size-count)throw new IOException("Invalid candidate stream length");
                                out.write(b,0,n);count+=n;
                            }
                            if(count!=operation.size)throw new IOException("Truncated candidate stream");
                        }
                        return null;
                    }});
                }
                ShizukuInstallWire.writeRequest(data,new ShizukuInstallWire.Request(operation,read));
                synchronized(ShizukuInstallClient.this){if(closed)return unknown();}
                if(!remote.transact(ShizukuInstallBinder.EXECUTE,data,reply,0))throw new IOException("Install service unsupported");
                BackendOperations.Reply result=BackendOperationWire.readReply(reply);
                if(result.outcome!=BackendOperations.Outcome.COMPLETED||result.exitCode==null||result.exitCode!=0){
                    invalidate(false);return unknown();
                }
                if(feeding!=null)feeding.get();
                synchronized(ShizukuInstallClient.this){if(closed)return unknown();}
                return new UpdaterShell.Reply(new String(result.output(),"UTF-8"),true);
            }catch(InterruptedException e){Thread.currentThread().interrupt();invalidate(false);return unknown();}
            catch(Exception|LinkageError e){invalidate(false);return unknown();}
            finally{
                closePipes();if(feeding!=null)feeding.cancel(true);data.recycle();reply.recycle();finished=true;
                synchronized(ShizukuInstallClient.this){if(active==this)active=null;}
            }
        }
    }
}
