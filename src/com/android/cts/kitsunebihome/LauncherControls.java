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
    sw.setFocusable(true); sw.setBackground(a.focusBg(0)); sw.setChecked(a.sp.getBoolean(key, false));
    body.addView(sw, new LinearLayout.LayoutParams(-1, -2));
    sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
      public void onCheckedChanged(CompoundButton b, boolean value) {
        a.sp.edit().putBoolean(pref, value).apply(); changed.run();
      }
    });
  }

  static void show(final MainActivity a, final View anchor) {
    final Dialog d = new Dialog(a); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); panel.setBackgroundColor(0xff172332);
    TextView title = new TextView(a); title.setText("KitsunebiHome"); title.setTextSize(22); title.setTextColor(MainActivity.ORANGE);
    title.setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(20)); panel.addView(title);
    ScrollView scroll = new ScrollView(a); scroll.setFillViewport(false);
    LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(body); panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    action(a, body, d, "Permissions", new Runnable() { public void run() { a.startActivity(new Intent(a, PermActivity.class)); }});
    action(a, body, d, "Remote buttons", new Runnable() { public void run() { a.startActivity(new Intent(a, RemoteButtonsActivity.class)); }});
    action(a, body, d, "Launcher wallpaper", new Runnable() { public void run() { a.wallpaper.menu(); }});
    toggle(a, body, "Force app wallpaper", "wallForce", new Runnable() { public void run() { a.wallpaper.refresh(false); }});
    toggle(a, body, "Recents row on Home", "showRecents", new Runnable() { public void run() { a.select(a.cur); }});
    action(a, body, d, "Add tab", new Runnable() { public void run() { a.addTab(); }});
    action(a, body, d, "Remove or reorder tabs", new Runnable() { public void run() { manageTabs(a); }});
    if (a.widgetsOk) action(a, body, d, "Widgets", new Runnable() { public void run() { widgets(a); }});
    action(a, body, d, "Data usage widget", new Runnable() { public void run() { data(a); }});
    action(a, body, d, "Live TV playlist slots", new Runnable() { public void run() { LiveGuide.slotsDialog(a, new Runnable[1]); }});
    action(a, body, d, "About / version", new Runnable() { public void run() { about(a); }});
    TextView close = row(a, panel, "Close menu");
    close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); }});
    d.setContentView(panel);
    d.setOnKeyListener(new DialogInterface.OnKeyListener() { public boolean onKey(DialogInterface dialog, int key, KeyEvent event) {
      if (key == KeyEvent.KEYCODE_BUTTON_B || key == KeyEvent.KEYCODE_ESCAPE) {
        if (event.getAction() == KeyEvent.ACTION_UP) d.dismiss(); return true;
      }
      return false;
    }});
    d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface dialog) { anchor.requestFocus(); }});
    d.show();
    Window w = d.getWindow(); w.setBackgroundDrawableResource(android.R.color.transparent);
    w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.5f);
    w.setGravity(Gravity.RIGHT | Gravity.TOP);
    w.setLayout(Math.min(a.dp(360), a.getResources().getDisplayMetrics().widthPixels), -1);
    body.getChildAt(0).requestFocus();
  }

  private static void manageTabs(final MainActivity a) {
    final List<String> ids = new ArrayList<String>(a.tabs);
    String[] names = new String[ids.size()]; for (int i = 0; i < names.length; i++) names[i] = a.tabName(ids.get(i));
    new AlertDialog.Builder(a).setTitle("Remove or reorder tabs").setItems(names, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { a.tabMenu(ids.get(w)); }
    }).setNegativeButton("Done", null).show();
  }

  private static void data(final MainActivity a) {
    final boolean hidden = a.sp.getBoolean("dataHidden", false);
    new AlertDialog.Builder(a).setTitle("Data usage widget").setItems(new String[]{
      hidden ? "Restore data widget" : "Hide data widget", "Period", "Billing cycle day"
    }, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { a.sp.edit().putBoolean("dataHidden", !hidden).apply(); a.select(a.cur); }
      if (w == 1) a.dataModePick(); if (w == 2) a.cycleDayPick();
    }}).setNegativeButton("Cancel", null).show();
  }

  private static void widgets(final MainActivity a) {
    new AlertDialog.Builder(a).setTitle("Widgets").setItems(new String[]{
      "Add widget to Home", "Add widget to Widgets tab", "Add fullscreen widget tab",
      "Search bar widget", "Remove, resize or reorder widgets"
    }, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { a.select("home"); a.pickWidget(false); }
      if (w == 1) {
        if (!a.tabs.contains("widgets")) { a.tabs.add("widgets"); a.saveTabs(); }
        a.select("widgets"); a.pickWidget(false);
      }
      if (w == 2) a.pickWidget(true);
      if (w == 3) a.searchMenu();
      if (w == 4) manageWidgets(a);
    }}).setNegativeButton("Cancel", null).show();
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
    new AlertDialog.Builder(a).setTitle("Manage widgets").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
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
    new AlertDialog.Builder(a).setTitle("KitsunebiHome " + version)
      .setMessage("Package " + a.getPackageName() + "\n\n" + credits)
      .setPositiveButton("Done", null).setNeutralButton("Logo license", new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) {
          String text;
          try (InputStream in = a.getAssets().open("licenses/CC-BY-SA-3.0.txt")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n); text = out.toString("UTF-8");
          } catch (IOException e) { text = credits; }
          new AlertDialog.Builder(a).setTitle("CC-BY-SA 3.0").setMessage(text).setPositiveButton("Done", null).show();
        }
      }).show();
  }
}
