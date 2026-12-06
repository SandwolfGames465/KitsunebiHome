package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Left softkey destination is a bounded tab id or package, never an arbitrary intent. */
final class CompactTarget {
  static final String KEY = "compactLeftTarget";
  static final String DEFAULT = "tab:notifications";
  static boolean tab(String id) {
    if ("home".equals(id) || "files".equals(id)) return true;
    for (String known : TabOrder.ADDABLE) if (known.equals(id)) return true;
    return false;
  }
  static boolean tab(Context c, String id) {
    return tab(id) || id.startsWith("w:") && TabState.load(c).full.contains(id);
  }
  static String read(Context c) {
    String value = c.getSharedPreferences("k",0).getString(KEY, DEFAULT);
    if (value != null && value.startsWith("tab:") && tab(c,value.substring(4))) return value;
    if (RemoteAppActions.packageName(value) != null) return value;
    return DEFAULT;
  }
  static String label(Context c) {
    String target = read(c);
    return target.startsWith("tab:") ? TabState.name(target.substring(4)) : RemoteAppActions.label(c,target);
  }
  /** The compact strip needs the app name, not the Settings action summary. */
  static String stripLabel(Context c) {
    String target = read(c);
    if (target.startsWith("tab:")) return TabState.name(target.substring(4));
    String pkg = RemoteAppActions.packageName(target);
    try {
      android.content.pm.PackageManager pm = c.getPackageManager();
      CharSequence name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
      return name == null || name.toString().trim().isEmpty() ? pkg : name.toString();
    } catch (RuntimeException | android.content.pm.PackageManager.NameNotFoundException missing) {
      return pkg;
    }
  }
  static void set(Context c, String target) {
    if (target == null || !(target.startsWith("tab:") && tab(c,target.substring(4)))
        && RemoteAppActions.packageName(target) == null) return;
    c.getSharedPreferences("k",0).edit().putString(KEY,target).apply();
    LauncherSync.changed(c);
  }
  static void run(MainActivity a) {
    String target = read(a);
    if (!target.startsWith("tab:")) {
      // Re-resolve at activation; removal, disabling or policy races must not launch anything else.
      android.content.Intent intent = RemoteAppActions.launchIntent(a,target);
      if (intent != null) try { a.startActivity(intent); return; } catch (RuntimeException blocked) {}
      Toast.makeText(a,"App unavailable. Choose another left softkey target.",Toast.LENGTH_LONG).show();
      return;
    }
    String id = target.substring(4);
    if (TabOrder.unavailable(id,a.widgetsOk,a.recoOk,TabState.detectLiveTv(a))) {
      Toast.makeText(a,"That tab is unavailable on this device.",Toast.LENGTH_SHORT).show(); return;
    }
    // Open directly without changing the user's saved tab list or its customization marker.
    a.select(id);
  }
  static void pick(final Context c) {
    final List<String> values = new ArrayList<String>(), labels = new ArrayList<String>();
    values.add("tab:home"); labels.add("Home");
    values.add("tab:files"); labels.add("Files");
    for (String id : TabOrder.ADDABLE) { values.add("tab:"+id); labels.add(TabState.name(id)); }
    for (String id : TabState.load(c).full) if (id.startsWith("w:")) {
      values.add("tab:"+id); labels.add("Widget page ("+id+")");
    }
    for (RemoteAppActions.App app : RemoteAppActions.apps(c)) {
      values.add(RemoteAppActions.action(app.packageName)); labels.add(app.label+" ("+app.packageName+")");
    }
    new OsdDialog.Builder(c).setTitle("Left softkey destination")
      .setItems(labels.toArray(new String[0]),new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d,int which) { set(c,values.get(which)); }
      }).setNegativeButton("Cancel",null).show();
  }
  private CompactTarget() {}
}
