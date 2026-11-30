package com.android.cts.kitsunebihome;

import android.app.job.*;
import android.content.*;

/** Best effort, not an exact wall-clock promise. Existing RECEIVE_BOOT_COMPLETED permits persistence. */
public class SearchIndexJob extends JobService {
  static final int ID = 0x4b5305;
  private volatile int generation;
  private SearchIndex.ScanHandle pass;
  SearchIndex index() { return SearchIndex.get(this); }
  void finished(JobParameters p) { jobFinished(p, false); }
  static void schedule(Context c) {
    try {
      JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
      if (jobs != null) {
        for (JobInfo existing : jobs.getAllPendingJobs()) if (existing.getId() == ID) return;
        jobs.schedule(new JobInfo.Builder(ID, new ComponentName(c, SearchIndexJob.class)).setPeriodic(SearchIndex.FIVE_DAYS).setPersisted(true).build());
      }
    } catch (RuntimeException ignored) {}
  }
  @Override public boolean onStartJob(final JobParameters p) {
    final int token = ++generation;
    if (pass != null) pass.cancel();
    pass = index().refreshForJob(new Runnable() { public void run() {
      if (generation == token) { pass = null; finished(p); }
    }});
    return true;
  }
  @Override public boolean onStopJob(JobParameters p) {
    generation++;
    SearchIndex.ScanHandle stopped = pass; pass = null;
    if (stopped != null) stopped.cancel();
    return true;
  }
}
