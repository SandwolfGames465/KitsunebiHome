package com.android.cts.kitsunebihome;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;

/** Context-only view of the launcher tab list, read from and written to prefs. Used by overlay menus; no Activity or view needed. */
final class TabState {
  final Context c; final SharedPreferences sp;
  final List<String> tabs; List<String> full;
  final boolean widgetsOk, recoOk, liveTvOk;

  private TabState(Context c) {
    this.c = c; sp = c.getSharedPreferences("k", 0);
    widgetsOk = detectWidgets(c); recoOk = detectReco(c); liveTvOk = detectLiveTv(c);
    String saved = sp.getString("tabs", null); boolean custom = sp.getBoolean("tabsCustomized", false), recoOn = sp.getBoolean("recoEnabled", false);
    boolean televisionDefaults = DevicePresentation.television(c);
    full = new ArrayList<String>(TabOrder.resolve(saved, custom, recoOn, true, true, true, televisionDefaults));
    tabs = new ArrayList<String>(TabOrder.resolve(saved, custom, recoOn, widgetsOk, recoOk, liveTvOk, televisionDefaults));
  }
  static TabState load(Context c) { return new TabState(c); }

  void save() {
    StringBuilder sb = new StringBuilder();
    full = TabOrder.merge(full, tabs, widgetsOk, recoOk, liveTvOk);
    for (String s : full) { if (sb.length() > 0) sb.append(','); sb.append(s); }
    sp.edit().putString("tabs", sb.toString()).putBoolean("tabsCustomized", true).apply();
    LauncherSync.changed(c);
  }
  int dockCols() { return Math.max(3, Math.min(8, sp.getInt("dockCols", 5))); }
  static String name(String id) {
    if (id.startsWith("w:")) return "Widget";
    if (id.equals("audiobooks")) return "Audiobooks"; if (id.equals("books")) return "Books"; if (id.equals("documents")) return "Documents"; if (id.equals("livetv")) return "Live TV";
    return id.substring(0, 1).toUpperCase() + id.substring(1);
  }
  /** A configured slot counts even if unreachable, empty, uncached, or missing XMLTV. */
  static boolean detectLiveTv(Context c) {
    for (int i = 0; i < LiveData.SLOTS; i++) if (!LiveData.m3u(c, i).trim().isEmpty()) return true;
    return false;
  }
  static boolean detectWidgets(Context c) {
    try {
      PackageManager pm = c.getPackageManager();
      boolean feat = pm.hasSystemFeature("android.software.app_widgets") || Build.VERSION.SDK_INT < 29;
      boolean pick = pm.resolveActivity(new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK), 0) != null;
      boolean bind = pm.resolveActivity(new Intent("android.appwidget.action.APPWIDGET_BIND"), 0) != null;
      return feat && (pick || bind);
    } catch (Throwable t) { return false; }
  }
  static boolean detectReco(Context c) {
    try { return Build.VERSION.SDK_INT >= 21 && c.getPackageManager().resolveContentProvider("android.media.tv", 0) != null; }
    catch (Throwable t) { return false; }
  }
}
