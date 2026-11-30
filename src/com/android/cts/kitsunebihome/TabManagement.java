package com.android.cts.kitsunebihome;

import android.content.DialogInterface;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Top-level OSD "Tab Management": add, remove, reorder tabs, Files, recents row. */
final class TabManagement {
  static final String FILES = TabOrder.FILES;

  static void show(final MainActivity a) {
    final boolean files = a.tabs.contains(FILES), recents = a.sp.getBoolean("showRecents", false);
    final boolean hideDock = a.sp.getBoolean("hideDock", false);
    final List<String> items = new ArrayList<String>();
    items.add("Add tab"); items.add("Remove or reorder tabs");
    if (a.widgetsOk) items.add("Add fullscreen widget tab");
    items.add(files ? "Files tab: ON (tap to disable)" : "Files tab: OFF (tap to enable)");
    items.add(recents ? "Recents row on Home: ON (tap to disable)" : "Recents row on Home: OFF (tap to enable)");
    items.add(hideDock ? "Hide dock: ON (tap to show)" : "Hide dock: OFF (tap to hide)");
    items.add("Dock columns: " + a.dockCols() + " (tap to change)");
    new OsdDialog.Builder(a).setTitle("Tab Management").setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String c = items.get(w);
        if (c.equals("Add tab")) a.addTab();
        else if (c.startsWith("Remove")) manage(a);
        else if (c.startsWith("Add fullscreen")) a.pickWidget(true);
        else if (c.startsWith("Files")) {
          boolean on = !a.tabs.contains(FILES);
          if (on) TabOrder.setFiles(a.tabs, true); else a.cur = TabOrder.remove(a.tabs, a.cur, FILES);
          a.saveTabs(); a.refreshTabs(); a.select(a.cur);
          Toast.makeText(a, on ? "Files tab enabled" : "Files tab disabled", Toast.LENGTH_SHORT).show();
        } else if (c.startsWith("Hide dock")) {
          a.sp.edit().putBoolean("hideDock", !hideDock).apply(); a.select(a.cur);
        } else if (c.startsWith("Dock columns")) {
          dockColumns(a);
        } else {
          a.sp.edit().putBoolean("showRecents", !recents).apply(); a.select(a.cur);
        }
      }
    }).setNegativeButton("Back", null).show();
  }

  private static void dockColumns(final MainActivity a) {
    final int cur = a.dockCols(); String[] names = new String[6];
    for (int i = 0; i < 6; i++) names[i] = (i + 3) + (i + 3 == cur ? " (current)" : "");
    new OsdDialog.Builder(a).setTitle("Dock columns").setItems(names, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { a.sp.edit().putInt("dockCols", w + 3).apply(); a.select(a.cur); }
    }).setNegativeButton("Back", null).show();
  }

  private static void manage(final MainActivity a) {
    final List<String> ids = new ArrayList<String>(a.tabs);
    String[] names = new String[ids.size()]; for (int i = 0; i < names.length; i++) names[i] = a.tabName(ids.get(i));
    new OsdDialog.Builder(a).setTitle("Remove or reorder tabs").setItems(names, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { a.tabMenu(ids.get(w)); }
    }).setNegativeButton("Done", null).show();
  }
}
