package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Top-level OSD "Tab Management": add, remove, reorder tabs, Files, recents row. Context and prefs only. */
final class TabManagement {
  static final String FILES = TabOrder.FILES;

  /** Widget picking needs an Activity result, so it is an explicit external launch of the launcher, only after the user picks it. */
  static void pickWidget(Context c, boolean full) {
    if (c instanceof MainActivity) { ((MainActivity) c).pickWidget(full); return; }
    try { c.startActivity(new Intent(c, MainActivity.class).putExtra("pickWidgetFull", full).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); }
    catch (RuntimeException e) { Toast.makeText(c, "Could not open the widget picker", Toast.LENGTH_LONG).show(); }
  }

  static void show(final Context a) {
    final TabState s = TabState.load(a);
    final boolean files = s.tabs.contains(FILES), recents = s.sp.getBoolean("showRecents", false);
    final boolean hideDock = s.sp.getBoolean("hideDock", false);
    final List<String> items = new ArrayList<String>();
    if (DeviceClassification.kind(a) == DeviceFormFactor.Kind.HYBRID)
      items.add("Device presentation: " + (DevicePresentation.television(a) ? "TV" : "Tablet") + " (tap to change)");
    items.add("Add tab"); items.add("Remove or reorder tabs");
    if (s.widgetsOk) items.add("Add fullscreen widget tab");
    items.add(files ? "Files tab: ON (tap to disable)" : "Files tab: OFF (tap to enable)");
    items.add(recents ? "Recents row on Home: ON (tap to disable)" : "Recents row on Home: OFF (tap to enable)");
    items.add(hideDock ? "Hide dock: ON (tap to show)" : "Hide dock: OFF (tap to hide)");
    items.add("Dock columns: " + s.dockCols() + " (tap to change)");
    final boolean dockRight = !"left".equals(s.sp.getString(MainActivity.DOCK_SIDE_KEY, "right"));
    items.add("Landscape dock side: " + (dockRight ? "Right" : "Left") + " (tap to change)");
    final boolean hideSearch = s.sp.getBoolean(MainActivity.HIDE_SEARCH_KEY, CompactClass.is(a)), hideShop = s.sp.getBoolean(MainActivity.HIDE_SHOP_KEY, CompactClass.is(a));
    items.add(hideSearch ? "Hide Search Bar: ON (tap to show)" : "Hide Search Bar: OFF (tap to hide)");
    items.add(hideShop ? "Hide F-Droid Icon: ON (tap to show)" : "Hide F-Droid Icon: OFF (tap to hide)");
    new OsdDialog.Builder(a).setTitle("Tab Management").setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String c = items.get(w);
        if (c.startsWith("Device presentation:")) HybridPresentationPrompt.choose(a, null);
        else if (c.equals("Add tab")) addTab(a);
        else if (c.startsWith("Remove")) manage(a);
        else if (c.startsWith("Add fullscreen")) pickWidget(a, true);
        else if (c.startsWith("Files")) {
          boolean on = !s.tabs.contains(FILES);
          if (on) TabOrder.setFiles(s.tabs, true); else TabOrder.remove(s.tabs, "home", FILES);
          s.save();
          Toast.makeText(a, on ? "Files tab enabled" : "Files tab disabled", Toast.LENGTH_SHORT).show();
        } else if (c.startsWith("Hide dock")) {
          s.sp.edit().putBoolean("hideDock", !hideDock).apply(); LauncherSync.changed(a);
        } else if (c.startsWith("Landscape dock side")) {
          s.sp.edit().putString(MainActivity.DOCK_SIDE_KEY, dockRight ? "left" : "right").apply(); LauncherSync.changed(a);
        } else if (c.startsWith("Hide Search Bar")) {
          s.sp.edit().putBoolean(MainActivity.HIDE_SEARCH_KEY, !hideSearch).apply(); LauncherSync.changed(a);
        } else if (c.startsWith("Hide F-Droid Icon")) {
          s.sp.edit().putBoolean(MainActivity.HIDE_SHOP_KEY, !hideShop).apply(); LauncherSync.changed(a);
        } else if (c.startsWith("Dock columns")) {
          dockColumns(a);
        } else {
          s.sp.edit().putBoolean("showRecents", !recents).apply(); LauncherSync.changed(a);
        }
      }
    }).setNegativeButton("Back", null).show();
  }

  static void addTab(final Context a) {
    final TabState s = TabState.load(a);
    final List<String> avail = TabOrder.available(s.tabs, s.widgetsOk, s.recoOk, s.liveTvOk);
    if (s.widgetsOk) avail.add("(fullscreen widget page)");
    if (avail.isEmpty()) { Toast.makeText(a, "All tabs are already shown", Toast.LENGTH_SHORT).show(); return; }
    new OsdDialog.Builder(a).setTitle("Add tab").setItems(avail.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String t = avail.get(w);
        if (s.widgetsOk && t.equals("(fullscreen widget page)")) { pickWidget(a, true); return; }
        if (t.equals("recommendations")) s.sp.edit().putBoolean("recoEnabled", true).apply();
        s.tabs.add(t); s.save();
      }}).show();
  }

  private static void dockColumns(final Context a) {
    final TabState s = TabState.load(a);
    final int cur = s.dockCols(); String[] names = new String[6];
    for (int i = 0; i < 6; i++) names[i] = (i + 3) + (i + 3 == cur ? " (current)" : "");
    new OsdDialog.Builder(a).setTitle("Dock columns").setItems(names, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { s.sp.edit().putInt("dockCols", w + 3).apply(); LauncherSync.changed(a); }
    }).setNegativeButton("Back", null).show();
  }

  private static void manage(final Context a) {
    final TabState s = TabState.load(a);
    final List<String> ids = new ArrayList<String>(s.tabs);
    String[] names = new String[ids.size()]; for (int i = 0; i < names.length; i++) names[i] = TabState.name(ids.get(i));
    new OsdDialog.Builder(a).setTitle("Remove or reorder tabs").setItems(names, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { tabMenu(a, ids.get(w)); }
    }).setNegativeButton("Done", null).show();
  }

  static void tabMenu(final Context a, final String id) {
    final String[] o = {"Move left", "Move right", "Remove tab"};
    new OsdDialog.Builder(a).setTitle(TabState.name(id)).setItems(o, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        TabState s = TabState.load(a);
        int i = s.tabs.indexOf(id);
        if (w == 0 && i > 0) Collections.swap(s.tabs, i, i - 1);
        if (w == 1 && i >= 0 && i < s.tabs.size() - 1) Collections.swap(s.tabs, i, i + 1);
        if (w == 2 && !id.equals("home")) { TabOrder.remove(s.tabs, "home", id); if (id.equals("recommendations")) s.sp.edit().putBoolean("recoEnabled", false).apply(); }
        s.save();
      }}).show();
  }
}
