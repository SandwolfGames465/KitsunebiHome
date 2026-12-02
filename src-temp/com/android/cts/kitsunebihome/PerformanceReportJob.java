package com.android.cts.kitsunebihome;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** OS-scheduled uploads only; collection lives on the UI looper during actual interactions. */
public final class PerformanceReportJob extends JobService {
  @Override public boolean onStartJob(JobParameters p) {
    PerformanceReport.note(PerformanceProcess.REPORT_JOB);
    return PerformanceReport.get(this).runJob(p.getJobId(), () -> jobFinished(p, false));
  }
  @Override public boolean onStopJob(JobParameters p) { return false; }
}
