package com.android.cts.kitsunebihome;

import android.content.Context;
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
  static volatile boolean learning = false;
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
  static synchronized void set(Context c, String name, boolean on, int code) {
    try {
      JSONObject r = root(c); JSONObject km = r.optJSONObject("keymap"); if (km == null) { km = new JSONObject(); r.put("keymap", km); }
      JSONObject e = new JSONObject(); e.put("enabled", on); e.put("code", code); km.put(name, e);
      FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), "remote_profiles.json")); o.write(r.toString(1).getBytes("UTF-8")); o.close();
    } catch (Throwable t) {}
  }
  /** Which enabled action owns this keycode, or null. */
  static String actionFor(Context c, int keyCode) {
    for (String n : NAMES) if (enabled(c, n) && code(c, n) == keyCode && keyCode != 0) return n;
    return null;
  }
}
