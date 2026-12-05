package com.android.cts.kitsunebihome;

import android.view.KeyEvent;

/** Pairs physical softkey events without stealing the D-pad center's normal click. */
final class CompactSoftkeys {
  private final KeyEvent[] downs = new KeyEvent[2];
  private final KeyEvent[] completed = new KeyEvent[2];
  private static boolean same(KeyEvent a, KeyEvent b) {
    return a != null && a.getDownTime() == b.getDownTime()
        && a.getDeviceId() == b.getDeviceId() && a.getScanCode() == b.getScanCode();
  }

  boolean dispatch(KeyEvent event, boolean enabled, Runnable left, Runnable right) {
    int code = event.getKeyCode();
    return dispatch(event, enabled, code == KeyEvent.KEYCODE_SOFT_LEFT ? 0 : code == KeyEvent.KEYCODE_SOFT_RIGHT ? 1 : -1, left, right);
  }

  boolean dispatch(KeyEvent event, boolean enabled, int index, Runnable left, Runnable right) {
    if (index < 0) return false;
    KeyEvent down = downs[index];
    boolean matched = same(down,event);
    if (event.getAction() == KeyEvent.ACTION_DOWN) {
      if (!enabled) return matched;
      if (event.getRepeatCount() == 0 && !matched && !same(completed[index],event)) downs[index] = new KeyEvent(event);
      return true;
    }
    if (event.getAction() == KeyEvent.ACTION_UP && matched) {
      completed[index] = down;
      downs[index] = null;
      if (enabled && !event.isCanceled()) (index == 0 ? left : right).run();
      return true;
    }
    return enabled;
  }

  void clear() { downs[0] = downs[1] = null; }
}
