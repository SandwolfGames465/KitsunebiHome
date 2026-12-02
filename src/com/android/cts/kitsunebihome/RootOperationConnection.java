package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Looper;
import com.topjohnwu.superuser.Shell;
import java.io.Closeable;
import java.util.concurrent.*;

/** Worker-only explicit root command adapter. No setup/caller routing, discovery or fallback. */
final class RootOperationConnection implements Closeable {
    interface Driver {
        boolean valid();
        Future<Shell.Result> start(BackendOperations.Request request,BackendOperationTarget target);
        void close();
    }
    interface Deadline {long milliseconds(BackendOperations.Request request);}
    private final Driver driver;
    private final BackendOperationTarget target;
    private final Deadline deadline;
    private boolean closed,active;
    private Future<Shell.Result> running;
    static RootOperationConnection openExplicitly(Context context){
        workerOnly();
        final BackendOperationTarget target=BackendOperationTarget.ownProcess(context);
        final RootBackendSession session=RootBackendSession.openExplicitly();
        return new RootOperationConnection(new Driver(){
            public boolean valid(){return session.valid();}
            public Future<Shell.Result> start(BackendOperations.Request r,BackendOperationTarget t){
                return session.startTyped(r,t);
            }
            public void close(){session.close();}
        },target,new Deadline(){public long milliseconds(BackendOperations.Request r){return r.timeoutMs();}});
    }
    RootOperationConnection(Driver d,BackendOperationTarget t,Deadline limit){
        if(d==null||t==null||limit==null||t.hosting!=BackendOperationTarget.Hosting.OWN_PROCESS
                ||!t.executionIdentityMatches())throw new SecurityException("Own app target required");
        driver=d;target=t;deadline=limit;
    }
    BackendOperations.Reply execute(BackendOperations.Request request){
        workerOnly();
        if(request==null)return reply(BackendOperations.Outcome.REFUSED,false,null);
        long ms=Math.min(request.timeoutMs(),deadline.milliseconds(request));
        if(ms<=0)return reply(BackendOperations.Outcome.REFUSED,false,null);
        boolean dispatched=false;
        try{
            Future<Shell.Result> future;
            synchronized(this){
                if(closed||!target.executionIdentityMatches()||!driver.valid())
                    return reply(BackendOperations.Outcome.REFUSED,false,null);
                if(active)return reply(BackendOperations.Outcome.BUSY,false,null);
                active=true;
                // Starting can dispatch before returning/throwing. Treat any following loss as unknown.
                dispatched=true;
                future=driver.start(request,target);
                running=future;
            }
            Shell.Result result=future.get(ms,TimeUnit.MILLISECONDS);
            int code=result.getCode();
            if(code<0||code>255){
                close();
                return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,true,null);
            }
            // A command exit does not establish permission readback or completed reboot.
            return reply(BackendOperations.Outcome.COMPLETED,true,code);
        }catch(TimeoutException e){
            close();return reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,dispatched,null);
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();close();
            return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,dispatched,null);
        }catch(ExecutionException|RuntimeException e){
            close();return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,dispatched,null);
        }finally{
            synchronized(this){if(dispatched){active=false;running=null;}}
        }
    }
    public void close(){
        final Future<Shell.Result> future;
        synchronized(this){if(closed)return;closed=true;future=running;}
        if(future!=null)future.cancel(true);
        // Shell close can wait on an unresponsive child. Never let it extend caller deadline.
        Thread cleanup=new Thread(new Runnable(){public void run(){
            try{driver.close();}catch(RuntimeException ignored){}
        }},"root-operation-cleanup");
        cleanup.setDaemon(true);cleanup.start();
    }
    private static BackendOperations.Reply reply(BackendOperations.Outcome o,boolean sent,Integer exit){
        return new BackendOperations.Reply(o,sent,exit,new byte[0]);
    }
    private static void workerOnly(){
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Worker thread required");
    }
}
