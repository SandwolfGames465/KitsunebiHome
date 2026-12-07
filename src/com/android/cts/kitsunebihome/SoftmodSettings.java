package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.*;
import java.util.*;

/**
 * Controls that need android.permission.WRITE_SECURE_SETTINGS (granted over ADB by the user). The optional loopback helper is a separate opt-in ADB client; these controls use Settings APIs.
 * Every write re-checks the grant. Revoked means no writes and a quiet dismiss. Settings that an OEM may ignore are reported by read-back only.
 */
final class SoftmodSettings {
  static final String LABEL = "\u2605 Softmod Settings";
  static final String PREFS = "softmod";
  static final String K_OWN_HIDE = "iconOwnHide", K_OWN_SHOW = "iconOwnShow";
  static final String K_ADB_KEEP = "adbKeep", K_ADB_USB = "adbUsbDesired", K_ADB_WIFI = "adbWifiDesired";
  static final String ICON_LIST = "icon_blacklist";
  static final String K_CARRIER_HIDE = "carrierHide", K_CARRIER_ADDED = "carrierAdded";
  static final String K_CARRIER_NULL = "carrierOriginallyNull", K_CARRIER_PENDING = "carrierPending";
  // Samsung's actual SlimIndicator consumers, not invented status-bar icon slots.
  static final String[] CARRIER_TOKENS = {"slimindicator_home_carrier", "slimindicator_lock_carrier", "slimindicator_panel_carrier", "carrier"};
  static boolean samsung(String manufacturer) { return "samsung".equalsIgnoreCase(manufacturer); }

  /** label, canonical token, extra known aliases (used only when actually present in the current list). */
  static final String[][] ICONS = {
    {"Alarm clock", "alarm_clock"}, {"Bluetooth", "bluetooth"}, {"Wi-Fi", "wifi"}, {"Mobile signal", "mobile", "no_sim"},
    {"Airplane mode", "airplane"}, {"Volume / Do not disturb", "volume", "zen"}, {"Rotate lock", "rotate"},
    {"Headset", "headset"}, {"NFC", "nfc"}, {"Location", "location"}, {"Hotspot", "hotspot"},
    {"Work profile", "managed_profile"}, {"Cast", "cast"}, {"VPN", "vpn"}};

  // Additional observed Samsung slots. NFC reuses its existing row; Hotspot is already covered.
  static final String[][] SAMSUNG_ICONS = {
    {"NFC", "nfc", "nfc_on"}, {"ims_volte / ims_volte2", "ims_volte", "ims_volte2"},
    {"battery_icon", "battery_icon"}, {"data_saver", "data_saver"},
    {"fuseboxon", "fuseboxon"}, {"power_saver", "power_saver"},
    {"mode", "mode"}, {"bluetooth_connected", "bluetooth_connected"}};
  static String[][] samsungRows(String manufacturer) {
    return samsung(manufacturer) ? SAMSUNG_ICONS : new String[0][];
  }
  static boolean samsungHidden(String current, int row) {
    List<String> list=tokens(current);
    for (int j=1;j<SAMSUNG_ICONS[row].length;j++) if(list.contains(SAMSUNG_ICONS[row][j])) return true;
    return false;
  }
  static String samsungList(String current,int row,boolean hide) {
    List<String> list=new ArrayList<String>(new LinkedHashSet<String>(tokens(current)));
    for(int j=1;j<SAMSUNG_ICONS[row].length;j++) {
      String token=SAMSUNG_ICONS[row][j];
      if(hide) { if(!list.contains(token)) list.add(token); }
      else while(list.remove(token)) { }
    }
    return join(list);
  }
  static boolean setSamsungIcon(Context c,Store s,boolean permitted,String manufacturer,int row,boolean hide) {
    if(!permitted || !samsung(manufacturer) || row<0 || row>=SAMSUNG_ICONS.length) return false;
    try {
      String next=samsungList(s.get("secure",ICON_LIST),row,hide);
      if(!s.put("secure",ICON_LIST,next) || !Objects.equals(next,s.get("secure",ICON_LIST))) return false;
      SharedPreferences p=prefs(c);Set<String> h=set(p,K_OWN_HIDE),sh=set(p,K_OWN_SHOW);
      String token=SAMSUNG_ICONS[row][1];
      if(hide){h.add(token);sh.remove(token);}else{sh.add(token);h.remove(token);}
      return p.edit().putString(K_OWN_HIDE,join(new ArrayList<String>(h)))
          .putString(K_OWN_SHOW,join(new ArrayList<String>(sh))).commit();
    } catch(RuntimeException e) { return false; }
  }
  static String merged(String current,Set<String> hide,Set<String> show,String manufacturer) {
    String result=merged(current,hide,show);
    if(samsung(manufacturer)) for(int i=0;i<SAMSUNG_ICONS.length;i++) {
      String token=SAMSUNG_ICONS[i][1];
      if(show.contains(token)) result=samsungList(result,i,false);
      if(hide.contains(token)) result=samsungList(result,i,true);
    }
    return result;
  }

