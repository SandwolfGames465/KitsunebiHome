package com.android.cts.kitsunebihome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

/** Overlay menus change prefs from any process or from the accessibility service. The launcher reloads from prefs through this package-restricted broadcast, and again on onResume. */
final class LauncherSync {
  static final String ACTION = "com.android.cts.kitsunebihome.PREFS_CHANGED";
  private LauncherSync() {}
  static void changed(Context c) {
    try { c.sendBroadcast(new Intent(ACTION).setPackage(c.getPackageName()), RemoteControl.PERMISSION); } catch (RuntimeException ignored) {}
  }
  static BroadcastReceiver register(Context c, final Runnable reload) {
    BroadcastReceiver r = new BroadcastReceiver() { @Override public void onReceive(Context x, Intent i) { if (i != null && ACTION.equals(i.getAction())) reload.run(); } };
    IntentFilter f = new IntentFilter(ACTION);
    if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, RemoteControl.PERMISSION, null, Context.RECEIVER_NOT_EXPORTED); else c.registerReceiver(r, f, RemoteControl.PERMISSION, null);
    return r;
  }
}
