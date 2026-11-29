package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.KeyEvent;
import android.view.InputDevice;
import java.io.*;
import org.json.JSONObject;

/** Remappable button settings, stored in the user copy of the remote profiles data file (files/remote_profiles.json). */
public class RemoteMap {
  static final String[] NAMES = {"home", "mouse", "settings", "guide"};
  static final String[] LABELS = {"Home button", "Profile / person button: Mouse mode", "Settings / gear button (Notification key)", "Guide button"};
  static final String[] HELP = {
    "Opens Kitsunebi Home and stops playing video.",
    "Toggles Mouse mode: D-pad moves an on-screen cursor, Center taps. Press the button again to exit. Back works normally.",
    "Opens the Kitsunebi controls panel (System Settings is its first item).",
    "Opens the Live TV guide."};
  static final int[] DEF_CODE = {3, 0, 83, 172};
  static final boolean[] DEF_ON = {true, false, false, false};
  static JSONObject cache;

  static synchronized JSONObject root(Context c) {
    if (cache != null) return cache;
    try {
      File f = new File(c.getFilesDir(), "remote_profiles.json");
      InputStream in = f.exists() ? new FileInputStream(f) : c.getAssets().open("remote_profiles.json");
      ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int n;
      while ((n = in.read(b)) > 0) bo.write(b, 0, n); in.close();
      cache = new JSONObject(bo.toString("UTF-8"));
    } catch (Throwable t) { cache = new JSONObject(); }
    return cache;
  }
  static synchronized JSONObject entry(Context c, String name) {
    try { JSONObject km = root(c).optJSONObject("keymap"); if (km != null) return km.optJSONObject(name); } catch (Throwable t) {}
    return null;
  }
  static int idx(String name) { for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i; return 0; }
  static boolean enabled(Context c, String name) { JSONObject e = entry(c, name); return e != null ? e.optBoolean("enabled", DEF_ON[idx(name)]) : DEF_ON[idx(name)]; }
  static int code(Context c, String name) { JSONObject e = entry(c, name); return e != null ? e.optInt("code", DEF_CODE[idx(name)]) : DEF_CODE[idx(name)]; }
  private static void save(Context c, String name, JSONObject e) throws Exception {
    JSONObject r = root(c), km = r.optJSONObject("keymap");
    if (km == null) { km = new JSONObject(); r.put("keymap", km); }
    km.put(name, e);
    FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), "remote_profiles.json"));
    try { o.write(r.toString(1).getBytes("UTF-8")); } finally { o.close(); }
  }
  static synchronized void set(Context c, String name, boolean on, int code) {
    try {
      JSONObject e = new JSONObject(); e.put("enabled", on); e.put("code", code);
      save(c, name, e);
    } catch (Exception t) {}
  }
  static synchronized void setEnabled(Context c, String name, boolean on) {
    try {
      JSONObject e = entry(c, name);
      if (e == null) { e = new JSONObject(); e.put("code", code(c, name)); }
      e.put("enabled", on); save(c, name, e);
    } catch (Exception t) {}
  }
  static String deviceName(KeyEvent e) { InputDevice d = e.getDevice(); return d == null ? "" : d.getName(); }
  static String descriptor(KeyEvent e) { InputDevice d = e.getDevice(); return d == null ? "" : d.getDescriptor(); }
  static boolean matches(JSONObject mapping, KeyEvent e) {
    if (mapping == null) return false;
    int key = mapping.optInt("code", 0);
    if (key != 0) return key == e.getKeyCode();
    int scan = mapping.optInt("scanCode", 0);
    if (e.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN || scan == 0 || scan != e.getScanCode()) return false;
    String device = mapping.optString("deviceDescriptor", "");
    if (!device.isEmpty()) return device.equals(descriptor(e));
    device = mapping.optString("deviceName", "");
    if (!device.isEmpty()) return device.equals(deviceName(e));
    return mapping.has("deviceId") && mapping.optInt("deviceId") == e.getDeviceId();
  }
  static synchronized boolean learn(Context c, String name, KeyEvent event) {
    if (event.getKeyCode() == 0 && event.getScanCode() == 0) return false;
    try {
      for (String other : NAMES)
        if (!other.equals(name) && bindingMatches(c, other, event)) setEnabled(c, other, false);
      JSONObject e = new JSONObject();
      e.put("enabled", enabled(c, name)); e.put("code", event.getKeyCode());
      e.put("scanCode", event.getScanCode()); e.put("deviceId", event.getDeviceId());
      e.put("deviceName", deviceName(event)); e.put("deviceDescriptor", descriptor(event));
      save(c, name, e); return true;
    } catch (Exception t) { return false; }
  }
  static boolean configured(Context c, String name) {
    JSONObject e = entry(c, name);
    return code(c, name) != 0 || (e != null && e.optInt("scanCode", 0) != 0 && e.has("deviceId"));
  }
  static String describe(Context c, String name) {
    JSONObject e = entry(c, name); int key = code(c, name);
    if (!configured(c, name)) return "not set";
    String text = KeyEvent.keyCodeToString(key) + " (" + key + ")";
    if (e != null && e.has("scanCode")) text += ", scan " + e.optInt("scanCode") +
      ", device " + e.optInt("deviceId") + " (" + e.optString("deviceName", "") + ")";
    return text;
  }
  static boolean bindingMatches(Context c, String name, KeyEvent event) {
    JSONObject e = entry(c, name);
    return e != null ? matches(e, event) : code(c, name) != 0 && code(c, name) == event.getKeyCode();
  }
  /** UNKNOWN codes match only the learned scan code and input device. */
  static String actionFor(Context c, KeyEvent event) {
    for (String n : NAMES) if (enabled(c, n)) {
      if (bindingMatches(c, n, event)) return n;
    }
    return null;
  }
}
