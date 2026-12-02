package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import android.os.Looper;

/** Creating this object does not load either privileged library or contact any service. */
final class BackendSessionFactory implements BackendSessions.Factory {
  private final Context context;
  BackendSessionFactory(Context c) { context=c.getApplicationContext(); }
  private static void workerOnly() {
    if(Looper.myLooper()==Looper.getMainLooper())
      throw new IllegalStateException("Backend session establishment requires a worker");
  }
  public BackendSessions.Transport openRoot() {
    workerOnly();
    return RootBackendSession.openExplicitly();
  }
  public BackendSessions.Transport openAuthorizedShizuku() {
    workerOnly();
    if(Build.VERSION.SDK_INT<24) throw new UnsupportedOperationException("Shizuku requires API 24");
    return ShizukuBackendSession.openAuthorized(context);
  }
}
