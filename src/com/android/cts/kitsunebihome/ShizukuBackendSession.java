package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.RemoteException;
import rikka.shizuku.Shizuku;

/** API24-only leaf. Identity capability only; no command execution or UserService claim. */
final class ShizukuBackendSession implements BackendSessions.Transport, IBinder.DeathRecipient {
  private final Context context;
  private final IBinder binder;
  private final int uid;
  private volatile boolean closed;
  private ShizukuBackendSession(Context c, IBinder b, int u) { context=c; binder=b; uid=u; }
  static BackendSessions.Transport openAuthorized(Context c) {
    if(!Shizuku.pingBinder() || Shizuku.isPreV11()) return null;
    if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED)
      throw new SecurityException("Shizuku authorization required");
    IBinder b=Shizuku.getBinder();
    int u=Shizuku.getUid();
    ShizukuBackendSession s=new ShizukuBackendSession(c,b,u);
    try { b.linkToDeath(s,0); } catch(RemoteException e) { s.closed=true; return null; }
    if(!s.valid()) { s.close(); return null; }
    return s;
  }
  public int uid() { if(!valid())throw new IllegalStateException("Session unavailable"); return uid; }
  public boolean valid() {
    return !closed && binder.isBinderAlive() && binder==Shizuku.getBinder()
        && context.checkSelfPermission("moe.shizuku.manager.permission.API_V23")==PackageManager.PERMISSION_GRANTED
        && Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED;
  }
  public void binderDied() { closed=true; }
  public void close() { closed=true; binder.unlinkToDeath(this,0); }
}
