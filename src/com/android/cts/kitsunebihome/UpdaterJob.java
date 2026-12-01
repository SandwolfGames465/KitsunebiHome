package com.android.cts.kitsunebihome;

import android.app.job.*;
import android.os.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Never does network/verification/install on a JobService callback thread. */
public final class UpdaterJob extends JobService {
    private volatile Thread worker;
    private final AtomicBoolean stopped=new AtomicBoolean();
    @Override public boolean onStartJob(final JobParameters parameters) {
        PerformanceReport.note(PerformanceProcess.UPDATER_JOB);
        if(worker!=null)return false;
        stopped.set(false);
        worker=new Thread(new Runnable(){public void run(){
            try{
                PersistableBundle extras=parameters.getExtras();
                if(new UpdaterStore(UpdaterJob.this).nightlyEnabled()&&UpdaterSchedule.fresh(
                    System.currentTimeMillis(),extras.getLong("scheduledAt",0),extras.getString("zone","")))
                    UpdaterRunner.runDefault(UpdaterJob.this,null,false);
            }catch(Exception|LinkageError failure){UpdaterRunner.status="Nightly check deferred. No completion assumed";}
            finally{
                // Each completed/stopped occurrence schedules tomorrow, never an unbounded retry.
                UpdaterSchedule.reschedule(UpdaterJob.this);
                worker=null;
                if(!stopped.get())new Handler(Looper.getMainLooper()).post(new Runnable(){public void run(){
                    if(!stopped.get())jobFinished(parameters,false);
                }});
            }
        }},"updater-nightly");
        worker.setDaemon(true);worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters parameters) {
        stopped.set(true);Thread t=worker;if(t!=null)t.interrupt();return false;
    }
    @Override public void onDestroy() {
        stopped.set(true);Thread t=worker;if(t!=null)t.interrupt();super.onDestroy();
    }
}
