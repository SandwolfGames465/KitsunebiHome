package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Fixed, read-only privileged diagnostics. No grants, discovery, or arbitrary shell input.
 * dadb 2.0.0 source inspected in /home/kit/dadb-docs: open(shell,v2,raw:...) and
 * AdbStream.source. Never use its unbounded shell().readAll() allocator here.
 */
final class RebootScreenGuardAccess {
    private static final ThreadFactory THREADS=new ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r,"reboot-screen-guard");t.setDaemon(true);return t;}};
    static final ThreadPoolExecutor WORKER=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new SynchronousQueue<Runnable>(),THREADS);
    static final ThreadPoolExecutor CLEANUP=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new SynchronousQueue<Runnable>(),THREADS);
    static void cleanup(final RebootScreenGuard.Transport t){try{CLEANUP.execute(new Runnable(){public void run(){t.close();}});}catch(RejectedExecutionException busy){/* No unbounded cleanup threads or queue. */}}
    static final ScheduledExecutorService TIMEOUT=Executors.newSingleThreadScheduledExecutor(THREADS);
    static final Handler MAIN=new Handler(Looper.getMainLooper());
    interface Result { void done(RebootScreenGuard.Result result); }
    interface Factory { RebootScreenGuard.Transport open(Context c,int backend); }
    static Factory factory=new Factory(){public RebootScreenGuard.Transport open(Context c,int backend){return new Diagnostic(c,backend);}};
    interface Ticket { void cancel(); }
    static Ticket check(final Context c,final int backend,final Result callback) {
        final Request request=new Request(c,backend,callback);
        request.timeout=TIMEOUT.schedule(new Runnable(){public void run(){request.finish(RebootScreenGuard.unknown("Diagnostics timed out"));}},RebootScreenGuard.BUDGET_MS,TimeUnit.MILLISECONDS);
        try{WORKER.execute(new Runnable(){public void run(){
            if(request.done.get())return;
            RebootScreenGuard.Result result;
            try{
                RebootScreenGuard.Transport t=factory.open(c,backend);request.transport=t;
                if(request.done.get()){t.close();return;}
                result=RebootScreenGuard.sample(t,new RebootScreenGuard.Clock(){public long now(){return SystemClock.elapsedRealtime();}});
            }catch(Exception|LinkageError unavailable){result=RebootScreenGuard.unknown("Diagnostics unavailable");}
            request.finish(result);
        }});}catch(RejectedExecutionException busy){request.finish(RebootScreenGuard.unknown("Diagnostics busy"));}
        return request;
    }
    /** Called only by backend workers after their handshake, never by UI or diagnostic worker. */
    static RebootScreenGuard.Result beforeDispatch(Context c,int backend){
        if(Looper.myLooper()==Looper.getMainLooper())return RebootScreenGuard.unknown("Main-thread diagnostic refused");
        final java.util.concurrent.atomic.AtomicReference<RebootScreenGuard.Result> result=new java.util.concurrent.atomic.AtomicReference<RebootScreenGuard.Result>();
        final CountDownLatch done=new CountDownLatch(1);
        Ticket ticket=check(c,backend,new Result(){public void done(RebootScreenGuard.Result r){result.set(r);done.countDown();}});
        try{if(done.await(RebootScreenGuard.BUDGET_MS+250,TimeUnit.MILLISECONDS)&&result.get()!=null)return result.get();}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        ticket.cancel();return RebootScreenGuard.unknown("Final diagnostics unavailable");
    }
    private static final class Request implements Ticket {
        final AtomicBoolean done=new AtomicBoolean();final Context c;final int backend;final Result callback;
        volatile RebootScreenGuard.Transport transport;volatile ScheduledFuture<?> timeout;
        Request(Context c,int b,Result r){this.c=c;backend=b;callback=r;}
        void finish(final RebootScreenGuard.Result result){
            if(!done.compareAndSet(false,true))return;
            ScheduledFuture<?> deadline=timeout;if(deadline!=null)deadline.cancel(false);
            final RebootScreenGuard.Transport t=transport;
            // Cleanup may involve vendor process/ADB IO. Never do it on the main thread.
            if(t!=null)cleanup(t);
            MAIN.post(new Runnable(){public void run(){callback.done(result);}});
        }
        public void cancel(){finish(RebootScreenGuard.unknown("Diagnostics canceled"));}
    }
    private static final class Diagnostic implements RebootScreenGuard.Transport {
        final Context c;final int backend;volatile boolean closed;
        private AutoCloseable resource;
        Diagnostic(Context c,int backend){this.c=c;this.backend=backend;}
        public boolean allowed(){
            if(closed)return false;
            if(backend==RebootAccess.ADB)return RebootAccess.adb(c);
            if(backend==RebootAccess.ROOT)return BackendSetup.matches(c,BackendHandoff.Provider.ROOT)&&RebootAccess.root&&AdbLoopback.unlocked(c);
            return backend==RebootAccess.SYSTEM&&RebootAccess.system(c)
                &&c.checkCallingOrSelfPermission("android.permission.DUMP")==PackageManager.PERMISSION_GRANTED;
        }
        synchronized void attach(AutoCloseable r)throws Exception{if(closed){r.close();throw new IOException("Diagnostics canceled");}resource=r;}
        synchronized void clear(){AutoCloseable r=resource;resource=null;if(r!=null)try{r.close();}catch(Exception ignored){}}
        public void close(){closed=true;clear();}
        public RebootScreenGuard.Reply read(final RebootScreenGuard.Command command,long remainingMs)throws Exception{
            if(!allowed()||remainingMs<=0)throw new IOException("Diagnostics unavailable");
            // Each read has its own deadline in addition to the whole sample deadline.
            ScheduledFuture<?> timeout=TIMEOUT.schedule(new Runnable(){public void run(){cleanup(Diagnostic.this);}},remainingMs,TimeUnit.MILLISECONDS);
            try{
                RebootScreenGuard.Reply result;
                if(backend==RebootAccess.ADB){
                    final dadb.Dadb adb=dadb.Dadb.create(AdbLoopback.HOST,AdbLoopback.PORT,AdbLoopback.key(c),700,1200,false);
                    attach(adb);
                    if(!allowed()||!adb.supportsFeature("shell_v2"))throw new IOException("Shell v2 unavailable");
                    try(dadb.AdbStream stream=adb.open("shell,v2,raw:"+command.shell)){
                        result=RebootScreenGuard.readShellV2(stream.getSource().inputStream());
                    }
                }else{
                    final java.lang.Process process=backend==RebootAccess.ROOT
                        ?new ProcessBuilder("su","-c",command.shell).redirectErrorStream(true).start()
                        :new ProcessBuilder("/system/bin/dumpsys",command==RebootScreenGuard.Command.POWER?"power":"window").redirectErrorStream(true).start();
                    attach(new AutoCloseable(){public void close(){process.destroy();try{process.getInputStream().close();}catch(IOException ignored){}try{process.getOutputStream().close();}catch(IOException ignored){}}});
                    process.getOutputStream().close();
                    String output=RebootScreenGuard.boundedText(process.getInputStream());
                    result=new RebootScreenGuard.Reply(output,process.waitFor()==0);
                }
                if(!allowed())throw new IOException("Diagnostics revoked");
                return result;
            }finally{timeout.cancel(false);clear();}
        }
    }
}
