package com.android.cts.kitsunebihome;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Optional: sends the Home key to Kitsunebi Home. Watches key events only, reads no screen content. */
public class HomeKeyService extends AccessibilityService {
  @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
  @Override public void onInterrupt() {}

  @Override protected boolean onKeyEvent(KeyEvent e) {
    if (e.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
    if (e.getAction() == KeyEvent.ACTION_UP) {
      try {
        PlayerActivity.stopCurrent();
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("goHome", true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
      } catch (Throwable t) {}
    }
    return true;
  }

  static boolean enabled(Context c) {
    try {
      String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
      return s != null && s.contains(new ComponentName(c, HomeKeyService.class).flattenToString());
    } catch (Throwable t) { return false; }
  }
}