  /** Seam over the Settings provider so failures can be tested. ns is secure, global or system. */
  interface Store {
    String get(String ns, String key) throws RuntimeException;
    boolean put(String ns, String key, String value) throws RuntimeException;
    int getInt(String ns, String key, int def) throws RuntimeException;
    boolean putInt(String ns, String key, int value) throws RuntimeException;
  }

  static Store real(final Context c) {
    return new Store() {
      public String get(String ns, String k) {
        android.content.ContentResolver r = c.getContentResolver();
        return ns.equals("secure") ? Settings.Secure.getString(r, k) : ns.equals("global") ? Settings.Global.getString(r, k) : Settings.System.getString(r, k);
      }
      public boolean put(String ns, String k, String v) {
        android.content.ContentResolver r = c.getContentResolver();
        return ns.equals("secure") ? Settings.Secure.putString(r, k, v) : ns.equals("global") ? Settings.Global.putString(r, k, v) : Settings.System.putString(r, k, v);
      }
      public int getInt(String ns, String k, int d) {
        android.content.ContentResolver r = c.getContentResolver();
        return ns.equals("secure") ? Settings.Secure.getInt(r, k, d) : ns.equals("global") ? Settings.Global.getInt(r, k, d) : Settings.System.getInt(r, k, d);
      }
      public boolean putInt(String ns, String k, int v) {
        android.content.ContentResolver r = c.getContentResolver();
        return ns.equals("secure") ? Settings.Secure.putInt(r, k, v) : ns.equals("global") ? Settings.Global.putInt(r, k, v) : Settings.System.putInt(r, k, v);
      }
    };
  }

  static boolean granted(Context c) { return SecureSettingsAccess.has(c, SecureSettingsAccess.WRITE_SECURE); }

  /** Device protected storage on API 24+ so boot reapply works before first unlock. No credential encrypted storage is touched. */
  static SharedPreferences prefs(Context c) {
    Context s = c.getApplicationContext() != null ? c.getApplicationContext() : c;
    if (Build.VERSION.SDK_INT >= 24) s = s.createDeviceProtectedStorageContext();
    return s.getSharedPreferences(PREFS, 0);
  }

  // ---------- icon blacklist ----------

  static List<String> tokens(String list) {
    List<String> out = new ArrayList<String>();
    if (list == null) return out;
    for (String t : list.split(",")) { t = t.trim(); if (!t.isEmpty()) out.add(t); }
    return out;
  }
  static String join(List<String> t) {
    StringBuilder sb = new StringBuilder();
    for (String s : t) { if (sb.length() > 0) sb.append(','); sb.append(s); }
    return sb.toString();
  }
  static String[] group(int i) { return Arrays.copyOfRange(ICONS[i], 1, ICONS[i].length); }
  static String canonical(String[] row) { return row[1]; }

