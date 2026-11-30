package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Process;
import java.util.*;

/** API25-only island. Public host access, current profile, no private providers or fake permission. */
final class SearchShortcuts {
  static void add(Context c, Set<String> visible, List<SearchModel.Entry> out) {
    try {
      LauncherApps service = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
      if (service == null || !service.hasShortcutHostPermission()) return;
      LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
      List<ShortcutInfo> shortcuts = service.getShortcuts(query, Process.myUserHandle()); if (shortcuts == null) return;
      int count = 0;
      for (ShortcutInfo s : shortcuts) if (count < 1500 && visible.contains(s.getPackage()) && s.isEnabled() && s.getShortLabel() != null) {
        out.add(new SearchModel.Entry(SearchModel.SHORTCUT, "shortcut:" + s.getPackage() + ":" + s.getId(), s.getShortLabel().toString(), "Shortcut", s.getId(), s.getPackage())); count++;
      }
    } catch (RuntimeException ignored) { /* Trying a launcher or locked profile may deny access. */ }
  }
  static void open(Context c, SearchModel.Entry e) {
    LauncherApps service = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
    if (service == null || !service.hasShortcutHostPermission()) throw new SecurityException("Set KitsunebiHome as the default launcher to use app shortcuts");
    service.startShortcut(e.pkg, e.target, null, null, Process.myUserHandle());
  }
}
