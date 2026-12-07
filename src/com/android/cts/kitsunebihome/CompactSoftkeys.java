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
    if (index < 0 || index > 1) return false;
    if (index == 1) return dispatchRight(event,enabled,right);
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

  private boolean rightLong;
  private boolean dispatchRight(KeyEvent event,boolean enabled,Runnable action) {
    KeyEvent down=downs[1];
    boolean matched=same(down,event) && down.getKeyCode()==event.getKeyCode();
    if(event.getAction()==KeyEvent.ACTION_DOWN) {
      if(!enabled) { clearRight();return false; }
      if(event.getRepeatCount()==0 && !matched && !same(completed[1],event)) {
        downs[1]=new KeyEvent(event);rightLong=event.isLongPress();
      } else if(matched && (event.getRepeatCount()>0 || event.isLongPress())) rightLong=true;
      return false;
    }
    if(event.getAction()==KeyEvent.ACTION_UP && matched) {
      completed[1]=down;downs[1]=null;
      long duration=event.getEventTime()-down.getDownTime();
      boolean shortPress=enabled && !rightLong && !event.isCanceled()
          && (event.getFlags() & (KeyEvent.FLAG_LONG_PRESS | KeyEvent.FLAG_CANCELED_LONG_PRESS))==0
          && duration>=0 && duration<android.view.ViewConfiguration.getLongPressTimeout();
      rightLong=false;
      if(shortPress) { action.run();return true; }
    }
    return false;
  }
  void clearRight() { downs[1]=null;rightLong=false; }
  void clear() { downs[0]=null;clearRight(); }
}
