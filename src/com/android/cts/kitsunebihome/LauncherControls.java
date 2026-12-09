package com.android.cts.kitsunebihome;

import android.app.*;
import android.appwidget.AppWidgetProviderInfo;
import android.content.*;
import android.content.pm.PackageInfo;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

final class LauncherControls {
  private static final String[] STORES = {
    "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify",
    "com.machiav3lli.fdroid", "in.sunilpaulmathew.izzyondroid"
  };

  static String storePackage(MainActivity a) {
    for (String p : STORES) if (a.getPackageManager().getLaunchIntentForPackage(p) != null) return p;
    return null;
  }

  static ImageView button(final MainActivity a, String description) {
    ImageView b = new ImageView(a);
    b.setLayoutParams(new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
    b.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
    b.setScaleType(ImageView.ScaleType.FIT_CENTER);
    b.setBackground(a.focusBg(0)); b.setFocusable(true); b.setClickable(true);
    b.setContentDescription(description);
    return b;
  }

  static ImageView shopButton(final MainActivity a) {
    ImageView b = button(a, "Shop");
    updateShop(a, b);
    b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { a.getMore(); }});
    return b;
  }

  static void updateShop(MainActivity a, ImageView b) {
    String p = storePackage(a);
    if (p != null) {
      try {
        b.setImageDrawable(a.getPackageManager().getApplicationIcon(p));
        b.setContentDescription("Shop, " + a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(p, 0)));
        return;
      } catch (Exception e) { /* Use bundled logo if the app disappeared. */ }
    }
    try (InputStream in = a.getAssets().open("fdroid-logo.png")) {
      b.setImageDrawable(Drawable.createFromStream(in, "F-Droid"));
    } catch (IOException e) { android.util.Log.w("LauncherControls", "Missing shop logo", e); }
    b.setContentDescription("Shop, get F-Droid");
  }

  static ImageView menuButton(final MainActivity a) {
    final ImageView b = button(a, "Launcher menu");
    b.setImageDrawable(new Drawable() {
      final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
      public void draw(Canvas c) {
        Rect r = getBounds(); paint.setColor(0xffffffff); paint.setStrokeWidth(a.dp(2));
        for (int i = 1; i <= 3; i++) {
          float y = r.top + r.height() * i / 4f;
          c.drawLine(r.left, y, r.right, y, paint);
        }
        if(UpdaterAvailability.pending) UpdateWarningDrawable.drawBadge(c,r);
      }
      public void setAlpha(int v) { paint.setAlpha(v); }
      public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
      public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    });
    UpdaterBadge.bindMenu(b);
    b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { show(a, v); }});
    return b;
  }

  private static TextView row(final MainActivity a, LinearLayout body, String label) {
    TextView t = new TextView(a); t.setText(label); t.setTextColor(0xffffffff); t.setTextSize(16);
    t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
    t.setMinHeight(a.dp(52)); t.setFocusable(true); t.setClickable(true); t.setBackground(a.focusBg(0));
    body.addView(t, new LinearLayout.LayoutParams(-1, -2)); return t;
  }

  private static void action(final MainActivity a, LinearLayout body, final Dialog d, String label, final Runnable run) {
    row(a, body, label).setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { d.dismiss(); run.run(); }
    });
  }

  private static void toggle(final MainActivity a, LinearLayout body, String label, String key, final Runnable changed) {
    final String pref = key;
    Switch sw = new Switch(a); sw.setText(label); sw.setTextSize(16); sw.setTextColor(0xffffffff);
    sw.setMinHeight(a.dp(56)); sw.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
    sw.setFocusable(true); sw.setBackground(a.focusBg(0)); sw.setChecked(a.sp.getBoolean(key, ("hideGamesFromApps".equals(key) || AudioNormalization.KEY.equals(key))));
    body.addView(sw, new LinearLayout.LayoutParams(-1, -2));
    sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
      public void onCheckedChanged(CompoundButton b, boolean value) {
        a.sp.edit().putBoolean(pref, value).apply(); changed.run();
      }
    });
  }

  /** One row of a settings menu. section is a GlobalOsd section id ("system" has none and opens Android settings). */
  static final class MenuEntry {
    final String label, section;
    MenuEntry(String label, String section) { this.label = label; this.section = section; }
  }

  /** The single source for the top-level OSD rows. Both the launcher menu and the global overlay read this. Conditions are checked on every call. */
  static java.util.List<MenuEntry> topLevelModel(android.content.Context c) {
    java.util.List<MenuEntry> m = new java.util.ArrayList<MenuEntry>();
    m.add(new MenuEntry("System Settings", "system"));
    m.add(new MenuEntry("Kitsunebi Settings", "kitsunebi"));
    if (SoftmodSettings.granted(c)) m.add(new MenuEntry("Softmod Settings", "softmod"));
    m.add(new MenuEntry(AccessibilitySettings.LABEL, "accessibility"));
    return m;
  }

  /** Launcher-specific entries retain their existing routes and per-device conditions. */
  static java.util.List<MenuEntry> kitsunebiModel(Context c) {
    java.util.List<MenuEntry> m = new java.util.ArrayList<MenuEntry>();
    m.add(new MenuEntry("General Settings", "general"));
    if (compactAppsActions(c)) {
      m.add(new MenuEntry("Get More Apps", "getMoreApps"));
      m.add(new MenuEntry("Order", "appsOrder"));
    }
    m.add(new MenuEntry(UpdaterSettings.LABEL, "updater"));
    if (!HostInputs.detected(c).isEmpty()) m.add(new MenuEntry("Video Inputs", "inputs"));
    if (NativeSettings.amlogic(c) != null) m.add(new MenuEntry("AmLogic Settings", "amlogic"));
    m.add(new MenuEntry("Tab Management", "tabs"));
    m.add(new MenuEntry("Live TV Settings", "live"));
    m.add(new MenuEntry("Libraries & Paths", "libraries"));
    m.add(new MenuEntry("File Manager Settings", "files"));
    return m;
  }

  private static void kitsunebiSettings(final Context a) {
    final java.util.List<MenuEntry> entries = kitsunebiModel(a);
    String[] labels = new String[entries.size()];
    for (int i = 0; i < labels.length; i++) labels[i] = entries.get(i).label;
    OsdDialog dialog = new OsdDialog.Builder(a).setTitle("Kitsunebi Settings")
      .setItems(labels, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int which) { open(a, entries.get(which).section); }
      }).setNegativeButton("Back", null).create();
    for (int i = 0; i < entries.size(); i++)
      if ("updater".equals(entries.get(i).section))
        UpdaterBadge.bindEntry((TextView) dialog.body.getChildAt(i), entries.get(i).label);
    dialog.show();
  }

  static boolean compactAppsActions(Context c) {
    return c instanceof MainActivity ? ((MainActivity) c).flip48()
      : CompactClass.is(c) && c.getResources().getConfiguration().orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE;
  }

  /** Opens a section by id. Unknown ids do nothing. Softmod is re-checked at selection time. */
  static void open(final Context a, String section) {
    if ("system".equals(section)) NativeSettings.launch(a, new Intent(android.provider.Settings.ACTION_SETTINGS));
    else if ("kitsunebi".equals(section)) kitsunebiSettings(a);
    else if ("general".equals(section)) general(a);
    else if (("getMoreApps".equals(section) || "appsOrder".equals(section)) && compactAppsActions(a)) launcherAction(a, section);
    else if ("updater".equals(section)) UpdaterSettings.show(a, UpdaterController.get(a));
    else if ("inputs".equals(section)) { if (!HostInputs.detected(a).isEmpty()) HostInputs.show(a); }
    else if ("amlogic".equals(section)) { Intent aml = NativeSettings.amlogic(a); if (aml != null) NativeSettings.launch(a, aml); }
    else if ("captions".equals(section)) SystemCaptionSettings.open(a);
    else if ("tabs".equals(section)) TabManagement.show(a);
    else if ("live".equals(section)) liveSettings(a);
    else if ("libraries".equals(section)) LibrarySettings.show(a);
    else if ("files".equals(section)) fileSettings(a);
    else if ("accessibility".equals(section)) AccessibilitySettings.show(a);
    else if ("softmod".equals(section)) { if (SoftmodSettings.granted(a)) SoftmodSettings.show(a); }
  }
  static void open(final MainActivity a, View anchor, String section) { open((Context) a, section); }

  private static android.content.SharedPreferences sp(Context a) { return a.getSharedPreferences("k", 0); }
  private static void external(Context a, Class<?> cls) { a.startActivity(new Intent(a, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
  /** Pickers and wallpaper screens need an Activity, so these are explicit external launches the user chose. */
  private static void launcherAction(Context a, String action) {
    if (a instanceof MainActivity) { ((MainActivity) a).runLauncherAction(action); return; }
    try { a.startActivity(new Intent(a, MainActivity.class).putExtra("launcherAction", action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); }
    catch (RuntimeException e) { Toast.makeText(a, "Could not open that screen", Toast.LENGTH_LONG).show(); }
  }

  static void show(final MainActivity a, final View anchor) { GlobalOsd.open(a); }
  static void showOsd(final MainActivity a) { GlobalOsd.open(a); }

  private static void toggleRow(final Context a, final List<String> labels, final List<Runnable> acts, final String label, final String key, final boolean def, final Runnable after) {
    final boolean on = sp(a).getBoolean(key, def);
    labels.add(label + ": " + (on ? "ON" : "OFF") + " (tap to change)");
    acts.add(new Runnable() { public void run() { sp(a).edit().putBoolean(key, !on).apply(); LauncherSync.changed(a); if (after != null) after.run(); }});
  }

  static void fileSettings(final Context a) {
    final List<String> labels = new ArrayList<String>();
    final List<Runnable> acts = new ArrayList<Runnable>();
    toggleRow(a, labels, acts, "Show hidden files and disks", FileVisibility.KEY, false,
        new Runnable() { public void run() { fileSettings(a); } });
    new OsdDialog.Builder(a).setTitle("File Manager Settings")
        .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
          public void onClick(DialogInterface d, int which) { acts.get(which).run(); }
        }).setNegativeButton("Close", null).show();
  }

  /** Internal configuration stays in Context-only overlay windows. */
  static void general(final Context a) {
    final List<String> labels = new ArrayList<String>(); final List<Runnable> acts = new ArrayList<Runnable>();
    labels.add("Permissions"); acts.add(new Runnable() { public void run() { PermissionMenu.show(a); }});
    labels.add(HiddenApps.LABEL); acts.add(new Runnable() { public void run() { HiddenApps.show(a); }});
    if (CompactClass.is(a)) { labels.add("Left softkey: " + CompactTarget.label(a)); acts.add(() -> CompactTarget.pick(a)); }
    labels.add("Remote buttons"); acts.add(new Runnable() { public void run() { RemoteButtonsMenu.show(a); }});
    toggleRow(a, labels, acts, "Debug overlay", "debugOverlay", false, new Runnable() { public void run() { PlayerActivity p = RemoteActions.player(); if (p != null) p.updateBanner(); }});
    toggleRow(a, labels, acts, "Volume normalization", AudioNormalization.KEY, true, new Runnable() { public void run() { Toast.makeText(a, "Applies the next time playback opens", Toast.LENGTH_SHORT).show(); }});
    if (StatusIp.offered(a)) { labels.add("Clock format: " + ClockFormat.LABELS[ClockFormat.get(a)]); acts.add(new Runnable(){public void run(){ClockFormat.menu(a);}}); }
    if (StatusIp.offered(a)) toggleRow(a, labels, acts, "Show IP on Status Bar", StatusIp.KEY, false, null);
    labels.add("Launcher wallpaper"); acts.add(new Runnable() { public void run() { launcherAction(a, "wallpaper"); }});
    toggleRow(a, labels, acts, "Force app wallpaper", "wallForce", false, null);
    toggleRow(a, labels, acts, "Aero glass dock", AeroDockBackground.KEY, true, new Runnable() { public void run() { LauncherSync.changed(a); }});
    toggleRow(a, labels, acts, "Hide Games from Apps", "hideGamesFromApps", true, null);
    final TabState ts = TabState.load(a);
    if (ts.widgetsOk) for (java.util.Map.Entry<String, String> location : WidgetButtons.locations(ts.tabs).entrySet())
      toggleRow(a, labels, acts, "Hide + Add widget on " + location.getValue(), WidgetButtons.key(location.getKey()), false, null);
    if (ts.widgetsOk || !HostInputs.detected(a).isEmpty()) { labels.add("Widgets"); acts.add(new Runnable() { public void run() { widgets(a); }}); }
    final boolean dataShown = !DataWidgetVisibility.hidden(sp(a));
    labels.add("Data usage widget: " + (dataShown ? "ON" : "OFF") + " (tap to change)");
    acts.add(new Runnable() { public void run() {
      DataWidgetVisibility.setShown(sp(a), !dataShown); LauncherSync.changed(a);
    }});
    labels.add("Data usage widget settings"); acts.add(new Runnable() { public void run() { data(a); }});
    final LauncherProbe.Probe perf = LauncherProbe.get(a);
    if (LauncherProbe.AVAILABLE) {
      labels.add("Performance report: " + perf.status());
      acts.add(() -> perf.menu(a));
      labels.add("Share or copy saved performance report");
      acts.add(() -> perf.shareMenu(a));
    }
    labels.add("About / version"); acts.add(new Runnable() { public void run() { about(a); }});
    new OsdDialog.Builder(a).setTitle("General Settings").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { acts.get(w).run(); }
    }).setNegativeButton("Back", null).show();
  }

  private static void data(final Context a) {
    final boolean hidden = DataWidgetVisibility.hidden(sp(a));
    final boolean ip = DataWidgetIp.offered(a); final String id = DataUnits.DEFAULT_ID;
    final java.util.List<String> o = new java.util.ArrayList<String>(java.util.Arrays.asList(hidden ? "Restore data widget" : "Hide data widget", "Period", "Billing cycle day"));
    if (ip) o.add("Show IP");
    o.add("Units..."); o.add("Decimal or binary..."); o.add("Bandwidth bytes or bits..."); o.add("Refresh rate...");
    final int u = ip ? 4 : 3;
    new OsdDialog.Builder(a).setTitle("Data usage widget").setItems(o.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { sp(a).edit().putBoolean("dataHidden", !hidden).apply(); LauncherSync.changed(a); }
      if (w == 1) dataModePick(a); if (w == 2) cycleDayPick(a); if (ip && w == 3) dataIpPick(a);
      if (w == u) dataPick(a, id, 0); if (w == u + 1) dataPick(a, id, 1); if (w == u + 2) dataPick(a, id, 2); if (w == u + 3) dataPick(a, id, 3);
    }}).setNegativeButton("Cancel", null).show();
  }

  private static void widgets(final Context a) {
    final List<String> choices = new ArrayList<String>();
    if (TabState.load(a).widgetsOk) {
      choices.add("Add widget to Home"); choices.add("Add widget to Widgets tab"); choices.add("Add fullscreen widget tab");
      choices.add("Search bar widget"); choices.add("Remove, resize or reorder widgets");
    }
    choices.add("Add shortcut to Home");
    if (!HostInputs.detected(a).isEmpty()) choices.add(sp(a).getBoolean("inputsWidget", false) ? "Remove Inputs widget" : "Add Inputs widget");
    new OsdDialog.Builder(a).setTitle("Widgets").setItems(choices.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String choice = choices.get(w);
        if (choice.equals("Add shortcut to Home")) HomeShortcuts.picker(a);
        if (choice.equals("Add widget to Home")) launcherAction(a, "pickHome");
        if (choice.equals("Add widget to Widgets tab")) {
          launcherAction(a, "pickWidgetsTab");
        }
        if (choice.equals("Add fullscreen widget tab")) TabManagement.pickWidget(a, true);
        if (choice.equals("Search bar widget")) searchMenu(a);
        if (choice.equals("Remove, resize or reorder widgets")) manageWidgets(a);
        if (choice.endsWith("Inputs widget")) {
          sp(a).edit().putBoolean("inputsWidget", choice.startsWith("Add")).putString("inputsPlace", "home").apply(); LauncherSync.changed(a);
        }
      }
    }).setNegativeButton("Cancel", null).show();
  }

  private static void liveSettings(final Context a) {
    new OsdDialog.Builder(a).setTitle("Live TV Settings").setItems(new String[]{
      "Playlist slots (3 M3U8 + XMLTV)", "Refresh playlists and guide", "Favorites", "Open Live TV", "Network buffer...", "Guide channel order...", "Corner clock...", "Closed Captions...", "Hide Off-Air Channels: " + (LiveGuide.hideOffAir(a) ? "On" : "Off")
    }, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) LiveGuide.slotsDialog(a, new Runnable[1]);
      if (w == 1) {
        Toast.makeText(a, "Refreshing playlists and guide...", Toast.LENGTH_SHORT).show();
        LiveData.load(a, new LiveData.Done() { public void done() { new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
          Toast.makeText(a.getApplicationContext(), LiveData.status, Toast.LENGTH_LONG).show();
          LauncherSync.changed(a);
        }}); }});
      }
      if (w == 2) favorites(a);
      if (w == 3) launcherAction(a, "openLiveTv");
      if (w == 4) LivePlaybackSettings.show(a);
      if (w == 5) ChannelOrder.show(a, null);
      if (w == 6) LiveClock.menu(a);
      if (w == 7) SystemCaptionSettings.open(a);
      if (w == 8) { a.getSharedPreferences("k", 0).edit().putBoolean("hideOffAir", !LiveGuide.hideOffAir(a)).apply(); Toast.makeText(a, "Hide Off-Air Channels: " + (LiveGuide.hideOffAir(a) ? "On" : "Off"), Toast.LENGTH_SHORT).show(); LauncherSync.changed(a); }
    }}).setNegativeButton("Cancel", null).show();
  }

  private static void favorites(final Context a) {
    LiveData.loadCache(a);
    final List<LiveData.Channel> channels; synchronized (LiveData.channels) { channels = new ArrayList<LiveData.Channel>(LiveData.channels); }
    if (channels.isEmpty()) { Toast.makeText(a, "Refresh Live TV to load channels first", Toast.LENGTH_LONG).show(); return; }
    String[] names = new String[channels.size()]; boolean[] checked = new boolean[channels.size()];
    Set<String> favs = LiveData.favs(a);
    for (int n = 0; n < names.length; n++) { names[n] = channels.get(n).name; checked[n] = favs.contains(channels.get(n).id); }
    new OsdDialog.Builder(a).setTitle("Favorites").setMultiChoiceItems(names, checked, new DialogInterface.OnMultiChoiceClickListener() {
      public void onClick(DialogInterface d, int w, boolean on) {
        String id = channels.get(w).id;
        if (LiveData.favs(a).contains(id) != on) LiveData.toggleFav(a, id);
      }
    }).setPositiveButton("Done", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      LauncherSync.changed(a);
      new Thread(new Runnable() { public void run() {
        final long made = TvPublish.publish(a);
        
      }}).start();
    }}).show();
  }

  private static void manageWidgets(final Context a) {
    final List<Integer> ids = new ArrayList<Integer>();
    final List<String> keys = new ArrayList<String>(), labels = new ArrayList<String>();
    for (String key : new String[]{"homew", "smallw", "tab"}) {
      List<Integer> entries = new ArrayList<Integer>();
      if (key.equals("tab")) { for (String t : TabState.load(a).tabs) if (t.startsWith("w:")) try { entries.add(Integer.parseInt(t.substring(2))); } catch (NumberFormatException ignored) {} }
      else entries.addAll(intList(a, key));
      for (int id : entries) {
        AppWidgetProviderInfo info = android.appwidget.AppWidgetManager.getInstance(a).getAppWidgetInfo(id);
        ids.add(id); keys.add(key);
        labels.add((key.equals("homew") ? "Home" : key.equals("smallw") ? "Widgets" : "Tab")
          + " · " + (info != null ? info.label : "Unavailable widget") + " (" + id + ")");
      }
    }
    if (ids.isEmpty()) { Toast.makeText(a, "No widgets added yet", Toast.LENGTH_SHORT).show(); return; }
    new OsdDialog.Builder(a).setTitle("Manage widgets").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { widgetMenu(a, ids.get(w), keys.get(w)); }
    }).setNegativeButton("Cancel", null).show();
  }

  private static void about(final Context a) {
    String version = "";
    try { PackageInfo p = a.getPackageManager().getPackageInfo(a.getPackageName(), 0); version = p.versionName + " (" + p.versionCode + ")"; }
    catch (Exception ignored) {}
    String credit = "";
    try (InputStream in = a.getAssets().open("licenses/fdroid-logo.txt")) {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buf = new byte[1024]; int n;
      while ((n = in.read(buf)) != -1) bytes.write(buf, 0, n); credit = bytes.toString("UTF-8");
    } catch (IOException ignored) {}
    final String credits = credit;
    new OsdDialog.Builder(a).setTitle("KitsunebiHome " + version)
      .setMessage("Package " + a.getPackageName() + "\n\n" + credits)
      .setPositiveButton("Done", null).setNeutralButton("Logo license", new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          String text;
          try (InputStream in = a.getAssets().open("licenses/CC-BY-SA-3.0.txt")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n); text = out.toString("UTF-8");
          } catch (IOException e) { text = credits; }
          new OsdDialog.Builder(a).setTitle("CC-BY-SA 3.0").setMessage(text).setPositiveButton("Done", null).show();
        }
      }).show();
  }

  static List<Integer> intList(Context a, String key) { List<Integer> l = new ArrayList<Integer>(); for (String s : sp(a).getString(key, "").split(",")) if (s.length() > 0) try { l.add(Integer.parseInt(s)); } catch (NumberFormatException ignored) {} return l; }

  private static void searchMenu(final Context a) {
    if (!TabState.load(a).widgetsOk) return;
    new OsdDialog.Builder(a).setTitle("Search bar").setItems(new String[]{"Replace with widget", "Restore default search"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) launcherAction(a, "pickSearch");
      if (w == 1) { int o = sp(a).getInt("searchWidget", -1); if (o >= 0) new android.appwidget.AppWidgetHost(a, 1024).deleteAppWidgetId(o); sp(a).edit().remove("searchWidget").apply(); LauncherSync.changed(a); }
    }}).show();
  }

  static void widgetMenu(final Context a, final int id, final String key) {
    final boolean tab = key.equals("tab");
    String[] o = tab ? new String[]{"Remove", "Move tab left", "Move tab right", "Add widget page..."} : new String[]{"Remove", "Taller", "Shorter", "Move up", "Move down"};
    new OsdDialog.Builder(a).setTitle("Widget").setItems(o, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      android.appwidget.AppWidgetHost host = new android.appwidget.AppWidgetHost(a, 1024);
      android.content.SharedPreferences sp = sp(a);
      if (tab) {
        if (w == 3) { TabManagement.pickWidget(a, true); return; }
        TabState s = TabState.load(a);
        String tid = "w:" + id; int i = s.tabs.indexOf(tid);
        if (w == 0) { s.tabs.remove(tid); host.deleteAppWidgetId(id); }
        if (w == 1 && i > 0) Collections.swap(s.tabs, i, i - 1);
        if (w == 2 && i >= 0 && i < s.tabs.size() - 1) Collections.swap(s.tabs, i, i + 1);
        s.save(); return;
      }
      List<Integer> l = intList(a, key); int i = l.indexOf(id);
      if (w == 0) { l.remove(Integer.valueOf(id)); host.deleteAppWidgetId(id); }
      int hd = sp.getInt("wh_" + id, key.equals("homew") ? 110 : 80);
      if (w == 1) sp.edit().putInt("wh_" + id, Math.min(600, hd + 40)).apply();
      if (w == 2) sp.edit().putInt("wh_" + id, Math.max(40, hd - 40)).apply();
      if (w == 3 && i > 0) Collections.swap(l, i, i - 1);
      if (w == 4 && i >= 0 && i < l.size() - 1) Collections.swap(l, i, i + 1);
      StringBuilder sb = new StringBuilder(); for (int x : l) { if (sb.length() > 0) sb.append(','); sb.append(x); }
      sp.edit().putString(key, sb.toString()).apply(); LauncherSync.changed(a);
    }}).show();
  }

  private static void dataIpPick(final Context a) {
    if (!DataWidgetIp.offered(a)) return;
    new OsdDialog.Builder(a).setTitle("Show IP").setMessage(DataWidgetIp.NOTE).setSingleChoiceItems(DataWidgetIp.CHOICES, sp(a).getInt(DataWidgetIp.KEY, 0), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int mode) {
      sp(a).edit().putInt(DataWidgetIp.KEY, mode).apply(); d.dismiss(); LauncherSync.changed(a);
    }}).setNegativeButton("Cancel", null).show();
  }
  private static void dataPick(final Context a, final String id, int kind) {
    String title; String[] items; int cur; final String key;
    if (kind == 0) { title = "Data unit"; items = DataUnits.UNITS; cur = DataUnits.unit(sp(a), id) + 1; key = "unit"; }
    else if (kind == 1) { title = "Decimal or binary"; items = new String[]{"Decimal (KB, MB, GB = 1000)", "Binary (KiB, MiB, GiB = 1024)"}; cur = DataUnits.binary(sp(a), id) ? 1 : 0; key = "binary"; }
    else if (kind == 2) { title = "Bandwidth unit"; items = new String[]{"Bytes per second (B/s)", "Bits per second (b/s)"}; cur = DataUnits.bits(sp(a), id) ? 1 : 0; key = "bits"; }
    else { title = "Refresh rate"; items = DataUnits.REFRESH; cur = DataUnits.refreshChoice(sp(a), id); key = "refresh"; }
    final int k = kind;
    new OsdDialog.Builder(a).setTitle(title).setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (k == 0) DataUnits.put(sp(a), id, key, w - 1); else if (k == 1 || k == 2) DataUnits.put(sp(a), id, key, w == 1); else DataUnits.put(sp(a), id, key, w);
      d.dismiss(); LauncherSync.changed(a);
    }}).setNegativeButton("Cancel", null).show();
  }
  private static void dataModePick(final Context a) {
    final int n = android.os.Build.VERSION.SDK_INT >= 23 ? MainActivity.DMODES.length : 1;
    String[] o = new String[n]; for (int i = 0; i < n; i++) o[i] = MainActivity.DMODES[i];
    new OsdDialog.Builder(a).setTitle("Period").setSingleChoiceItems(o, sp(a).getInt("dataMode", 0), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      sp(a).edit().putInt("dataMode", w).apply(); d.dismiss(); LauncherSync.changed(a);
      if (w > 0 && !usageAllowed(a)) { Toast.makeText(a, "Allow usage access in Permissions", Toast.LENGTH_LONG).show(); PermissionMenu.show(a); }
    }}).show();
  }
  static boolean usageAllowed(Context a) {
    if (android.os.Build.VERSION.SDK_INT < 23) return false;
    try { android.app.AppOpsManager ao = (android.app.AppOpsManager) a.getSystemService(Context.APP_OPS_SERVICE);
      return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), a.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED; } catch (Throwable t) { return false; }
  }
  private static void cycleDayPick(final Context a) {
    final EditText e = new EditText(a); e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setText("" + sp(a).getInt("cycleDay", 1));
    new OsdDialog.Builder(a).setTitle("Billing cycle start day (1-28)").setView(e).setPositiveButton("Save", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      try { int v = Integer.parseInt(e.getText().toString().trim()); sp(a).edit().putInt("cycleDay", Math.max(1, Math.min(28, v))).putBoolean("cycleUser", true).apply(); LauncherSync.changed(a); } catch (Exception x) {} }}).setNegativeButton("Cancel", null).show();
  }
}
