package com.android.cts.kitsunebihome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Re-applies the optional softmod state after boot or an update. Not exported; only the three protected system
 * broadcasts are honored and no extras are read. The only direct-boot-aware component: it must not touch
 * credential-encrypted storage. At locked boot only device-protected storage may be read (by SoftmodSettings).
 */
public class MyPackageReplacedReceiver extends BroadcastReceiver {
  static boolean accepts(String a) {
    return Intent.ACTION_MY_PACKAGE_REPLACED.equals(a) || Intent.ACTION_BOOT_COMPLETED.equals(a)
        || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(a);
  }

  @Override public void onReceive(Context c, Intent i) {
    if (i == null || !accepts(i.getAction())) return;
    if (!SecureSettingsAccess.has(c, SecureSettingsAccess.WRITE_SECURE)) return;
    SecureSettingsAccess.ensure(c);
    try { SoftmodSettings.applySaved(c); } catch (RuntimeException e) { /* retried at BOOT_COMPLETED after unlock */ }
  }
}
