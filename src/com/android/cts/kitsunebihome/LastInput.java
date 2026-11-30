package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** Last input, not connected hardware. Persists only its hint type, never key contents. */
final class LastInput {
  static final String PREF = "lastInputKind";
  static int deviceId = -1;
  static InputDevice device;
  private static long lastTime = -1;

  static boolean valid(String kind) {
    return "touch".equals(kind) || "none".equals(kind) || "generic".equals(kind)
        || ControllerHints.known(kind) || "gamepad".equals(kind) || "firetv".equals(kind)
        || "googletv".equals(kind) || "onn_old".equals(kind);
  }
  static String kind(Context c) {
    String legacy = c.getSharedPreferences("k", 0).getString(PREF, "none");
    String k = c.getSharedPreferences("last_input", 0).getString(PREF, legacy);
    return valid(k) ? k : "none";
  }
  private static boolean has(int sources, int source) { return (sources & source) == source; }
  static String classify(String remote, int sources, boolean touch, boolean virtual, boolean key) {
    if (touch) return "touch";
    if (!virtual && ControllerHints.known(remote)) return remote;
    // Real remote identity wins over misleading GAMEPAD/JOYSTICK source flags.
    if ("firetv".equals(remote) || "googletv".equals(remote) || "onn_old".equals(remote)) return remote;
    if ("generic".equals(remote)) return "generic";
    if (has(sources, InputDevice.SOURCE_GAMEPAD) || has(sources, InputDevice.SOURCE_JOYSTICK)) return "gamepad";
    if (virtual) return "none";
    return key || has(sources, InputDevice.SOURCE_DPAD) || has(sources, InputDevice.SOURCE_KEYBOARD)
        ? "generic" : "none";
  }
  /** Only navigation and gamepad buttons change the hint mode. Shortcut and system keys never do. */
  /** System, power, volume, camera and media hardware keys. They never change hint mode, but still route normally. */
  static boolean systemKey(int k) {
    switch (k) {
      case KeyEvent.KEYCODE_HOME: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_APP_SWITCH: case KeyEvent.KEYCODE_MENU:
      case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_SLEEP: case KeyEvent.KEYCODE_WAKEUP: case KeyEvent.KEYCODE_SOFT_SLEEP:
      case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE:
      case KeyEvent.KEYCODE_MUTE: case KeyEvent.KEYCODE_CAMERA: case KeyEvent.KEYCODE_FOCUS: case KeyEvent.KEYCODE_ASSIST:
      case KeyEvent.KEYCODE_VOICE_ASSIST: case KeyEvent.KEYCODE_SYSRQ: case KeyEvent.KEYCODE_BRIGHTNESS_UP:
      case KeyEvent.KEYCODE_BRIGHTNESS_DOWN: case KeyEvent.KEYCODE_ENDCALL: case KeyEvent.KEYCODE_CALL:
      case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
      case KeyEvent.KEYCODE_MEDIA_STOP: case KeyEvent.KEYCODE_MEDIA_NEXT: case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
      case KeyEvent.KEYCODE_MEDIA_REWIND: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: case KeyEvent.KEYCODE_MEDIA_RECORD:
      case KeyEvent.KEYCODE_MEDIA_CLOSE: case KeyEvent.KEYCODE_MEDIA_EJECT: case KeyEvent.KEYCODE_HEADSETHOOK:
      case KeyEvent.KEYCODE_NOTIFICATION: case KeyEvent.KEYCODE_SEARCH: case KeyEvent.KEYCODE_LANGUAGE_SWITCH:
      case KeyEvent.KEYCODE_UNKNOWN:
        return true;
      default: return false;
    }
  }
  static boolean navKey(int k) {
    if (systemKey(k)) return false;
    switch (k) {
      case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT:
      case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_CENTER:
      case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BUTTON_X:
      case KeyEvent.KEYCODE_BUTTON_Y: case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_R1:
      case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_BUTTON_R2: case KeyEvent.KEYCODE_BUTTON_THUMBL:
      case KeyEvent.KEYCODE_BUTTON_THUMBR: case KeyEvent.KEYCODE_BUTTON_START: case KeyEvent.KEYCODE_BUTTON_SELECT:
      case KeyEvent.KEYCODE_BUTTON_C: case KeyEvent.KEYCODE_BUTTON_Z: case KeyEvent.KEYCODE_BUTTON_MODE:
        return true;
      default: return false;
    }
  }
  static boolean qualifies(InputEvent e) {
    if (e instanceof KeyEvent) return navKey(((KeyEvent) e).getKeyCode());
    if (e instanceof MotionEvent) {
      int s = e.getSource(); MotionEvent m = (MotionEvent) e;
      if (has(s, InputDevice.SOURCE_TOUCHSCREEN) || has(s, InputDevice.SOURCE_STYLUS)) return true; // touch hides
      return has(s, InputDevice.SOURCE_JOYSTICK) && m.getActionMasked() == MotionEvent.ACTION_MOVE;
    }
    return false;
  }
  static void note(Context c, InputEvent e) {
    if (e == null || !qualifies(e)) return;
    if (e.getEventTime() < lastTime) return;
    lastTime = e.getEventTime();
    deviceId = e.getDeviceId(); device = e.getDevice();
    int source = e.getSource();
    boolean touch = e instanceof MotionEvent && (has(source, InputDevice.SOURCE_TOUCHSCREEN)
        || has(source, InputDevice.SOURCE_STYLUS));
    int sources = source | (device == null ? 0 : device.getSources());
    String family = ControllerHints.family(device);
    String remote = family.isEmpty() ? RemoteProfiles.matchDevice(c, device) : family;
    String next = classify(remote, sources, touch, device == null || device.isVirtual(), e instanceof KeyEvent);
    // Keep player input writes away from the launcher settings snapshot.
    SharedPreferences prefs = c.getSharedPreferences("last_input", 0);
    if (next.equals(kind(c))) return;
    // apply updates the in-process preference immediately, then writes asynchronously.
    // Do not write on every repeat, axis movement or key-up.
    prefs.edit().putString(PREF, next).apply();
    final MainActivity a = MainActivity.foreground;
    if (a != null) a.runOnUiThread(new Runnable() { public void run() {
      if (MainActivity.foreground == a && a.hint != null) a.updateHint();
    }});
  }
  static String hints(Context c) {
    String k = kind(c);
    if (ControllerHints.known(k)) return ControllerHints.hints(k);
    if ("gamepad".equals(k)) return "(A) Select   (B) Back   (X) Libraries   (Y) View Options   (Menu) Options";
    if ("generic".equals(k)) return "● Select   ↶ Back";
    if ("firetv".equals(k) || "googletv".equals(k) || "onn_old".equals(k)) {
      // Older/newer Onn artwork is a family-specific preference, not permission
      // to show Fire icons while a controller or another remote is active.
      String choice = c.getSharedPreferences("k", 0).getString("remoteProfile", "auto");
      if (("googletv".equals(k) || "onn_old".equals(k))
          && ("googletv".equals(choice) || "onn_old".equals(choice))) k = choice;
      if ("firetv".equals(k) && "firetv_apps".equals(choice)) k = choice;
      return RemoteProfiles.hints(c, k);
    }
    return "";
  }
}
