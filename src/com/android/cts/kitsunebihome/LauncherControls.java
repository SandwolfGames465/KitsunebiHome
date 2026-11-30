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
    ImageView b = button(a, "Launcher menu");
    b.setImageDrawable(new Drawable() {
      final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
      public void draw(Canvas c) {
        Rect r = getBounds(); paint.setColor(0xffffffff); paint.setStrokeWidth(a.dp(2));
        for (int i = 1; i <= 3; i++) {
          float y = r.top + r.height() * i / 4f;
          c.drawLine(r.left, y, r.right, y, paint);
        }
      }
      public void setAlpha(int v) { paint.setAlpha(v); }
      public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
      public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    });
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

  /** One row of the top-level menu. section is a GlobalOsd section id ("system" has none and opens Android settings). */
  static final class MenuEntry {
    final String label, section;
    MenuEntry(String label, String section) { this.label = label; this.section = section; }
  }

  /** The single source for the top-level OSD rows. Both the launcher menu and the global overlay read this. Conditions are checked on every call. */
  static java.util.List<MenuEntry> topLevelModel(android.content.Context c) {
    java.util.List<MenuEntry> m = new java.util.ArrayList<MenuEntry>();
    m.add(new MenuEntry("System Settings", "system"));
    m.add(new MenuEntry("General Settings", "general"));
    if (!HostInputs.detected(c).isEmpty()) m.add(new MenuEntry("Video Inputs", "inputs"));
    if (NativeSettings.amlogic(c) != null) m.add(new MenuEntry("AmLogic Settings", "amlogic"));
    m.add(new MenuEntry("Closed Captions", "captions"));
    m.add(new MenuEntry("Tab Management", "tabs"));
    m.add(new MenuEntry("Live TV Settings", "live"));
    m.add(new MenuEntry("Libraries & Paths", "libraries"));
    if (SoftmodSettings.granted(c)) m.add(new MenuEntry(SoftmodSettings.LABEL, "softmod"));
    return m;
  }

  /** Opens a section by id. Unknown ids do nothing. Softmod is re-checked at selection time. */
  static void open(final MainActivity a, View anchor, String section) {
    if ("system".equals(section)) NativeSettings.launch(a, new Intent(android.provider.Settings.ACTION_SETTINGS));
    else if ("general".equals(section)) drawer(a, anchor, true);
    else if ("inputs".equals(section)) { if (!HostInputs.detected(a).isEmpty()) HostInputs.show(a); }
    else if ("amlogic".equals(section)) { Intent aml = NativeSettings.amlogic(a); if (aml != null) NativeSettings.launch(a, aml); }
    else if ("captions".equals(section)) CaptionSettings.show(a);
    else if ("tabs".equals(section)) TabManagement.show(a);
    else if ("live".equals(section)) liveSettings(a);
    else if ("libraries".equals(section)) LibrarySettings.show(a);
    else if ("softmod".equals(section)) { if (SoftmodSettings.granted(a)) SoftmodSettings.show(a); }
  }

  static void show(final MainActivity a, final View anchor) { drawer(a, anchor, false); }
  static void showOsd(final MainActivity a) { drawer(a, a.shopButton != null ? a.shopButton : a.root, false); }

  private static void drawer(final MainActivity a, final View anchor, final boolean launcherMode) {
    final Dialog d = new Dialog(a); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); { android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable(); pg.setColor(0xe6172332); pg.setCornerRadius(a.dp(18)); pg.setStroke(a.dp(2), MainActivity.ORANGE); panel.setBackground(pg); }
    TextView title = new TextView(a); title.setText(launcherMode ? "General Settings" : "KitsunebiHome"); title.setTextSize(22); title.setTextColor(MainActivity.ORANGE);
    title.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(20)); panel.addView(title);
    ScrollView scroll = new ScrollView(a); scroll.setFillViewport(false);
    LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(body); panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    if (!launcherMode) {
      for (final MenuEntry e : topLevelModel(a)) {
        action(a, body, d, e.label, new Runnable() { public void run() { open(a, anchor, e.section); }});
      }
    } else {
    action(a, body, d, "Permissions", new Runnable() { public void run() { a.startActivity(new Intent(a, PermActivity.class)); }});
    action(a, body, d, "Remote buttons", new Runnable() { public void run() { a.startActivity(new Intent(a, RemoteButtonsActivity.class)); }});
    toggle(a, body, "Debug overlay", "debugOverlay", new Runnable() { public void run() {
      PlayerActivity player = RemoteActions.player();
      if (player != null) player.updateBanner();
    }});
    toggle(a, body, "Volume normalization", AudioNormalization.KEY, new Runnable() { public void run() {
      Toast.makeText(a, "Applies the next time playback opens", Toast.LENGTH_SHORT).show();
    }});
    if (StatusIp.offered(a)) toggle(a, body, "Show IP on Status Bar", StatusIp.KEY, new Runnable() { public void run() {
      if (a.statusIp != null) a.statusIp.refresh();
    }});
    action(a, body, d, "Launcher wallpaper", new Runnable() { public void run() { a.wallpaper.menu(); }});
    toggle(a, body, "Force app wallpaper", "wallForce", new Runnable() { public void run() { a.wallpaper.refresh(false); }});
    toggle(a, body, "Hide Games from Apps", "hideGamesFromApps", new Runnable() { public void run() { a.select(a.cur); }});
    if (a.widgetsOk) {
      for (java.util.Map.Entry<String, String> location : WidgetButtons.locations(a.tabs).entrySet()) {
        toggle(a, body, "Hide + Add widget on " + location.getValue(), WidgetButtons.key(location.getKey()),
          new Runnable() { public void run() { a.select(a.cur); }});
      }
    }
    if (a.widgetsOk || !HostInputs.detected(a).isEmpty()) action(a, body, d, "Widgets", new Runnable() { public void run() { widgets(a); }});
    action(a, body, d, "Data usage widget", new Runnable() { public void run() { data(a); }});
    action(a, body, d, "About / version", new Runnable() { public void run() { about(a); }});
    }
    TextView close = row(a, panel, launcherMode ? "Back" : "Close menu");
    close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); if (launcherMode) show(a, anchor); }});
    d.setContentView(panel);
    d.setOnKeyListener(new DialogInterface.OnKeyListener() { public boolean onKey(DialogInterface dialog, int key, KeyEvent event) {
      LastInput.note(a, event);
      if (key == KeyEvent.KEYCODE_BUTTON_B || key == KeyEvent.KEYCODE_ESCAPE || (launcherMode && key == KeyEvent.KEYCODE_BACK)) {
        if (event.getAction() == KeyEvent.ACTION_UP) { d.dismiss(); if (launcherMode) show(a, anchor); } return true;
      }
      return false;
    }});
    d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface dialog) { anchor.requestFocus(); }});
    d.show();
    Window w = d.getWindow(); w.setBackgroundDrawableResource(android.R.color.transparent);
    w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.5f);
    w.setGravity(Gravity.CENTER);
    android.util.DisplayMetrics dmo = a.getResources().getDisplayMetrics();
    w.setLayout(Math.min(a.dp(440), (int)(dmo.widthPixels * 0.92f)), Math.min(a.dp(560), (int)(dmo.heightPixels * 0.85f)));
    body.getChildAt(0).requestFocus();
  }

  private static void data(final MainActivity a) {
    final boolean hidden = a.sp.getBoolean("dataHidden", false);
    new OsdDialog.Builder(a).setTitle("Data usage widget").setItems(DataWidgetIp.offered(a) ? new String[]{
      hidden ? "Restore data widget" : "Hide data widget", "Period", "Billing cycle day", "Show IP"
    } : new String[]{hidden ? "Restore data widget" : "Hide data widget", "Period", "Billing cycle day"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { a.sp.edit().putBoolean("dataHidden", !hidden).apply(); a.select(a.cur); }
      if (w == 1) a.dataModePick(); if (w == 2) a.cycleDayPick(); if(w==3)a.dataIpPick();
    }}).setNegativeButton("Cancel", null).show();
  }

  private static void widgets(final MainActivity a) {
    final List<String> choices = new ArrayList<String>();
    if (a.widgetsOk) {
      choices.add("Add widget to Home"); choices.add("Add widget to Widgets tab"); choices.add("Add fullscreen widget tab");
      choices.add("Search bar widget"); choices.add("Remove, resize or reorder widgets");
    }
    if (!HostInputs.detected(a).isEmpty()) choices.add(a.sp.getBoolean("inputsWidget", false) ? "Remove Inputs widget" : "Add Inputs widget");
    new OsdDialog.Builder(a).setTitle("Widgets").setItems(choices.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String choice = choices.get(w);
        if (choice.equals("Add widget to Home")) { a.select("home"); a.pickWidget(false); }
        if (choice.equals("Add widget to Widgets tab")) {
          if (!a.tabs.contains("widgets")) { a.tabs.add("widgets"); a.saveTabs(); }
          a.select("widgets"); a.pickWidget(false);
        }
        if (choice.equals("Add fullscreen widget tab")) a.pickWidget(true);
        if (choice.equals("Search bar widget")) a.searchMenu();
        if (choice.equals("Remove, resize or reorder widgets")) manageWidgets(a);
        if (choice.endsWith("Inputs widget")) {
          a.sp.edit().putBoolean("inputsWidget", choice.startsWith("Add")).putString("inputsPlace", "home").apply(); a.select(a.cur);
        }
      }
    }).setNegativeButton("Cancel", null).show();
  }

  private static void liveSettings(final MainActivity a) {
    new OsdDialog.Builder(a).setTitle("Live TV Settings").setItems(new String[]{
      "Playlist slots (3 M3U8 + XMLTV)", "Refresh playlists and guide", "Favorites", "Open Live TV", "Network buffer...", "Guide channel order...", "Corner clock...", "Closed Captions..."
    }, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) LiveGuide.slotsDialog(a, new Runnable[1]);
      if (w == 1) {
        Toast.makeText(a, "Refreshing playlists and guide...", Toast.LENGTH_SHORT).show();
        LiveData.load(a, new LiveData.Done() { public void done() { a.runOnUiThread(new Runnable() { public void run() {
          if (a.isFinishing() || a.isDestroyed()) return;
          Toast.makeText(a, LiveData.status, Toast.LENGTH_LONG).show();
          if (a.cur.equals("livetv")) a.select(a.cur);
        }}); }});
        if (a.cur.equals("livetv")) a.select("livetv");
      }
      if (w == 2) favorites(a);
      if (w == 3) a.select("livetv");
      if (w == 4) LivePlaybackSettings.show(a);
      if (w == 5) ChannelOrder.show(a, null);
      if (w == 6) LiveClock.menu(a);
      if (w == 7) CaptionSettings.show(a);
    }}).setNegativeButton("Cancel", null).show();
  }

  private static void favorites(final MainActivity a) {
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
      if (a.cur.equals("livetv")) a.select(a.cur);
      new Thread(new Runnable() { public void run() {
        final long made = TvPublish.publish(a);
        if (made >= 0) a.runOnUiThread(new Runnable() { public void run() { if (!a.isFinishing() && !a.isDestroyed()) TvPublish.requestBrowsable(a, made); }});
      }}).start();
    }}).show();
  }

  private static void manageWidgets(final MainActivity a) {
    final List<Integer> ids = new ArrayList<Integer>();
    final List<String> keys = new ArrayList<String>(), labels = new ArrayList<String>();
    for (String key : new String[]{"homew", "smallw", "tab"}) {
      List<Integer> entries = new ArrayList<Integer>();
      if (key.equals("tab")) { for (String t : a.tabs) if (t.startsWith("w:")) try { entries.add(Integer.parseInt(t.substring(2))); } catch (NumberFormatException ignored) {} }
      else entries.addAll(a.intList(key));
      for (int id : entries) {
        AppWidgetProviderInfo info = a.awm.getAppWidgetInfo(id);
        ids.add(id); keys.add(key);
        labels.add((key.equals("homew") ? "Home" : key.equals("smallw") ? "Widgets" : "Tab")
          + " · " + (info != null ? info.label : "Unavailable widget") + " (" + id + ")");
      }
    }
    if (ids.isEmpty()) { Toast.makeText(a, "No widgets added yet", Toast.LENGTH_SHORT).show(); return; }
    new OsdDialog.Builder(a).setTitle("Manage widgets").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { a.widgetMenu(ids.get(w), keys.get(w)); }
    }).setNegativeButton("Cancel", null).show();
  }

  private static void about(final MainActivity a) {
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
}