  static boolean hidden(String current, int i) {
    List<String> t = tokens(current);
    for (String g : group(i)) if (t.contains(g)) return true;
    return false;
  }

  /** Hide: adds the canonical token only. Show: removes the canonical token and any alias actually present. Unknown tokens and order are kept. */
  static String withIcon(String current, int i, boolean hide) {
    List<String> t = tokens(current);
    if (hide) { if (!hidden(current, i)) t.add(ICONS[i][1]); }
    else for (String g : group(i)) while (t.remove(g)) { }
    return join(t);
  }

  /** Merge for boot: start from the current list, drop tokens the user chose to show, add tokens the user chose to hide. */
  static String merged(String current, Set<String> ownHide, Set<String> ownShow) {
    List<String> t = tokens(current);
    for (int i = 0; i < ICONS.length; i++) {
      if (ownShow.contains(ICONS[i][1])) for (String g : group(i)) while (t.remove(g)) { }
      if (ownHide.contains(ICONS[i][1]) && !hidden(join(t), i)) t.add(ICONS[i][1]);
    }
    return join(t);
  }

  static Set<String> set(SharedPreferences p, String key) {
    return new LinkedHashSet<String>(tokens(p.getString(key, "")));
  }

  /** Writes the new list, saves the owned policy only after a successful write with read-back. */
  static boolean setIcon(Context c, Store s, boolean permitted, int i, boolean hide) {
    if (!permitted) return false;
    try {
      String next = withIcon(s.get("secure", ICON_LIST), i, hide);
      if (!s.put("secure", ICON_LIST, next)) return false;
      if (hidden(s.get("secure", ICON_LIST), i) != hide) return false;
      SharedPreferences p = prefs(c); Set<String> h = set(p, K_OWN_HIDE), sh = set(p, K_OWN_SHOW);
      if (hide) { h.add(ICONS[i][1]); sh.remove(ICONS[i][1]); } else { sh.add(ICONS[i][1]); h.remove(ICONS[i][1]); }
      p.edit().putString(K_OWN_HIDE, join(new ArrayList<String>(h))).putString(K_OWN_SHOW, join(new ArrayList<String>(sh))).apply();
      return true;
    } catch (RuntimeException e) { return false; }
  }

  // ---------- Samsung carrier labels ----------

  static String carrierList(String current, boolean hide, Set<String> added) {
    List<String> t = new ArrayList<String>(new LinkedHashSet<String>(tokens(current)));
    for (String token : CARRIER_TOKENS) {
      if (hide && !t.contains(token)) t.add(token);
      if (!hide && added.contains(token)) while (t.remove(token)) { }
    }
    return join(t);
  }

  /** Runtime recovery never claims missing tokens which were already present at enable time. */
  static String carrierReapplyList(String current, Set<String> owned) {
    List<String> t = tokens(current);
    boolean changed = false;
    for (String token : CARRIER_TOKENS) if (owned.contains(token) && !t.contains(token)) {
      t.add(token); changed = true;
    }
    return changed ? join(t) : current;
  }

  /** Remove only our additions using a fresh read. Null and empty have different OS meanings. */
  static String carrierRestore(String current, Set<String> added, boolean originallyNull) {
    String next = carrierList(current, false, added);
    return originallyNull && next.isEmpty() ? null : next;
  }

  static boolean clearCarrierTransaction(SharedPreferences p) {
    String added = p.getString(K_CARRIER_ADDED, "");
    boolean absent = p.getBoolean(K_CARRIER_NULL, false), pending = p.getBoolean(K_CARRIER_PENDING, false);
    if (p.edit().remove(K_CARRIER_ADDED).remove(K_CARRIER_NULL).remove(K_CARRIER_PENDING).commit()) return true;
    // A disk failure does not imply the SharedPreferences in-memory edit was rejected.
    p.edit().putString(K_CARRIER_ADDED, added).putBoolean(K_CARRIER_NULL, absent)
        .putBoolean(K_CARRIER_PENDING, pending).commit();
    return false;
  }

