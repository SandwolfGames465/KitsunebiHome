package com.android.cts.kitsunebihome;
import android.content.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import android.os.Handler;
import android.os.Looper;

/** Explicit private callback. Disk, package checks and notification IPC never run on main. */
public final class UpdaterInstallReceiver extends BroadcastReceiver {
    // One callback worker and four queued callbacks, never caller-runs on queue saturation.
    // Dropping an overflow callback is fail-closed: durable install state remains busy.
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(
            1, 1, 15L, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(4),
            new ThreadFactory() {
                public Thread newThread(Runnable runnable) {
                    Thread thread=new Thread(runnable,"updater-result");
                    thread.setDaemon(true);return thread;
                }
            },new ThreadPoolExecutor.AbortPolicy());
    static { WORKER.allowCoreThreadTimeOut(true); }

    static final long WATCHDOG_MILLIS=8000L;
    static final long MAX_QUEUE_AGE_MILLIS=5000L;

    /** Watchdog completes only broadcast ownership, never any durable install state. */
    static final class FinishGate implements Runnable {
        final AtomicBoolean finished=new AtomicBoolean();
        final Handler handler;
        final Runnable finishAction;
        FinishGate(Handler h,Runnable action){handler=h;finishAction=action;}
        void arm(){if(!handler.postDelayed(this,WATCHDOG_MILLIS))finish();}
        boolean isFinished(){return finished.get();}
        public void run(){finish();}
        void finish(){
            if(finished.compareAndSet(false,true)) {
                try { handler.removeCallbacks(this); }
                finally { finishAction.run(); }
            }
        }
    }
    @Override public void onReceive(Context context,Intent intent) {
        if(intent==null)return;
        final PendingResult result=goAsync();
        final FinishGate gate=new FinishGate(new Handler(Looper.getMainLooper()),new Runnable(){
            public void run(){if(result!=null)result.finish();}
        });
        try {
            gate.arm();
            final Context app=context.getApplicationContext();
            final Intent callback=new Intent(intent);
            final long received=android.os.SystemClock.elapsedRealtime();
            WORKER.execute(new Runnable() {
                public void run() { process(app,callback,gate,received); }
            });
        } catch(RuntimeException | LinkageError rejected) {
            // Includes queue rejection and malformed parcel/callback setup failures.
            gate.finish();
        }
    }
    /** A stale queued callback is dropped without touching the durable reservation. */
    static void process(Context app,Intent callback,FinishGate gate,long received) {
        try {
            long age=android.os.SystemClock.elapsedRealtime()-received;
            if(!gate.isFinished() && age>=0 && age<MAX_QUEUE_AGE_MILLIS)
                new UpdaterInstaller(app).onResult(callback);
        } catch(Exception | LinkageError ignored) {
            // Malformed result or inaccessible state must not release a reservation.
        } finally { gate.finish(); }
    }
}
