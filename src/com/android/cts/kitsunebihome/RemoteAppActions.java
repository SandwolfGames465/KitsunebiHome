package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Package-only actions. Never deserialize an Intent or accept arbitrary URI/component payloads. */
final class RemoteAppActions {
  private static final String PREFIX = "app:";
  private RemoteAppActions() {}
  static boolean validPackage(String p) {
    if (p == null || p.isEmpty() || p.length() > 255) return false;
    boolean first = true;
    for (int i=0; i<p.length(); i++) {
      char ch = p.charAt(i);
      if (ch == '.') { if (first) return false; first = true; continue; }
      boolean letter = ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z' || ch == '_';
      if (!letter && (first || ch < '0' || ch > '9')) return false;
      first = false;
    }
    return !first;
  }
  static String action(String p) { return validPackage(p) ? PREFIX + p : null; }
  static String packageName(String action) {
    if (action == null || !action.startsWith(PREFIX)) return null;
    String p = action.substring(PREFIX.length());
    return validPackage(p) ? p : null;
  }
  static Intent launchIntent(Context c, String action) {
    String p = packageName(action);
    if (p == null) return null;
    try {
      PackageManager pm = c.getPackageManager();
      ApplicationInfo info = pm.getApplicationInfo(p, 0);
      if (!info.enabled) return null;
      Intent i = pm.getLeanbackLaunchIntentForPackage(p);
      if (i == null) i = pm.getLaunchIntentForPackage(p);
      if (i == null || i.getComponent() == null || !p.equals(i.getComponent().getPackageName())) return null;
      return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    } catch (RuntimeException | PackageManager.NameNotFoundException missing) { return null; }
  }
  static String label(Context c, String action) {
    String p = packageName(action);
    if (p == null) return "Leave to system";
    try {
      ApplicationInfo info = c.getPackageManager().getApplicationInfo(p, 0);
      return "Open " + c.getPackageManager().getApplicationLabel(info) + " (" + p + ")";
    } catch (RuntimeException | PackageManager.NameNotFoundException missing) {
      return "Open " + p + " (unavailable)";
    }
  }
  static boolean launch(Context c, String action) {
    Intent i = launchIntent(c, action);
    if (i != null) {
      try {
        c.startActivity(i);
        // Only close the OSD after a successful handoff. Do not stop playback on a failed launch.
        GlobalOsd.dismiss();
        return true;
      } catch (RuntimeException blocked) { /* package removed or policy changed after resolution */ }
    }
    Toast.makeText(c, "App unavailable. Choose another app in Remote buttons.", Toast.LENGTH_LONG).show();
    return false;
  }
  static final class App {
    final String packageName, label;
    App(String p, String l) { packageName=p; label=l; }
  }
  static List<App> apps(Context c) {
    List<App> out = new ArrayList<App>();
    PackageManager pm = c.getPackageManager();
    try {
      for (ApplicationInfo info : pm.getInstalledApplications(0)) {
        if (launchIntent(c, action(info.packageName)) == null) continue;
        CharSequence label = pm.getApplicationLabel(info);
        out.add(new App(info.packageName, label == null ? info.packageName : label.toString()));
      }
    } catch (RuntimeException unavailable) { /* keep any entries already resolved */ }
    Collections.sort(out, new Comparator<App>() {
      public int compare(App a, App b) {
        int n = a.label.compareToIgnoreCase(b.label);
        return n != 0 ? n : a.packageName.compareTo(b.packageName);
      }
    });
    return out;
  }
}
