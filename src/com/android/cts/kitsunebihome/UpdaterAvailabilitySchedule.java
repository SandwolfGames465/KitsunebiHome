package com.android.cts.kitsunebihome;

import android.app.job.*;
import android.content.*;
import android.os.PersistableBundle;
import java.util.*;

/** Independent metadata job. No install mode, setup acknowledgement or reboot preference is read.
 * Uses the existing metadata network/power policy (NETWORK_TYPE_ANY, no forced charging,
 * deadline, exact alarm, wake lock or battery-optimisation bypass).
 */
final class UpdaterAvailabilitySchedule {
    static final int ID=0x555041;
    static volatile String status="Not scheduled";
    static long next(long now,TimeZone zone){return RebootSchedule.next(now,zone,1,0,127,"");}
    static void reschedule(Context c){
        try{
            JobScheduler jobs=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(jobs==null){status="Metadata scheduling unavailable";return;}
            jobs.cancel(ID);
            long now=System.currentTimeMillis(),at=next(now,TimeZone.getDefault());
            if(at<=now){status="No next metadata window";return;}
            PersistableBundle extras=new PersistableBundle();
            extras.putLong("scheduledAt",at);extras.putString("zone",TimeZone.getDefault().getID());
            int result=jobs.schedule(new JobInfo.Builder(ID,new ComponentName(c,UpdaterAvailabilityJob.class))
                .setMinimumLatency(at-now).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(false).setExtras(extras).build());
            status=result==JobScheduler.RESULT_SUCCESS?"Daily metadata checks enabled":"Metadata scheduling unavailable";
        }catch(RuntimeException|LinkageError unavailable){status="Metadata scheduling unavailable";}
    }
}
