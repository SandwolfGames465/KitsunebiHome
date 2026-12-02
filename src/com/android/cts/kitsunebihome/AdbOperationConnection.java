package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Looper;
import java.io.IOException;
import java.util.concurrent.*;

/** Explicit selected ADB only. Fixed own-app commands, bounded shell-v2 replies,
 * independent deadline. No grant bootstrap, discovery, root, fallback or readiness claim. */
final class AdbOperationConnection implements BackendOperationConnection {
    interface Driver {boolean valid(); int run(String command)throws Exception; void close();}
    interface Deadline {long milliseconds(BackendOperations.Request request);}
    private final Driver driver;
    private final BackendOperationTarget target;
    private final Deadline deadline;
    private boolean closed,active;
    private FutureTask<Integer> running;

    static AdbOperationConnection openExplicitly(Context c){
        workerOnly();
        final Context context=c.getApplicationContext();
        BackendOperationTarget target=BackendOperationTarget.ownProcess(context);
        if(!allowed(context))throw new SecurityException("Selected trusted ADB required");
        return new AdbOperationConnection(new Driver(){
            private boolean stopped;
            private dadb.Dadb attached;
            public boolean valid(){synchronized(this){return !stopped&&allowed(context);}}
            public int run(String command)throws Exception {
                if(!valid())throw new IOException("ADB capability revoked");
                dadb.Dadb adb=dadb.Dadb.create(AdbLoopback.HOST,AdbLoopback.PORT,
                        AdbLoopback.key(context),700,1500,false);
                synchronized(this){
                    if(stopped){adb.close();throw new IOException("Closed");}
                    attached=adb;
                }
                try{
                    if(!valid()||!adb.supportsFeature("shell_v2"))throw new IOException("Shell-v2 unavailable");
                    // Exactly dadb 2.0.0 openShell's service string, with a bounded reader.
                    try(dadb.AdbStream stream=adb.open("shell,v2,raw:"+command)){
                        return BoundedAdbShell.readExit(stream);
                    }
                }finally{
                    synchronized(this){if(attached==adb)attached=null;}
                    adb.close();
                }
            }
            public void close(){
                dadb.Dadb adb;
                synchronized(this){stopped=true;adb=attached;attached=null;}
                if(adb!=null)try{adb.close();}catch(Exception ignored){}
            }
        },target,r->r.timeoutMs());
    }
    private static boolean allowed(Context c){
        return BackendSetup.matches(c,BackendHandoff.Provider.ADB)&&AdbLoopback.enabled(c)
                &&AdbLoopback.authorized&&AdbLoopback.unlocked(c);
    }
    AdbOperationConnection(Driver d,BackendOperationTarget t,Deadline limit){
        if(d==null||t==null||limit==null||t.hosting!=BackendOperationTarget.Hosting.OWN_PROCESS
                ||!t.executionIdentityMatches())throw new SecurityException("Own app target required");
        driver=d;target=t;deadline=limit;
    }
    public BackendOperations.Reply execute(BackendOperations.Request request){
        workerOnly();
        if(request==null)return reply(BackendOperations.Outcome.REFUSED,false,null);
        long ms=Math.min(request.timeoutMs(),deadline.milliseconds(request));
        if(ms<=0)return reply(BackendOperations.Outcome.REFUSED,false,null);
        boolean sent=false;
        try{
            final String command=command(request.argvForVerifiedTarget(target));
            FutureTask<Integer> future;
            synchronized(this){
                if(closed||!target.executionIdentityMatches()||!driver.valid())
                    return reply(BackendOperations.Outcome.REFUSED,false,null);
                if(active)return reply(BackendOperations.Outcome.BUSY,false,null);
                active=true;
                future=new FutureTask<Integer>(()->driver.run(command));
                running=future;
                Thread worker=new Thread(future,"adb-typed-operation");
                worker.setDaemon(true);
                // From this point a lost result is ambiguous, even if still connecting.
                sent=true;worker.start();
            }
            int code=future.get(ms,TimeUnit.MILLISECONDS);
            if(code<0||code>255)throw new IOException("Missing exit");
            return reply(BackendOperations.Outcome.COMPLETED,true,code);
        }catch(TimeoutException e){
            close();return reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,sent,null);
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();close();
            return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,sent,null);
        }catch(Exception e){
            close();return reply(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,sent,null);
        }finally{synchronized(this){if(sent){active=false;running=null;}}}
    }
    static String command(String[] argv){
        if(argv==null||argv.length==0)throw new SecurityException("Fixed argv required");
        StringBuilder result=new StringBuilder();
        for(String word:argv){
            if(word==null||!word.matches("[A-Za-z0-9_.:-]+"))throw new SecurityException("Unsafe argument");
            if(result.length()>0)result.append(' ');
            result.append(word);
        }
        return result.toString();
    }
    public void close(){
        FutureTask<Integer> f;
        synchronized(this){if(closed)return;closed=true;f=running;}
        if(f!=null)f.cancel(true);
        Thread cleanup=new Thread(()->{try{driver.close();}catch(RuntimeException ignored){}},
                "adb-typed-cleanup");
        cleanup.setDaemon(true);cleanup.start();
    }
    private static BackendOperations.Reply reply(BackendOperations.Outcome o,boolean sent,Integer exit){
        return new BackendOperations.Reply(o,sent,exit,new byte[0]);
    }
    private static void workerOnly(){
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Worker thread required");
    }
}
