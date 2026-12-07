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

/** Permission onboarding and status screen. Every permission is optional. */
public class PermActivity extends Activity {
  static final String BUTTON_SETUP_PENDING = "remoteButtonsSetupPending";

  /** Only a fresh-install permission flow hands off to button detection, once. */
  void completeSetup() {
    if (isFinishing()) return;
    android.content.SharedPreferences prefs = getSharedPreferences("onboarding", 0);
    if (first && prefs.getBoolean(BUTTON_SETUP_PENDING, false)) {
      startActivity(new Intent(this, RemoteButtonsActivity.class).putExtra("first", true));
      prefs.edit().putBoolean(BUTTON_SETUP_PENDING, false).apply();
    }
    finish();
  }

  @Override public void onBackPressed() { completeSetup(); }
  static int ORANGE = Accent.ORANGE; static final int DARK = 0xff232f3e;
  static class Item { String id, title, desc; int min, max; String adb;
    Item adb(String c) { adb = c; return this; }
    Item(String id, String title, int min, int max, String desc) { this.id = id; this.title = title; this.min = min; this.max = max; this.desc = desc; } }
  List<Item> items = new ArrayList<Item>();
  Set<String> skipped = new HashSet<String>();
  LinearLayout list; int seq = -1; boolean waiting, first;
  boolean chooseMode;
  String grantStatus;
  java.util.List<SetupPermissionInventory.Entry> grantEntries=java.util.Collections.emptyList();
  Handler h = new Handler(Looper.getMainLooper());

  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    first = getIntent().getBooleanExtra("first", false);
    items = permissionItems(this);
    list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(16), dp(20), dp(16), dp(20));
    setContentView(OsdDialog.page(this, list, 560));
    render();
  }

  static List<Item> permissionItems(Context c) {
    List<Item> items = new ArrayList<Item>();
    int api = Build.VERSION.SDK_INT;
    Item[] all = {
      new Item("storage", "Storage / all files access", 23, 99, "Used to create the /sdcard/Kitsunebi folders (Music, Audiobooks, Movies, Books) and to show the files you drop in them automatically in the Music, Audiobooks and Video tabs. Without it the folders are not created and nothing shows up automatically. You can still add files and folders yourself with the Add buttons. On Android 11 and up this opens the All files access page, where you turn KitsunebiHome on."),
      new Item("usage", "Usage access", 23, 99, "Used by the data usage widget for the period modes (last hour, 24 hours, 7 days, 30 days, billing period) and by the optional recents row. Without it the widget only shows data since boot, and recents cannot be read. It only reads data totals and the apps you opened. Nothing is sent anywhere. This opens a Settings list where you tap KitsunebiHome and switch it on."),
      new Item("phone", "Phone state", 23, 28, "Android 6 to 9 only. Needed so the data widget can read your mobile data totals for the billing period (the system wants the SIM subscriber ID for that). It never reads your calls, contacts or phone number. Without it the billing period total includes Wi-Fi only and the widget says mobile needs phone permission."),
      new Item("tv", "TV listings (recommendations)", 26, 99, "Used by the optional Recommendations tab to read Watch Next and preview rows that your TV apps publish. Without it the Recommendations tab stays empty. Many phones do not offer this permission at all, which is fine."),
      new Item("notif", "Notification access", 18, 99, "Used by the optional Recommendations tab to show legacy recommendation notifications on older Android TV. It only looks for recommendation notifications and does not store or send anything. Without it only the newer Watch Next rows can appear. This opens a Settings list where you switch KitsunebiHome on."),
      new Item("write", "Modify system settings", 23, 99, "Lets the video and Live TV players adjust screen brightness, like a brightness control while watching and an optional dynamic contrast effect that shifts brightness with the picture (off by default). Without it, brightness stays wherever your system has it."),
      new Item("homekey", "Home button (accessibility service)", 16, 99, "Optional, for Android TV and Google TV boxes where the stock launcher can't be replaced. Lets Kitsunebi Home open when you press Home and stops any video playing in its players. It only watches the Home key, reads no screen content, and every other button is passed through untouched. Opens Settings > Accessibility, where you turn on Kitsunebi Home button. Off by default. If your device never delivers the Home key to apps, nothing breaks."),
      new Item("overlay", "Display over other apps (optional)", 23, 99, "Optional. Lets the gear key open the KitsunebiHome menu on top of other apps. A connected accessibility service can also host the overlay without this grant. This opens a Settings page where you switch KitsunebiHome on. It never asks by itself."),
      new Item("wss", "Softmod Settings (ADB only)", 1, 99, "Optional. Granted over ADB from a computer, or the optional trusted loopback helper. When granted, the ★ Softmod Settings entry appears in the menu, with status bar icon and ADB toggles. Kitsunebi Home also turns its own Home button accessibility service back on after boots and updates, keeping every other accessibility service you already use. Without it nothing here changes and you enable the service by hand in Settings.").adb("adb shell pm grant " + c.getPackageName() + " android.permission.WRITE_SECURE_SETTINGS"),
      new Item("dump", "Diagnostics (ADB only)", 1, 99, "Optional, for diagnostic state output only. No feature needs it. Granted from a computer over ADB, or the optional trusted loopback helper. Without it nothing changes.").adb("adb shell pm grant " + c.getPackageName() + " android.permission.DUMP"),
      new Item("net", "Network state", 1, 99, "Used to check Wi-Fi and mobile connection state for the Live TV guide and the power control widget. Android grants this automatically when you install, so there is nothing to approve.")};
    for (Item i : all) if (api >= i.min && api <= i.max) items.add(i);
    return items;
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
        if (api >= 30) { try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)); } catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } }
        else requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE", "android.permission.READ_EXTERNAL_STORAGE"}, 1);
        return true;
      }
      if (id.equals("usage")) { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
      if (id.equals("overlay")) { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)); return true; }
      if (id.equals("phone")) { requestPermissions(new String[]{"android.permission.READ_PHONE_STATE"}, 1); return true; }
      if (id.equals("tv")) { requestPermissions(new String[]{"android.permission.READ_TV_LISTINGS"}, 1); return true; }
      if (id.equals("notif")) { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); return true; }
      if (id.equals("homekey")) { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return true; }
      if (id.equals("write")) { startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)); return true; }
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
    BackendHandoff.Snapshot setup;
    try{setup=BackendSetup.snapshot(this);}
    catch(RuntimeException unavailable){
      TextView error=new TextView(this);error.setText("Setup operation records are unavailable or damaged. Existing operations and grants have not been cleared.");
      error.setTextColor(ORANGE);error.setTextSize(15);list.addView(error);
      list.addView(btn("Close",0xffffffff,new View.OnClickListener(){public void onClick(View v){completeSetup();}}));return;
    }
    if(!setup.answered||chooseMode){renderModes(setup);return;}
    TextView mode=new TextView(this);mode.setTextColor(0xffffffff);
    mode.setText(setup.pending()?"Setup mode pending: "+modeName(setup.requested)+"\nStill active: "+modeName(setup.effective):"Setup mode: "+modeName(setup.effective));
    list.addView(mode);
    if(setup.needsReconciliation()){
      try{
        final SetupPermissionBatch.Recovery recovery=BackendSetup.permissionRecovery(this);
        String detail=recovery==SetupPermissionBatch.Recovery.READY?
          "The device rebooted after an interrupted permission operation. Its outcome is unknown. Acknowledge it below, then run setup again if needed.":
          recovery==SetupPermissionBatch.Recovery.WAITING_FOR_REBOOT?
          "A permission operation may still be running. Fully restart the device, then return here to acknowledge it. Closing the app or waiting does not clear it.":
          recovery==SetupPermissionBatch.Recovery.BOOT_UNAVAILABLE?
          "The interrupted permission operation remains reserved because this device does not expose a verifiable kernel boot identity.":
          "An existing setup or backend operation remains reserved. It has not been cleared.";
        TextView recoveryText=new TextView(this);recoveryText.setText(detail);recoveryText.setTextColor(ORANGE);
        recoveryText.setTextSize(15);list.addView(recoveryText);
        if(recovery==SetupPermissionBatch.Recovery.READY){
          final String interruptedToken=setup.operation;
          list.addView(btn("Acknowledge interrupted permission setup",ORANGE,new View.OnClickListener(){public void onClick(View v){
            boolean cleared=false;try{cleared=BackendSetup.acknowledgePermissionRecovery(PermActivity.this,interruptedToken);}
            catch(RuntimeException unavailable){}
            android.widget.Toast.makeText(PermActivity.this,cleared?
              "Interrupted setup acknowledged. No permissions were assumed or retried.":"Operation remains reserved.",android.widget.Toast.LENGTH_LONG).show();
            render();
          }}));
        }
      }catch(RuntimeException unavailable){/* Corrupt or unavailable evidence keeps existing reservation. */}
    }

    if(grantStatus!=null){
      TextView batchStatus=new TextView(this);batchStatus.setTextColor(0xffdddddd);batchStatus.setText(grantStatus);list.addView(batchStatus);
      for(SetupPermissionInventory.Entry entry:grantEntries){
        TextView row=new TextView(this);row.setTextColor(entry.state==SetupPermissionInventory.State.GRANTED?0xff7ddc7d:ORANGE);
        row.setText(entry.permission+"\n"+entry.grantability.name()+" · "+entry.state.name());list.addView(row);
      }
    }
    list.addView(btn("Change setup mode",ORANGE,new View.OnClickListener(){public void onClick(View v){chooseMode=true;render();}}));

    TextView title = new TextView(this); title.setText("Permissions"); title.setTextSize(26); title.setTextColor(0xffffffff); list.addView(title);
    TextView intro = new TextView(this); intro.setTextColor(0xffdddddd); intro.setTextSize(15); intro.setPadding(0, dp(6), 0, dp(12));
    intro.setText("KitsunebiHome only asks for what it uses, and everything here is optional. Skip anything you don't want. Nothing breaks, you just lose the feature described. You can come back here from the + menu at any time.");
    list.addView(intro);
    list.addView(btn(AdbLoopback.LABEL, ORANGE, new View.OnClickListener(){public void onClick(View v){AdbLoopback.show(PermActivity.this);}}));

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
    bar.addView(btn(first ? "Done" : "Close", 0xffffffff, new View.OnClickListener() { public void onClick(View v) { completeSetup(); }}));
    list.addView(bar);
  }

  static String modeName(BackendHandoff.Mode mode){
    switch(mode){case NORMAL:return "Normal";case ADB_HELPER:return "ADB Helper";case ROOT:return "Root";
      case LEGACY_UNSELECTED:return "Previous setup (not yet selected)";default:return "Not selected";}
  }
  void renderModes(BackendHandoff.Snapshot setup){
    TextView title=new TextView(this);title.setText("Setup mode");title.setTextSize(26);title.setTextColor(0xffffffff);list.addView(title);
    TextView info=new TextView(this);info.setTextColor(0xffdddddd);info.setPadding(0,dp(8),0,dp(12));
    info.setText(setup.pending()?"Pending: "+modeName(setup.requested)+". Still active: "+modeName(setup.effective)+". The choice applies automatically after the current operation is confirmed finished.":
      setup.effective==BackendHandoff.Mode.LEGACY_UNSELECTED?"Your previous grants and automation stay in place until you choose. Opening or closing this page does not choose a mode.":"Choose which privileged backend KitsunebiHome may use. Root requests su and applies supported permissions. ADB Helper connects to local ADB and may show its trust prompt. Normal never requests root or connects to ADB.");
    list.addView(info);
    if(!setup.pending()){
      modeButton("Normal (Shizuku only, when authorized)",BackendHandoff.Mode.NORMAL);
      modeButton("ADB Helper (local ADB only)",BackendHandoff.Mode.ADB_HELPER);
      modeButton("Root (su only)",BackendHandoff.Mode.ROOT);
    }
    list.addView(btn("Close",0xffffffff,new View.OnClickListener(){public void onClick(View v){completeSetup();}}));
  }
  void modeButton(String title,final BackendHandoff.Mode mode){
    list.addView(btn(title,ORANGE,new View.OnClickListener(){public void onClick(View v){
      try{
        BackendHandoff.Choice choice=BackendSetup.select(PermActivity.this,mode);chooseMode=false;
        if(choice==BackendHandoff.Choice.APPLIED&&mode!=BackendHandoff.Mode.NORMAL)startPermissionSetup();
        render();
      }
      catch(RuntimeException unavailable){Toast.makeText(PermActivity.this,"Setup state unavailable. Existing operation remains unchanged.",Toast.LENGTH_LONG).show();}
    }}));
  }

  void startPermissionSetup(){
    if(BackendSetup.snapshot(this).effective==BackendHandoff.Mode.ADB_HELPER&&!AdbLoopback.authorized){
      AdbLoopback.setEnabled(this,true);
      grantStatus="Connecting to local ADB. Approve its trust prompt if shown.";
      if(!AdbLoopback.request(this,this,ok->{
        if(isFinishing()||isDestroyed())return;
        if(ok)startPermissionSetup();
        else {grantStatus="Local ADB unavailable or not authorized. Existing grants kept.";render();}
      }))grantStatus="Local ADB connection unavailable. Existing grants kept.";
      return;
    }
    if(SetupPermissionRunner.start(this,(status,entries)->{
      if(isFinishing()||isDestroyed())return;
      grantStatus=status;grantEntries=entries;render();
    }))grantStatus="Applying permissions and checking actual access…";
    else grantStatus="Permission setup cannot start while another operation needs reconciliation.";
  }

  void next() {
    waiting = false;
    seq++;
    while (seq < items.size() && (items.get(seq).adb != null || granted(items.get(seq).id) || skipped.contains(items.get(seq).id))) seq++;
    if (seq >= items.size()) { seq = -1; render(); return; }
    render();
    if (request(items.get(seq).id)) waiting = true; else h.post(new Runnable() { public void run() { next(); }});
  }

  @Override public void onRequestPermissionsResult(int rq, String[] p, int[] r) {
    if (waiting) { waiting = false; h.post(new Runnable() { public void run() { next(); }}); } else render();
  }

  @Override protected void onResume() {
    super.onResume();
    SecureSettingsAccess.ensure(this);
    if (waiting) { waiting = false; next(); } else render();
  }
  @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
    LastInput.note(this, e); return super.dispatchKeyEvent(e);
  }

  @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
    LastInput.note(this, e); return super.dispatchGenericMotionEvent(e);
  }
  @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
    LastInput.note(this, e); return super.dispatchTouchEvent(e);
  }

}
