package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.*;

/** Private boot/time repair. Broadcast ownership ends after at most the 8s watchdog.
 * No stale queued task may mutate the schedule after ownership was already finished.
 */
public final class UpdaterScheduleReceiver extends BroadcastReceiver {
    private static final ThreadPoolExecutor WORKER=new ThreadPoolExecutor(1,1,5,TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(4),new ThreadFactory(){public Thread newThread(Runnable r){
            Thread t=new Thread(r,"updater-reschedule");t.setDaemon(true);return t;}});
    static {WORKER.allowCoreThreadTimeOut(true);}
    @Override public void onReceive(final Context context,Intent intent) {
        if(intent==null)return;
        String action=intent.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(action)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
            &&!Intent.ACTION_TIME_CHANGED.equals(action)&&!Intent.ACTION_TIMEZONE_CHANGED.equals(action))return;
        final PendingResult pending=goAsync();
        final UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(
            new Handler(Looper.getMainLooper()),new Runnable(){public void run(){
                if(pending!=null)pending.finish();
            }});
        try{
            gate.arm();
            final Context app=context.getApplicationContext()==null?context:context.getApplicationContext();
            final long received=SystemClock.elapsedRealtime();
            WORKER.execute(new Runnable(){public void run(){process(app,gate,received);}});
        }catch(RuntimeException|LinkageError rejected){gate.finish();}
    }
    static void process(Context app,UpdaterInstallReceiver.FinishGate gate,long received){
        try{
            long age=SystemClock.elapsedRealtime()-received;
            if(!gate.isFinished()&&age>=0&&age<UpdaterInstallReceiver.MAX_QUEUE_AGE_MILLIS)
            {UpdaterSchedule.reschedule(app);UpdaterAvailabilitySchedule.reschedule(app);}
        }catch(RuntimeException|LinkageError ignored){
            // Entry repair is also attempted asynchronously by UpdaterController constructor.
        }finally{gate.finish();}
    }
}
