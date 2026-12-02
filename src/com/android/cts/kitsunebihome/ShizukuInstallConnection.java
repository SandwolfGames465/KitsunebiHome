package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.*;
import java.io.InputStream;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;

/** Dedicated explicitly authorized install host, separate from grant/reboot UserService lifetime. */
final class ShizukuInstallConnection implements ServiceConnection,UpdaterShell.Backend {
    private final Context context;
    private final BackendSessions.Transport authorization;
    private final Shizuku.UserServiceArgs args;
    private final CountDownLatch ready=new CountDownLatch(1);
    private final ThreadPoolExecutor cleanup=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
        new SynchronousQueue<Runnable>(),new ThreadFactory(){
            public Thread newThread(Runnable r){Thread t=new Thread(r,"shizuku-install-cleanup");t.setDaemon(true);return t;}
        });
    private ShizukuInstallClient client;
    private boolean closed;
    private ShizukuInstallConnection(Context c,BackendSessions.Transport auth){
        context=c;authorization=auth;
        BackendOperationTarget target=BackendOperationTarget.ownProcess(c);
        args=new Shizuku.UserServiceArgs(new ComponentName(c,ShizukuOperationService.class))
            .tag("kitsunebi-install-v2-u"+target.userId).version(2)
            .daemon(false).debuggable(false).processNameSuffix("privinstall");
    }
    static UpdaterShell.Backend bindAuthorized(Context c){
        workerOnly();
        if(Build.VERSION.SDK_INT<24)throw new UnsupportedOperationException("Shizuku requires API24");
        if(!BackendSetup.canStart(c,BackendHandoff.Provider.SHIZUKU))return null;
        BackendSessions.Transport auth=ShizukuBackendSession.openAuthorized(c);
        if(auth==null)return null;
        ShizukuInstallConnection connection=null;
        try{
            if(Shizuku.getVersion()<13||!auth.valid()){auth.close();return null;}
            connection=new ShizukuInstallConnection(c,auth);
            Shizuku.bindUserService(connection.args,connection);
            if(!connection.ready.await(5,TimeUnit.SECONDS)||!connection.allowed()){
                connection.close();return null;
            }
            return connection;
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();if(connection!=null)connection.close();else auth.close();return null;
        }catch(RuntimeException e){
            if(connection!=null)connection.close();else auth.close();throw e;
        }
    }
    @Override public synchronized void onServiceConnected(ComponentName name,IBinder binder){
        if(closed||client!=null||binder==null||name==null
            ||!BackendOperations.OWN_PACKAGE.equals(name.getPackageName())
            ||!ShizukuOperationService.class.getName().equals(name.getClassName()))return;
        try{client=new ShizukuInstallClient(binder);}catch(RemoteException ignored){}
        ready.countDown();
    }
    @Override public void onServiceDisconnected(ComponentName name){close();}
    public String name(){return "shizuku";}
    public synchronized boolean allowed(){
        return !closed&&client!=null&&authorization.valid()
            &&BackendSetup.matches(context,BackendHandoff.Provider.SHIZUKU);
    }
    public UpdaterShell.Reply execute(UpdaterShell.Operation operation,InputStream bytes){
        workerOnly();
        final ShizukuInstallClient pinned;
        synchronized(this){pinned=allowed()?client:null;}
        if(pinned==null)return new UpdaterShell.Reply("",false);
        return pinned.execute(operation,bytes);
    }
    private static void workerOnly(){
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Installer requires a worker");
    }
    public void close(){
        final ShizukuInstallClient previous;
        synchronized(this){if(closed)return;closed=true;previous=client;client=null;ready.countDown();}
        if(previous!=null)previous.close();
        try{cleanup.execute(new Runnable(){public void run(){
            try{if(authorization.valid())Shizuku.unbindUserService(args,ShizukuInstallConnection.this,true);}
            catch(RuntimeException ignored){}finally{authorization.close();}
        }});}catch(RejectedExecutionException ignored){authorization.close();}
        finally{cleanup.shutdown();}
    }
}
