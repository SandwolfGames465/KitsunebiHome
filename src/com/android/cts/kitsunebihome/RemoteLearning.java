package com.android.cts.kitsunebihome;

import android.view.KeyEvent;

/** In-process handoff, no exported receiver or screen-content access. */
final class RemoteLearning {
  interface Listener { void captured(KeyEvent event); default boolean accepts(KeyEvent event) { return true; } }
  private static Listener listener;
  static void begin(Listener next) { listener = next; }
  static void cancel() { listener = null; }
  static boolean accepts(KeyEvent e) { return listener != null && listener.accepts(e); }
  static boolean active() { return listener != null; }
  static void capture(KeyEvent event) {
    Listener current = listener; listener = null;
    if (current != null) current.captured(event);
  }
  /** Swallow repeats and release after learning, so the new mapping cannot fire. */
  static final class KeyTail {
    private int key, scan, device;
    private long downTime;
    private boolean pending;
    void remember(KeyEvent e) {
      key = e.getKeyCode(); scan = e.getScanCode(); device = e.getDeviceId();
      downTime = e.getDownTime(); pending = true;
    }
    boolean consume(KeyEvent e) {
      if (!pending || e.getKeyCode() != key || e.getScanCode() != scan ||
          e.getDeviceId() != device || e.getDownTime() != downTime) return false;
      if (e.getAction() == KeyEvent.ACTION_UP) pending = false;
      return true;
    }
  }
}
