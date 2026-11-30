package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.Build;
import android.widget.Toast;
import java.util.Locale;

final class NativeSettings {
  static void launch(Context a, Intent intent) {
    try { a.startActivity(new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
    catch (RuntimeException e) { Toast.makeText(a, "Settings activity unavailable on this device", Toast.LENGTH_LONG).show(); }
  }

  static Intent amlogic(Context a) {
    PackageManager pm = a.getPackageManager();
    String[] packages = {"com.droidlogic.tv.settings", "com.droidlogic.tvsettings",
      "com.droidlogic.settings", "com.droidlogic.mboxsettings", "com.droidlogic.mboxlauncher", "com.android.tv.settings"};
    for (String p : packages) try {
      PackageInfo info = pm.getPackageInfo(p, PackageManager.GET_ACTIVITIES | PackageManager.GET_SHARED_LIBRARY_FILES);
      boolean vendor = p.startsWith("com.droidlogic.");
      if (!vendor) {
        String hardware = (Build.HARDWARE + " " + Build.BOARD).toLowerCase(Locale.US);
        vendor = hardware.contains("amlogic") || pm.hasSystemFeature("droidlogic.software.core") || pm.hasSystemFeature("droidlogic.tv.software.core");
        if (info.applicationInfo != null && info.applicationInfo.sharedLibraryFiles != null)
          for (String lib : info.applicationInfo.sharedLibraryFiles) if (lib.toLowerCase(Locale.US).contains("droidlogic")) vendor = true;
        if (info.activities != null) for (ActivityInfo ac : info.activities) if (ac.name.contains("droidlogic")) vendor = true;
      }
      if (!vendor || info.activities == null) continue;
      String[] preferred = {"MorePrefFragmentActivity", "SettingsMboxActivity", "MainSettings", "SettingsActivity", "MainActivity"};
      for (String name : preferred) for (ActivityInfo ac : info.activities) {
        if (!ac.name.endsWith("." + name)) continue;
        if (p.equals("com.droidlogic.mboxlauncher") && !ac.name.toLowerCase(Locale.US).contains("settings")) continue;
        Intent intent = allowed(a, ac); if (intent != null) return intent;
      }
      // Only settings activities, never open an alternate vendor launcher.
      for (ActivityInfo ac : info.activities) if (ac.name.toLowerCase(Locale.US).contains("settings")) {
        Intent intent = allowed(a, ac); if (intent != null) return intent;
      }
    } catch (PackageManager.NameNotFoundException | RuntimeException e) { /* Optional vendor package. */ }
    return null;
  }

  private static Intent allowed(Context a, ActivityInfo ac) {
    if (!ac.enabled || !ac.exported || ac.applicationInfo == null || !ac.applicationInfo.enabled) return null;
    if (ac.permission != null && a.getPackageManager().checkPermission(ac.permission, a.getPackageName()) != PackageManager.PERMISSION_GRANTED) return null;
    Intent intent = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(ac.packageName, ac.name));
    return intent.resolveActivity(a.getPackageManager()) == null ? null : intent;
  }
}