  /** A failed initial enable must be reconciled before capturing any new ownership.
   * Failed/unknown rollback retains its durable journal, never silently adopts external tokens. */
  static boolean rollbackCarrier(Store s, SharedPreferences p) {
    try {
      String cur = s.get("secure", ICON_LIST);
      String next = carrierRestore(cur, set(p, K_CARRIER_ADDED), p.getBoolean(K_CARRIER_NULL, false));
      if (!Objects.equals(cur, next) && !s.put("secure", ICON_LIST, next)) return false;
      if (!Objects.equals(next, s.get("secure", ICON_LIST))) return false;
      return clearCarrierTransaction(p);
    } catch (RuntimeException e) { return false; }
  }

  /** Restore removes only tokens we added, not tokens already owned by QuickStar/other tools.
   * Device UI support is NOT established by Settings read-back. No system key is changed. */
  static boolean setCarrier(Context c, Store s, boolean permitted, String manufacturer, boolean hide) {
    return setCarrier(prefs(c), s, permitted, manufacturer, hide);
  }

  static boolean setCarrier(SharedPreferences p, Store s, boolean permitted, String manufacturer, boolean hide) {
    if (!permitted || !samsung(manufacturer)) return false;
    boolean initial = false;
    try {
      if (p.getBoolean(K_CARRIER_PENDING, false) && !rollbackCarrier(s, p)) return false;
      // Off without a transaction must not turn an absent blacklist into an empty override.
      if (!hide && !p.contains(K_CARRIER_ADDED)) return true;
      String before = s.get("secure", ICON_LIST);
      Set<String> added = set(p, K_CARRIER_ADDED);
      initial = hide && !p.contains(K_CARRIER_ADDED);
      if (initial) {
        List<String> existing = tokens(before);
        for (String token : CARRIER_TOKENS) if (!existing.contains(token)) added.add(token);
        // Journal precedes all provider writes; even an ambiguous write can be reconciled later.
        if (!p.edit().putString(K_CARRIER_ADDED, join(new ArrayList<String>(added)))
            .putBoolean(K_CARRIER_NULL, before == null).putBoolean(K_CARRIER_PENDING, true).commit()) {
          // commit(false) may update the in-memory preferences, but no provider write happened.
          clearCarrierTransaction(p);
          return false;
        }
      }
      String next = hide ? carrierList(before, true, added)
          : carrierRestore(before, added, p.getBoolean(K_CARRIER_NULL, false));
      if (!s.put("secure", ICON_LIST, next) || !Objects.equals(next, s.get("secure", ICON_LIST))) {
        if (initial) rollbackCarrier(s, p);
        return false;
      }
      boolean wasHidden = p.getBoolean(K_CARRIER_HIDE, false);
      boolean originallyNull = p.getBoolean(K_CARRIER_NULL, false);
      SharedPreferences.Editor e = p.edit().putBoolean(K_CARRIER_HIDE, hide).remove(K_CARRIER_PENDING);
      if (!hide) e.remove(K_CARRIER_ADDED).remove(K_CARRIER_NULL);
      if (e.commit()) return true;
      // Android commit(false) can still modify the in-memory map. Restore the journal
      // before attempting cleanup; established policies retain ownership for a retry.
      p.edit().putBoolean(K_CARRIER_HIDE, wasHidden)
          .putString(K_CARRIER_ADDED, join(new ArrayList<String>(added)))
          .putBoolean(K_CARRIER_NULL, originallyNull).putBoolean(K_CARRIER_PENDING, initial).commit();
      if (initial) rollbackCarrier(s, p);
    } catch (RuntimeException e) {
      if (initial) rollbackCarrier(s, p);
    }
    return false;
  }

  // ---------- clock seconds and battery percent ----------

