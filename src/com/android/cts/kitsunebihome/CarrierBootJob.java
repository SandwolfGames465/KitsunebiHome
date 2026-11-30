package com.android.cts.kitsunebihome;

import android.app.job.*;
import android.content.*;
import android.os.*;

/** One finite boot/update settling window. No forever polling or background-service start. */
public class CarrierBootJob extends JobService {
  static final int ID = 0x434152;
  final Handler handler = new Handler(Looper.getMainLooper());
  static void schedule(Context c) {
    if (!SoftmodSettings.samsung(Build.MANUFACTURER) || !SoftmodSettings.granted(c)
        || !SoftmodSettings.prefs(c).getBoolean(SoftmodSettings.K_CARRIER_HIDE, false)) return;
    try {
      JobScheduler jobs = (JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
      if (jobs != null) jobs.schedule(new JobInfo.Builder(ID, new ComponentName(c, CarrierBootJob.class))
          .setMinimumLatency(1000).setOverrideDeadline(15000).build());
    } catch (RuntimeException ignored) { }
  }
  @Override public boolean onStartJob(final JobParameters p) {
    CarrierReapply.attach(this, this);
    handler.postDelayed(new Runnable() { public void run() {
      CarrierReapply.detach(CarrierBootJob.this); jobFinished(p, false);
    } }, 65000);
    return true;
  }
  @Override public boolean onStopJob(JobParameters p) { cleanup(); return false; }
  void cleanup() { handler.removeCallbacksAndMessages(null); CarrierReapply.detach(this); }
  @Override public void onDestroy() { cleanup(); super.onDestroy(); }
}
