package com.android.cts.kitsunebihome;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.RemoteException;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;

/** Explicit, asynchronous API24+ binding. Connection is not operation readiness. */
final class ShizukuOperationConnection implements ServiceConnection,BackendOperationConnection {
    private final BackendSessions.Transport authorization;
    private final Shizuku.UserServiceArgs args;
    private BackendOperationClient client;
    private boolean closed;
    private final ThreadPoolExecutor cleanup=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
        new SynchronousQueue<Runnable>(),new ThreadFactory(){
            public Thread newThread(Runnable r){Thread t=new Thread(r,"shizuku-operation-cleanup");t.setDaemon(true);return t;}
        });

    private ShizukuOperationConnection(Context context,BackendSessions.Transport auth){
        authorization=auth;
        BackendOperationTarget own=BackendOperationTarget.ownProcess(context);
        args=new Shizuku.UserServiceArgs(new ComponentName(context,ShizukuOperationService.class))
            .tag("kitsunebi-operations-v1-u"+own.userId).version(1)
            .daemon(false).debuggable(false).processNameSuffix("privops");
    }
    static ShizukuOperationConnection bindAuthorized(Context context){
        workerOnly();
        if(android.os.Build.VERSION.SDK_INT<24)throw new UnsupportedOperationException("Shizuku requires API 24");
        BackendSessions.Transport auth=ShizukuBackendSession.openAuthorized(context);
        if(auth==null)throw new IllegalStateException("Shizuku unavailable");
        ShizukuOperationConnection connection=null;
        try{
            if(Shizuku.getVersion()<13||!auth.valid())throw new IllegalStateException("Authorized Shizuku v13 required");
            connection=new ShizukuOperationConnection(context,auth);
            Shizuku.bindUserService(connection.args,connection);
            return connection;
        }catch(RuntimeException e){
            if(connection!=null)connection.close();else auth.close();
            throw e;
        }
    }
    @Override public synchronized void onServiceConnected(ComponentName name,IBinder binder){
        if(closed||client!=null||binder==null||name==null||
                !BackendOperations.OWN_PACKAGE.equals(name.getPackageName())||
                !ShizukuOperationService.class.getName().equals(name.getClassName()))return;
        try{client=new BackendOperationClient(binder);}catch(RemoteException ignored){}
    }
    @Override public void onServiceDisconnected(ComponentName name){close();}
    private static void workerOnly(){
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())
            throw new IllegalStateException("Privileged operation requires a worker");
    }
    public BackendOperations.Reply execute(BackendOperations.Request request){
        workerOnly();
        final BackendOperationClient pinned;
        synchronized(this){pinned=closed?null:client;}
        if(pinned==null||!authorization.valid())
            return new BackendOperations.Reply(BackendOperations.Outcome.UNSUPPORTED,false,null,new byte[0]);
        return pinned.execute(request);
    }
    @Override public void close(){
        final BackendOperationClient previous;
        synchronized(this){if(closed)return;closed=true;previous=client;client=null;}
        if(previous!=null)previous.close();
        try{cleanup.execute(new Runnable(){public void run(){
            try{if(authorization.valid())Shizuku.unbindUserService(args,ShizukuOperationConnection.this,true);}
            catch(RuntimeException ignored){}
            finally{authorization.close();}
        }});}catch(RejectedExecutionException ignored){authorization.close();}
        finally{cleanup.shutdown();}
    }
}
