package com.android.cts.kitsunebihome;

import android.app.job.*;
import android.content.*;
import java.util.*;

/** Best-effort daily 02:00 local one-shot. No exact-alarm privilege, wake lock or catch-up.
 * Worker-only because configuration lives in AtomicFile. Re-arm after time/zone/boot/update.
 */
final class UpdaterSchedule {
    static final int ID=0x555044;
    static volatile String status="Off";
    private UpdaterSchedule(){}
    static long next(long now,TimeZone zone) {
        // Strict calendar skips nonexistent 02:00 on a DST spring gap. Fall overlap occurs once.
        return RebootSchedule.next(now,zone,2,0,127,"");
    }
    static void setEnabled(Context c,boolean enabled)throws Exception {
        setMode(c,enabled?UpdaterAutomaticPolicy.Mode.WIFI_ONLY:UpdaterAutomaticPolicy.Mode.OFF);
    }
    static void setMode(Context c,UpdaterAutomaticPolicy.Mode mode)throws Exception {
        // Persist consent before scheduling. Off cancels queued/running automatic jobs;
        // runner independently checks fresh consent and network at both APK boundaries.
        new UpdaterStore(c).setAutomaticMode(mode);reschedule(c);
    }
    static void reschedule(Context c) {
        try{
            JobScheduler jobs=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(jobs==null){status="Job scheduling unavailable";return;}
            jobs.cancel(ID);
            if(!new UpdaterStore(c).nightlyEnabled()){status="Off";return;}
            long now=System.currentTimeMillis(),at=next(now,TimeZone.getDefault());
            if(at<=now){status="No next local update window";return;}
            android.os.PersistableBundle extras=new android.os.PersistableBundle();
            extras.putLong("scheduledAt",at);extras.putString("zone",TimeZone.getDefault().getID());
            // A network condition is not overridden by a deadline. OS may delay this job.
            int result=jobs.schedule(new JobInfo.Builder(ID,new ComponentName(c,UpdaterJob.class))
                .setMinimumLatency(at-now).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(false).setExtras(extras).build());
            status=result==JobScheduler.RESULT_SUCCESS?"Around 2 AM local. Android may delay updates":"Could not schedule updates";
        }catch(Exception failure){status="Update scheduling unavailable";}
    }
    static boolean fresh(long now,long scheduled,String zone) {
        return scheduled>0&&now>=scheduled&&now-scheduled<=3*60*60*1000L
            &&TimeZone.getDefault().getID().equals(zone);
    }
}
