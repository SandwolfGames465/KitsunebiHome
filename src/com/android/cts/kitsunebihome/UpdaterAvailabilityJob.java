package com.android.cts.kitsunebihome;

import android.app.job.*;
import android.os.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Off-main metadata only; the independent install job still owns all automatic-install consent. */
public final class UpdaterAvailabilityJob extends JobService {
    private volatile Thread worker;
    private final AtomicBoolean stopped=new AtomicBoolean();
    @Override public boolean onStartJob(final JobParameters parameters){
        if(worker!=null)return false;
        stopped.set(false);
        worker=new Thread(new Runnable(){public void run(){
            try{
                PersistableBundle extras=parameters.getExtras();
                if(UpdaterSchedule.fresh(System.currentTimeMillis(),extras.getLong("scheduledAt",0),extras.getString("zone","")))
                    UpdaterAvailability.run(UpdaterAvailabilityJob.this,null,false,
                        UpdaterAvailability.packages(UpdaterAvailabilityJob.this),new UpdaterHttp.HttpsTransport(),System.currentTimeMillis());
            }catch(Exception|LinkageError unavailable){UpdaterAvailability.status="Metadata check deferred. Known updates retained";}
            finally{
                UpdaterAvailabilitySchedule.reschedule(UpdaterAvailabilityJob.this);
                worker=null;
                if(!stopped.get())new Handler(Looper.getMainLooper()).post(new Runnable(){public void run(){
                    if(!stopped.get())jobFinished(parameters,false);
                }});
            }
        }},"updater-metadata-job");
        worker.setDaemon(true);worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters parameters){
        stopped.set(true);Thread t=worker;if(t!=null)t.interrupt();return false;
    }
    @Override public void onDestroy(){
        stopped.set(true);Thread t=worker;if(t!=null)t.interrupt();super.onDestroy();
    }
}
