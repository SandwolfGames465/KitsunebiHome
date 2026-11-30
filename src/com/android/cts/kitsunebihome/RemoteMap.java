package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.KeyEvent;
import android.view.InputDevice;
import java.io.*;
import org.json.JSONObject;

/** Remappable button settings, stored in the user copy of the remote profiles data file (files/remote_profiles.json). */
public class RemoteMap {
  static final String[] NAMES = {"home", "mouse", "settings", "guide", "inputs", "live", "menu", "channel_up", "channel_down", "power", "mic", "back", "up", "down", "left", "right", "select", "volume_up", "volume_down", "mute", "free_tv", "youtube", "netflix", "disney", "paramount", "rewind", "play_pause", "fast_forward", "prime_video", "hulu", "mouse_r3", "mouse_extra1", "mouse_extra2"};
  static final String[] LABELS = {"Home", "Profile / person", "Gear / notification", "Guide", "Input / star", "TV / Live bookmark", "Menu", "Channel +", "Channel minus", "Power", "Microphone", "Back", "D-pad up", "D-pad down", "D-pad left", "D-pad right", "D-pad center", "Volume +", "Volume minus", "Mute", "Free TV", "YouTube", "Netflix", "Disney+", "Paramount+", "Rewind", "Play / pause", "Fast forward", "Prime Video (Fire TV)", "Hulu (Fire TV)", "Right stick press (R3)", "Mouse trigger 2", "Mouse trigger 3"};
  static final String[] HELP = {"Opens Kitsunebi Home and stops video.", "Toggle touch cursor. D-pad moves; Center or A taps. Hold still to long-press, hold and move to drag. Live drag requires Android 8+; Android 7 replays on release.", "Opens the launcher controls panel.", "Opens Live TV.", "Same function on both Onn remotes. Learn its received key to map it. Off by default.", "Opens Live TV.", "Opens options for the focused item, like holding it or controller Start.", "Next channel during playback; previous page of channels in the guide.", "Previous channel during playback; next page of channels in the guide.", "System behavior unless explicitly mapped. Some remotes send this only to the TV.", "System voice behavior unless mapped and Android delivers its key.", "System Back unless explicitly mapped. Use Cancel to stop learning.", "Normal navigation unless mapped.", "Normal navigation unless mapped.", "Normal navigation unless mapped.", "Normal navigation unless mapped.", "Normal selection unless mapped.", "System volume unless mapped. IR-only presses cannot be learned.", "System volume unless mapped. IR-only presses cannot be learned.", "System mute unless mapped.", "System app shortcut unless explicitly mapped.", "System app shortcut unless explicitly mapped.", "System app shortcut unless explicitly mapped.", "System app shortcut unless explicitly mapped.", "System app shortcut unless explicitly mapped.", "Player transport unless explicitly mapped.", "Player transport unless explicitly mapped.", "Player transport unless explicitly mapped.", "System app shortcut unless explicitly mapped. Fire TV may reserve this key, even with accessibility enabled.", "System app shortcut unless explicitly mapped. Fire TV may reserve this key, even with accessibility enabled.", "Optional independent mouse toggle. Other learned toggle buttons stay enabled.", "Learn another mouse toggle without replacing the first.", "Learn another mouse toggle without replacing the others."};
  static final int[] DEF_CODE = {3, 0, 83, 172, 0, 170, 82, 166, 167, 26, 0, 4, 19, 20, 21, 22, 23, 24, 25, 164, 0, 0, 0, 0, 0, 89, 85, 90, 0, 0, 107, 0, 0};
  static final boolean[] DEF_ON = {true, false, false, false, false, true, true, true, true, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false};
  static final String[] DEF_ACTION = {"home", "mouse", "settings", "guide", "inputs", "guide", "options", "channel_up", "channel_down", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "system", "mouse", "mouse", "mouse"};
  static final String[] ACTIONS = {"options", "system", "home", "mouse", "settings", "guide", "inputs", "channel_up", "channel_down", "info", "play_pause", "rewind", "fast_forward", "choose_app"};
  static final String[] ACTION_LABELS = {"Focused item options (hold / Start)", "Leave to system / normal player behavior", "Home", "Mouse mode", "Launcher controls OSD", "Live TV", "Video Inputs panel", "Channel up (Live TV only)", "Channel down (Live TV only)", "Program info", "Play / pause", "Rewind", "Fast forward", "Open installed app..."};
  static JSONObject cache;
  /** Drops the cached copy so the next read reloads the small file. Used per key event, so writes from another process are never stale. */
  static synchronized void invalidate() { cache = null; }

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
      JSONObject e = new JSONObject(); e.put("enabled", on); e.put("code", code); e.put("action", DEF_ACTION[idx(name)]);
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
      e.put("enabled", enabled(c, name)); e.put("action", action(c, name)); e.put("code", event.getKeyCode());
      e.put("scanCode", event.getScanCode()); e.put("deviceId", event.getDeviceId());
      e.put("deviceName", deviceName(event)); e.put("deviceDescriptor", descriptor(event));
      save(c, name, e); return true;
    } catch (Exception t) { return false; }
  }
  static String action(Context c, String name) {
    JSONObject e = entry(c, name); return e == null ? DEF_ACTION[idx(name)] : e.optString("action", DEF_ACTION[idx(name)]);
  }
  static synchronized void setAction(Context c, String name, String action) {
    boolean valid = RemoteAppActions.packageName(action) != null;
    for (String a : ACTIONS) if (!"choose_app".equals(a) && a.equals(action)) valid = true;
    if (!valid) return;
    try {
      JSONObject e = entry(c, name);
      if (e == null) { e = new JSONObject(); e.put("code", code(c,name)); e.put("enabled", enabled(c,name)); }
      e.put("action", action); save(c,name,e);
    } catch (Exception t) {}
  }
  static String actionLabel(Context c, String name) {
    String a = action(c,name);
    if (RemoteAppActions.packageName(a) != null) return RemoteAppActions.label(c, a);
    for (int i=0;i<ACTIONS.length;i++) if(ACTIONS[i].equals(a)) return ACTION_LABELS[i];
    return "Leave to system";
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
    invalidate();
    for (String n : NAMES) if (enabled(c, n)) {
      if (bindingMatches(c, n, event)) { String a = action(c, n); return a.equals("system") ? null : a; }
    }
    return null;
  }
}
