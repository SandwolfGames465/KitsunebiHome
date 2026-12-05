package com.android.cts.kitsunebihome;

import android.content.Intent;
import android.net.Uri;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

/** Launcher pages only. Digit, star and pound keys: TV class swallows them, other telephony devices open the dialer prefilled (never a call). */
final class LauncherDialKeys {
  static String symbol(int code) {
    if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return String.valueOf(code - KeyEvent.KEYCODE_0);
    if (code == KeyEvent.KEYCODE_STAR) return "*";
    if (code == KeyEvent.KEYCODE_POUND) return "#";
    return null;
  }
  static Uri uri(String symbol) { return Uri.parse("tel:" + Uri.encode(symbol)); }
  static View focus(MainActivity a) {
    View f = a.getCurrentFocus();
    return f != null ? f : a.getWindow().getDecorView().findFocus();
  }
  static boolean textInput(View f) { return f != null && (f instanceof android.widget.EditText || f.onCheckIsTextEditor()); }
  /** True when the event was consumed. Text input always keeps every key. */
  static boolean dispatch(MainActivity a, KeyEvent e) { return dispatch(a, e, focus(a)); }
  static boolean dispatch(MainActivity a, KeyEvent e, View focused) {
    String s = symbol(e.getKeyCode());
    if (s == null || textInput(focused)) return false;
    if (DevicePresentation.television(a)) return true;
    if (!a.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY)) return false;
    if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
      try { a.startActivity(new Intent(Intent.ACTION_DIAL, uri(s)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
      catch (RuntimeException ignored) { }
    }
    return true;
  }
  private LauncherDialKeys() {}
}
