package com.android.cts.kitsunebihome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Re-applies the optional softmod state after boot or an update. Not exported; only the three protected system
 * broadcasts are honored and no extras are read. The only direct-boot-aware component: it must not touch
 * credential-encrypted storage while locked. At locked boot only device-protected storage may be read (by SoftmodSettings).
 */
public class MyPackageReplacedReceiver extends BroadcastReceiver {
  static boolean accepts(String a) {
    return Intent.ACTION_MY_PACKAGE_REPLACED.equals(a) || Intent.ACTION_BOOT_COMPLETED.equals(a)
        || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(a);
  }

  @Override public void onReceive(Context c, Intent i) {
    if (i == null || !accepts(i.getAction())) return;

    // Loopback key is credential-protected/no-backup. Never touch it at locked boot.
    // Missing WSS must not prevent the opt-in bootstrap from obtaining WSS first.
    if (!"android.intent.action.LOCKED_BOOT_COMPLETED".equals(i.getAction()) && AdbLoopback.enabled(c) && AdbLoopback.unlocked(c)) {
      final PendingResult pending = goAsync();
      if (!AdbLoopback.request(c, pending, new AdbLoopback.Result(){public void done(boolean ok){try{if(!ok)restoreExisting(c);}finally{if(pending!=null)pending.finish();}}}))
        { restoreExisting(c); if(pending!=null)pending.finish(); }
      return;
    }
    restoreExisting(c);
  }
  static void restoreExisting(Context c) {
    if (!SecureSettingsAccess.has(c, SecureSettingsAccess.WRITE_SECURE)) return;
    SecureSettingsAccess.ensure(c);
    // JobScheduler is unavailable before unlock; BOOT_COMPLETED schedules the settling window.
    try {
      android.os.UserManager users = (android.os.UserManager)c.getSystemService(Context.USER_SERVICE);
      if (android.os.Build.VERSION.SDK_INT < 24 || (users != null && users.isUserUnlocked())) CarrierBootJob.schedule(c);
    } catch (RuntimeException ignored) { }
    try { SoftmodSettings.applySaved(c); } catch (RuntimeException e) { /* retried at BOOT_COMPLETED after unlock */ }
  }
}
