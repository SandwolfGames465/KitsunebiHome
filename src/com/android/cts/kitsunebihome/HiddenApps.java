package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Launcher visibility only. Pins, folders, categories and Android package state are never changed. */
final class HiddenApps {
  static final String KEY = "hiddenApps";
  static final String LABEL = "Hidden apps";
  private HiddenApps() {}

  static Set<String> get(SharedPreferences prefs) {
    // SharedPreferences owns its returned set. Never mutate it, even before an edit.
    return new HashSet<String>(prefs.getStringSet(KEY, Collections.<String>emptySet()));
  }

  static void setHidden(Context c, String pkg, boolean hidden) {
    if (pkg == null || pkg.length() == 0 || pkg.equals(c.getPackageName())) return;
    SharedPreferences prefs = c.getSharedPreferences("k", 0);
    Set<String> packages = get(prefs);
    boolean changed = hidden ? packages.add(pkg) : packages.remove(pkg);
    if (!changed) return;
    prefs.edit().putStringSet(KEY, packages).apply();
    LauncherSync.changed(c);
  }

  static final class Entry {
    final String pkg, label;
    Entry(String pkg, String label) { this.pkg = pkg; this.label = label; }
  }

  static List<Entry> entries(Context c) {
    List<Entry> entries = new ArrayList<Entry>();
    PackageManager pm = c.getPackageManager();
    for (String pkg : get(c.getSharedPreferences("k", 0))) {
      String label = pkg + " (not installed)";
      try {
        ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
        label = info.loadLabel(pm).toString() + "\n" + pkg;
      } catch (PackageManager.NameNotFoundException ignored) {
        // Keep missing packages visible here so reinstall does not silently reset privacy.
      }
      entries.add(new Entry(pkg, label));
    }
    Collections.sort(entries, new Comparator<Entry>() {
      public int compare(Entry a, Entry b) {
        int label = a.label.compareToIgnoreCase(b.label);
        return label != 0 ? label : a.pkg.compareTo(b.pkg);
      }
    });
    return entries;
  }

  static void show(final Context c) {
    final List<Entry> entries = entries(c);
    OsdDialog.Builder dialog = new OsdDialog.Builder(c).setTitle(LABEL);
    if (entries.isEmpty()) {
      dialog.setMessage("No hidden apps. Hold an icon in Apps or Games and choose Hide.").setPositiveButton("Done", null).show();
      return;
    }
    String[] labels = new String[entries.size()];
    boolean[] checked = new boolean[entries.size()];
    for (int i = 0; i < labels.length; i++) { labels[i] = entries.get(i).label; checked[i] = true; }
    dialog.setMessage("Checked apps are hidden from this launcher only. Clear a check to restore an app. Apps stay installed and enabled.")
      .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
        public void onClick(DialogInterface d, int which, boolean hidden) {
          setHidden(c, entries.get(which).pkg, hidden);
        }
      }).setPositiveButton("Done", null).show();
  }
}
