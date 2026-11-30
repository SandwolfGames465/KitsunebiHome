package com.android.cts.kitsunebihome;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

/** Uninstall request with a fallback to app details. Pure flow so it can be tested with a fake launcher. */
final class Uninstall {
  private Uninstall() {}
  static final int DELETE = 0, DETAILS = 1, FAILED = 2;
  interface Launcher { boolean resolves(Intent i); void start(Intent i); }

  static Intent delete(String pkg) { return new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
  static Intent details(String pkg) { return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }

  /** Tries the uninstall dialog, then app details. Returns which one opened, or FAILED. */
  static int request(Launcher l, String pkg) {
    Intent d = delete(pkg);
    if (l.resolves(d)) {
      try { l.start(d); return DELETE; } catch (ActivityNotFoundException e) {} catch (SecurityException e) {}
    }
    try { l.start(details(pkg)); return DETAILS; } catch (ActivityNotFoundException e) {} catch (SecurityException e) {}
    return FAILED;
  }
}