  /** Returns 1, 0, or -1 when unreadable. */
  static int readInt(Store s, String ns, String key) {
    try { return s.getInt(ns, key, 0) != 0 ? 1 : 0; } catch (RuntimeException e) { return -1; }
  }
  /** True only when the write returned true and the read-back matches. Does not prove the OEM status bar honors it. */
  static boolean writeInt(Store s, boolean permitted, String ns, String key, boolean on) {
    if (!permitted) return false;
    try { return s.putInt(ns, key, on ? 1 : 0) && s.getInt(ns, key, on ? 0 : 1) == (on ? 1 : 0); }
    catch (RuntimeException e) { return false; }
  }

  // ---------- ADB ----------

  static final int OFF = 0, ON = 1, UNAVAILABLE = -1;
  static int usbState(Store s) { return readInt(s, "global", "adb_enabled"); }
  static int wifiState(Store s, int sdk) {
    if (sdk < 30) return UNAVAILABLE;
    return readInt(s, "global", "adb_wifi_enabled");
  }
  static boolean setUsb(Context c, Store s, boolean permitted, boolean on) {
    boolean ok = writeInt(s, permitted, "global", "adb_enabled", on);
    if (ok) prefs(c).edit().putInt(K_ADB_USB, on ? 1 : 0).apply();
    return ok;
  }
  static boolean setWifi(Context c, Store s, boolean permitted, int sdk, boolean on) {
    if (sdk < 30) return false;
    boolean ok = writeInt(s, permitted, "global", "adb_wifi_enabled", on);
    if (ok) prefs(c).edit().putInt(K_ADB_WIFI, on ? 1 : 0).apply();
    return ok;
  }
  /** Opting in captures the transports actually on right now. Opting out leaves nothing to restore. */
  static void setKeep(Context c, Store s, int sdk, boolean keep) {
    SharedPreferences.Editor e = prefs(c).edit().putBoolean(K_ADB_KEEP, keep);
    if (keep) {
      e.putInt(K_ADB_USB, usbState(s) == ON ? 1 : 0).putInt(K_ADB_WIFI, wifiState(s, sdk) == ON ? 1 : 0);
    }
    e.apply();
  }

  // ---------- boot ----------

  /** Called by the boot and update receiver. Best effort, never throws, and writes nothing without the grant. */
  static void applySaved(Context c) {
    try { applySaved(c, real(c), granted(c), Build.VERSION.SDK_INT); } catch (RuntimeException e) { }
  }

  static void applySaved(Context c, Store s, boolean permitted, int sdk) {
    applySaved(c, s, permitted, sdk, Build.MANUFACTURER);
  }
  static void applySaved(Context c, Store s, boolean permitted, int sdk, String manufacturer) {
    if (!permitted) return;
    try {
      SharedPreferences p = prefs(c);
      if (p.contains(K_OWN_HIDE) || p.contains(K_OWN_SHOW)) {
        String cur = s.get("secure", ICON_LIST);
        String next = merged(cur, set(p, K_OWN_HIDE), set(p, K_OWN_SHOW), manufacturer);
        if (!next.equals(cur == null ? "" : cur)) s.put("secure", ICON_LIST, next);
      }
      if (samsung(manufacturer) && p.getBoolean(K_CARRIER_HIDE, false)
          && p.contains(K_CARRIER_ADDED) && !p.getBoolean(K_CARRIER_PENDING, false)) {
        String cur = s.get("secure", ICON_LIST);
        String next = carrierReapplyList(cur, set(p, K_CARRIER_ADDED));
        if (!Objects.equals(next, cur)) s.put("secure", ICON_LIST, next);
      }
      if (p.getBoolean(K_ADB_KEEP, false)) {
        if (p.getInt(K_ADB_USB, 0) == 1 && usbState(s) != ON) writeInt(s, true, "global", "adb_enabled", true);
        if (sdk >= 30 && p.getInt(K_ADB_WIFI, 0) == 1 && wifiState(s, sdk) != ON) writeInt(s, true, "global", "adb_wifi_enabled", true);
      }
    } catch (RuntimeException e) { }
  }

  // ---------- accessibility auto-enable status ----------

