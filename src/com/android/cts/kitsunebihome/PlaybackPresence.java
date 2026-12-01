package com.android.cts.kitsunebihome;

import android.os.IBinder;
import android.os.RemoteException;

/** Event-driven, in-memory player lifetime. No preferences, polling or frame-path IPC. */
final class PlaybackPresence {
  static volatile boolean active;
  static volatile IBinder owner;
  private static IBinder.DeathRecipient death;
  static synchronized void set(final IBinder binder) {
    clear(owner);
    if (binder == null) return;
    owner = binder;
    death = () -> clear(binder);
    active = true;
    try { binder.linkToDeath(death, 0); }
    catch (RemoteException gone) { clear(binder); }
    PerformanceReport.playbackChanged();
  }
  static synchronized void clear(IBinder binder) {
    if (owner != binder) return;
    if (owner != null && death != null) owner.unlinkToDeath(death, 0);
    owner = null; death = null; active = false;
    PerformanceReport.playbackChanged();
  }
}
