package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

/** Local flip ribbon bindings, independent of global remote actions and ribbon targets. */
final class CompactKeyMap {
  private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("flip_softkeys", 0); }
  static boolean usable(KeyEvent e) { return e.getKeyCode() != 0 || e.getScanCode() != 0; }
  static boolean equal(KeyEvent a, KeyEvent b) {
    return a.getKeyCode() == b.getKeyCode() && a.getScanCode() == b.getScanCode();
  }
  static boolean save(Context c, KeyEvent left, KeyEvent right) {
    if (!usable(left) || !usable(right) || equal(left, right)) return false;
    prefs(c).edit().putInt("left.key", left.getKeyCode()).putInt("left.scan", left.getScanCode())
      .putInt("right.key", right.getKeyCode()).putInt("right.scan", right.getScanCode()).apply();
    return true;
  }
  static int index(Context c, KeyEvent e) {
    SharedPreferences p = prefs(c);
    for (int i = 0; i < 2; i++) {
      String side = i == 0 ? "left" : "right";
      if (p.contains(side + ".key")) {
        if (p.getInt(side + ".key", -1) == e.getKeyCode() && p.getInt(side + ".scan", -1) == e.getScanCode()) return i;
      } else if (e.getKeyCode() == (i == 0 ? KeyEvent.KEYCODE_SOFT_LEFT : KeyEvent.KEYCODE_SOFT_RIGHT)) return i;
    }
    return -1;
  }
}
