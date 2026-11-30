package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.graphics.Typeface;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import com.android.cts.kitsunebihome.PermActivity.Item;

/** Permission onboarding and status screen. Every permission is optional. */
final class PermissionMenu extends android.content.ContextWrapper {
  OsdDialog dialog;
  PermissionMenu(Context c) { super(c); }
  static void show(Context c) { new PermissionMenu(c).open(); }
  static int ORANGE = Accent.ORANGE; static final int DARK = 0xff232f3e;
  List<Item> items = new ArrayList<Item>();
  Set<String> skipped = new HashSet<String>();
  LinearLayout list; int seq = -1; boolean waiting, first;
  Handler h = new Handler(Looper.getMainLooper());

  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  void open() {
    items = PermActivity.permissionItems(this);
    list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(16), dp(20), dp(16), dp(20));
    dialog = new OsdDialog(this) {
      @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && isShowing()) h.post(new Runnable() { public void run() {
          if (dialog != null && dialog.isShowing()) { if (waiting) { waiting=false; next(); } else render(); }
        }});
      }
    };
    dialog.setContentView(OsdDialog.page(this, list, 560));
    dialog.show();
    render();
  }

  boolean granted(String id) {
    int api = Build.VERSION.SDK_INT;
    try {
      if (id.equals("storage")) return api >= 30 ? Environment.isExternalStorageManager() : checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
      if (id.equals("usage")) { android.app.AppOpsManager ao = (android.app.AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
        return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED; }
      if (id.equals("overlay")) return GlobalOsd.canDraw(this);
      if (id.equals("phone")) return checkSelfPermission("android.permission.READ_PHONE_STATE") == PackageManager.PERMISSION_GRANTED;
      if (id.equals("tv")) return checkSelfPermission("android.permission.READ_TV_LISTINGS") == PackageManager.PERMISSION_GRANTED;
      if (id.equals("notif")) return RecoListener.enabled(this);
      if (id.equals("write")) return Settings.System.canWrite(this);
      if (id.equals("homekey")) return HomeKeyService.enabled(this);
      if (id.equals("wss")) return SecureSettingsAccess.has(this, SecureSettingsAccess.WRITE_SECURE);
      if (id.equals("dump")) return SecureSettingsAccess.has(this, SecureSettingsAccess.DUMP);
    } catch (Throwable t) { return false; }
    return true;
  }

  /** Returns true if something was launched (so we should wait for the user to come back). */
  boolean request(String id) {
    int api = Build.VERSION.SDK_INT; Uri pkg = Uri.parse("package:" + getPackageName());
    for (Item a : items) if (a.id.equals(id) && a.adb != null) {
      try { ((android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("adb", a.adb));
        Toast.makeText(this, "Command copied. Run it from a computer with ADB.", Toast.LENGTH_LONG).show(); } catch (Throwable t) { }
      return false;
    }
    try {
      if (id.equals("storage")) {
        if (api >= 30) { try { launch(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)); } catch (Exception e) { launch(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } }
        else launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
        return true;
      }
      if (id.equals("usage")) { launch(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
      if (id.equals("overlay")) { launch(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)); return true; }
      if (id.equals("phone")) { launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)); return true; }
      if (id.equals("tv")) { launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)); return true; }
      if (id.equals("notif")) { launch(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); return true; }
      if (id.equals("homekey")) { launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return true; }
      if (id.equals("write")) { launch(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)); return true; }
    } catch (Throwable t) { Toast.makeText(this, "Not available on this device", Toast.LENGTH_SHORT).show(); }
    return false;
  }

  TextView btn(String label, int color, View.OnClickListener c) {
    TextView t = new TextView(this); t.setText(label); t.setTextColor(color); t.setTextSize(16); t.setPadding(dp(14), dp(10), dp(14), dp(10));
    t.setFocusable(true); t.setClickable(true); t.setOnClickListener(c);
    android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
    android.graphics.drawable.GradientDrawable f = new android.graphics.drawable.GradientDrawable(); f.setColor(Accent.fill(0x33)); f.setStroke(dp(2), ORANGE); f.setCornerRadius(dp(8));
    sl.addState(new int[]{android.R.attr.state_focused}, f); sl.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
    t.setBackground(sl); return t;
  }

  void render() {
    list.removeAllViews();
    TextView title = new TextView(this); title.setText("Permissions"); title.setTextSize(26); title.setTextColor(0xffffffff); list.addView(title);
    TextView intro = new TextView(this); intro.setTextColor(0xffdddddd); intro.setTextSize(15); intro.setPadding(0, dp(6), 0, dp(12));
    intro.setText("KitsunebiHome only asks for what it uses, and everything here is optional. Skip anything you don't want. Nothing breaks, you just lose the feature described. You can come back here from General Settings at any time. Runtime permission grants open this app's Android permissions page.");
    list.addView(intro);
    list.addView(btn(AdbLoopback.LABEL, ORANGE, new View.OnClickListener(){public void onClick(View v){dialog.childAction(new Runnable(){public void run(){AdbLoopback.show(PermissionMenu.this);}});}}));

    boolean allDone = true;
    for (final Item it : items) {
      boolean g = granted(it.id); boolean sk = skipped.contains(it.id);
      if (!g) allDone = false;
      LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(14), dp(12), dp(14), dp(12));
      android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setColor(0x33000000); bg.setCornerRadius(dp(8)); card.setBackground(bg);
      TextView hd = new TextView(this); hd.setText(it.title); hd.setTextSize(18); hd.setTextColor(0xffffffff); card.addView(hd);
      TextView st = new TextView(this); st.setTextSize(14); st.setPadding(0, dp(2), 0, dp(4));
      st.setText(g ? "Granted" : sk ? "Not granted (skipped)" : "Not granted"); st.setTextColor(g ? 0xff7ddc7d : ORANGE); card.addView(st);
      TextView ds = new TextView(this); ds.setText(it.desc); ds.setTextSize(14); ds.setTextColor(0xffdddddd); card.addView(ds);
      if (it.adb != null) {
        TextView ao = new TextView(this); ao.setText("ADB only"); ao.setTextSize(13); ao.setTextColor(ORANGE); ao.setPadding(0, dp(6), 0, 0); card.addView(ao);
        TextView cm = new TextView(this); cm.setText(it.adb); cm.setTextSize(13); cm.setTypeface(Typeface.MONOSPACE); cm.setTextColor(0xffffffff); cm.setTextIsSelectable(true); cm.setPadding(0, dp(4), 0, 0); card.addView(cm);
        if (g) { LinearLayout cr = new LinearLayout(this); cr.setPadding(0, dp(8), 0, 0);
          cr.addView(btn("Copy command", ORANGE, new View.OnClickListener() { public void onClick(View v) { request(it.id); }})); card.addView(cr); }
      }
      if (!g) {
        LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(8), 0, 0);
        row.addView(btn(it.adb != null ? "Copy command" : "Grant", ORANGE, new View.OnClickListener() { public void onClick(View v) { skipped.remove(it.id); seq = -1; waiting = false; request(it.id); }}));
        row.addView(btn(sk ? "Skipped" : "Skip", 0xffffffff, new View.OnClickListener() { public void onClick(View v) { skipped.add(it.id); render(); }}));
        card.addView(row);
      }
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(10); list.addView(card, lp);
    }
    LinearLayout bar = new LinearLayout(this); bar.setPadding(0, dp(8), 0, 0);
    if (!allDone) bar.addView(btn("Continue (ask one by one)", ORANGE, new View.OnClickListener() { public void onClick(View v) { seq = -1; next(); }}));
    bar.addView(btn(first ? "Done" : "Close", 0xffffffff, new View.OnClickListener() { public void onClick(View v) { if (first) dialog.back(); else { GlobalOsd.dismiss(); OsdDialog.dismissAll(); } }}));
    list.addView(bar);
  }

  void next() {
    waiting = false;
    seq++;
    while (seq < items.size() && (items.get(seq).adb != null || granted(items.get(seq).id) || skipped.contains(items.get(seq).id))) seq++;
    if (seq >= items.size()) { seq = -1; render(); return; }
    render();
    if (request(items.get(seq).id)) waiting = true; else h.post(new Runnable() { public void run() { next(); }});
  }


  void launch(Intent i) { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
}