  static boolean accessibilityOn(Context c, Store s) {
    try {
      return HomeKeyService.listed(s.get("secure", SecureSettingsAccess.LIST), new ComponentName(c, HomeKeyService.class))
        && s.getInt("secure", SecureSettingsAccess.GLOBAL, 0) == 1;
    } catch (RuntimeException e) { return false; }
  }

  // ---------- UI ----------

  static void show(final Context a) {
    if (!granted(a)) return;
    final Store s = real(a);
    final Dialog d = new OsdDialog(a); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(OsdDialog.dpx(a, 12), OsdDialog.dpx(a, 12), OsdDialog.dpx(a, 12), OsdDialog.dpx(a, 12));
    android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable();
    pg.setColor(0xe6172332); pg.setCornerRadius(OsdDialog.dpx(a, 18)); pg.setStroke(OsdDialog.dpx(a, 2), MainActivity.ORANGE); panel.setBackground(pg);
    TextView title = new TextView(a); title.setText(LABEL); title.setTextSize(22); title.setTextColor(MainActivity.ORANGE);
    title.setTypeface(android.graphics.Typeface.SANS_SERIF);
    title.setPadding(OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 12)); panel.addView(title);
    ScrollView scroll = new ScrollView(a);
    LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(body); panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    build(a, d, s, body);
    TextView close = text(a, "Back", true); panel.addView(close, new LinearLayout.LayoutParams(-1, -2));
    close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { ((OsdDialog)d).back(); }});
    d.setContentView(panel);
    d.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() { public boolean onKey(android.content.DialogInterface x, int key, android.view.KeyEvent ev) {
      LastInput.note(a, ev);
      if (key == android.view.KeyEvent.KEYCODE_BUTTON_B || key == android.view.KeyEvent.KEYCODE_ESCAPE || key == android.view.KeyEvent.KEYCODE_BACK) {
        if (ev.getAction() == android.view.KeyEvent.ACTION_UP) d.dismiss(); return true;
      }
      return false;
    }});
    d.show();
    Window w = d.getWindow(); w.setBackgroundDrawableResource(android.R.color.transparent);
    w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.5f);
    int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - OsdDialog.dpx(a, 32), OsdDialog.dpx(a, 520));
    int maxH = a.getResources().getDisplayMetrics().heightPixels - OsdDialog.dpx(a, 48);
    w.setLayout(width, maxH); w.setGravity(Gravity.CENTER);
  }

  private static TextView text(Context a, String label, boolean focusable) {
    TextView t = new TextView(a); t.setText(label); t.setTextColor(0xffffffff); t.setTextSize(16);
    t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 10), OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 10)); t.setMinHeight(OsdDialog.dpx(a, 48));
    if (focusable) { t.setFocusable(true); t.setClickable(true); t.setBackground(OsdDialog.focusBg(a)); }
    return t;
  }
  private static TextView heading(Context a, LinearLayout b, String label) {
    TextView t = text(a, label, false); t.setTextColor(MainActivity.ORANGE); t.setTextSize(14); b.addView(t, new LinearLayout.LayoutParams(-1, -2)); return t;
  }
  private static TextView note(Context a, LinearLayout b, String label) {
    TextView t = text(a, label, false); t.setTextSize(13); t.setTextColor(0xffc8d0d8); t.setMinHeight(0); b.addView(t, new LinearLayout.LayoutParams(-1, -2)); return t;
  }
  private static Switch check(Context a, LinearLayout b, String label, boolean on) {
    Switch sw = new Switch(a); sw.setText(label); sw.setTextSize(16); sw.setTextColor(0xffffffff); sw.setMinHeight(OsdDialog.dpx(a, 52));
    sw.setPadding(OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 8), OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 8)); sw.setFocusable(true); sw.setBackground(OsdDialog.focusBg(a)); sw.setChecked(on);
    b.addView(sw, new LinearLayout.LayoutParams(-1, -2)); return sw;
  }

  /** True when still permitted. When revoked it dismisses quietly with one toast and nothing is written. */
  private static boolean ok(Context a, Dialog d) {
    if (granted(a)) return true;
    d.dismiss(); Toast.makeText(a, "Permission no longer granted", Toast.LENGTH_SHORT).show(); return false;
  }

  private static String stateText(int st) { return st == ON ? "On" : st == OFF ? "Off" : "Unavailable"; }

  private static void build(final Context a, final Dialog d, final Store s, final LinearLayout b) {
    final int sdk = Build.VERSION.SDK_INT;
    heading(a, b, "STATUS BAR ICONS (checked = hidden)");
    String cur = ""; try { cur = s.get("secure", ICON_LIST); } catch (RuntimeException e) { }
    for (int i = 0; i < ICONS.length; i++) {
      final int idx = i; final Switch sw = check(a, b, ICONS[i][0],
          samsung(Build.MANUFACTURER) && "nfc".equals(ICONS[i][1]) ? samsungHidden(cur,0) : hidden(cur,i));
      sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton v, boolean on) {
        if (!ok(a, d)) return;
        if (!(samsung(Build.MANUFACTURER) && "nfc".equals(ICONS[idx][1])
            ? setSamsungIcon(a,s,true,Build.MANUFACTURER,0,on) : setIcon(a, s, true, idx, on))) {
          v.setOnCheckedChangeListener(null); v.setChecked(!on); v.setOnCheckedChangeListener(this);
          Toast.makeText(a, "Not applied", Toast.LENGTH_SHORT).show();
        }
      }});
    }
    note(a, b, "Your choices are saved and reapplied after boot in case the system resets the list. Other entries in the list are left alone.");

    if (samsung(Build.MANUFACTURER)) {
      heading(a,b,"SAMSUNG STATUS BAR ICONS (checked = hidden)");
      for(int i=1;i<SAMSUNG_ICONS.length;i++) {
        final int row=i;final Switch sw=check(a,b,SAMSUNG_ICONS[i][0],samsungHidden(cur,i));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
          public void onCheckedChanged(CompoundButton v,boolean on) {
            if(!ok(a,d)) return;
            if(!setSamsungIcon(a,s,true,Build.MANUFACTURER,row,on)) {
              v.setOnCheckedChangeListener(null);v.setChecked(!on);v.setOnCheckedChangeListener(this);
              Toast.makeText(a,"Not applied",Toast.LENGTH_SHORT).show();
            }
          }
        });
      }
      heading(a, b, "SAMSUNG CARRIER LABELS");
      final Switch carrier = check(a, b, "Hide carrier label", prefs(a).getBoolean(K_CARRIER_HIDE, false));
      carrier.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton v, boolean on) {
        if (!ok(a, d)) return;
        if (!setCarrier(a, s, true, Build.MANUFACTURER, on)) {
          v.setOnCheckedChangeListener(null); v.setChecked(!on); v.setOnCheckedChangeListener(this);
          Toast.makeText(a, "Not applied", Toast.LENGTH_SHORT).show();
        }
      }});
      note(a, b, "Home, lock screen and panel on supported Samsung One UI. Works without QuickStar on tested firmware. Reapplied after boot and observed resets while KitsunebiHome is running. Saved settings do not prove the labels are hidden. Turning off restores only our added entries.");
    }

    heading(a, b, "STATUS BAR EXTRAS");
    addInt(a, d, s, b, "Show seconds on clock", "secure", "clock_seconds");
    addInt(a, d, s, b, "Show battery percent", "system", "status_bar_show_battery_percent");
    note(a, b, "Some makers ignore these settings. Read-back success does not prove your status bar shows them. The battery option can also need Modify system settings access.");

    heading(a, b, "ADB DEBUGGING");
    TextView loopback = text(a, AdbLoopback.LABEL, true); b.addView(loopback);
    loopback.setOnClickListener(new View.OnClickListener(){public void onClick(View v){((OsdDialog)d).childAction(new Runnable(){public void run(){AdbLoopback.show(a);}});}});

    final TextView usbState = note(a, b, ""), wifiNote = note(a, b, "");
    final Switch usb = check(a, b, "USB debugging", usbState(s) == ON);
    final Switch wifi = check(a, b, "Wireless debugging", wifiState(s, sdk) == ON);
    refreshAdb(s, sdk, usbState, wifiNote, wifi);
    usb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton v, boolean on) {
      if (!ok(a, d)) return;
      if (!setUsb(a, s, true, on)) { v.setOnCheckedChangeListener(null); v.setChecked(!on); v.setOnCheckedChangeListener(this); Toast.makeText(a, "Not applied", Toast.LENGTH_SHORT).show(); }
      refreshAdb(s, sdk, usbState, wifiNote, wifi);
    }});
    wifi.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton v, boolean on) {
      if (!ok(a, d)) return;
      if (!setWifi(a, s, true, sdk, on)) { v.setOnCheckedChangeListener(null); v.setChecked(!on); v.setOnCheckedChangeListener(this); Toast.makeText(a, "Not applied", Toast.LENGTH_SHORT).show(); }
      refreshAdb(s, sdk, usbState, wifiNote, wifi);
    }});
    TextView dev = text(a, "Open Developer options (pairing and port)", true); b.addView(dev, new LinearLayout.LayoutParams(-1, -2));
    dev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { NativeSettings.launch(a, new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }});
    final Switch keep = check(a, b, "Keep ADB on at boot", prefs(a).getBoolean(K_ADB_KEEP, false));
    keep.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton v, boolean on) {
      if (!ok(a, d)) return; setKeep(a, s, sdk, on);
    }});
    note(a, b, "Off by default. Turning it on remembers whichever of USB or wireless is on right now. Turning one off here stops boot from bringing it back. Boot never turns anything off.");
    note(a, b, "Wireless debugging on Android 11 and newer uses a changing port and needs pairing, which Android handles. This only flips the setting. It is not proof that a port is reachable.");

    RebootSettings.offer(a,(OsdDialog)d,b);

    heading(a, b, "ACCESSIBILITY AUTO-ENABLE");
    final TextView acc = note(a, b, "");
    acc.setText("Home key service: " + (accessibilityOn(a, s) ? "On" : "Off"));
    TextView enable = text(a, "Enable now / recheck", true); b.addView(enable, new LinearLayout.LayoutParams(-1, -2));
    enable.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      if (!ok(a, d)) return;
      boolean r = SecureSettingsAccess.ensure(a);
      acc.setText("Home key service: " + (accessibilityOn(a, s) ? "On" : "Off") + (r ? "" : " (not applied)"));
    }});
    note(a, b, "With the grant, the Home key service is also turned on again automatically after boot and app updates. There is no switch for that here.");
  }

  private static void addInt(final Context a, final Dialog d, final Store s, LinearLayout b, String label, final String ns, final String key) {
    int cur = readInt(s, ns, key);
    final Switch sw = check(a, b, label + (cur < 0 ? " (unsupported)" : ""), cur == 1); sw.setEnabled(cur >= 0);
    sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton v, boolean on) {
      if (!ok(a, d)) return;
      if (!writeInt(s, true, ns, key, on)) {
        v.setOnCheckedChangeListener(null); v.setChecked(!on); v.setOnCheckedChangeListener(this);
        Toast.makeText(a, "Not applied or unsupported here", Toast.LENGTH_SHORT).show();
      }
    }});
  }

  private static void refreshAdb(Store s, int sdk, TextView usb, TextView wifi, Switch wifiSwitch) {
    usb.setText("USB debugging setting: " + stateText(usbState(s)));
    int w = wifiState(s, sdk);
    wifi.setText("Wireless debugging setting: " + stateText(w) + (w == ON ? " (setting only, Android handles pairing and the port)" : ""));
    wifiSwitch.setEnabled(w != UNAVAILABLE);
  }
}
