package com.android.cts.kitsunebihome;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Toast;

/** One place that decides how every OSD window is attached: SAW grant uses TYPE_APPLICATION_OVERLAY, otherwise the connected accessibility service uses TYPE_ACCESSIBILITY_OVERLAY. */
final class OsdWindow {
  static final int NONE = 0;
  static final String UNAVAILABLE = "Menu unavailable. Allow Display over other apps or enable the Kitsunebi accessibility service.";
  static volatile String lastFailure = "";

  /** Window type usable from this context, or NONE. */
  static int type(Context c) {
    if (c == null) return NONE;
    if (GlobalOsd.canDraw(c)) return GlobalOsd.overlayType();
    if (c instanceof AccessibilityService && Build.VERSION.SDK_INT >= 22) return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    return NONE;
  }
  /** The connected service when there is one (it owns the window), otherwise the caller's own context. */
  static Context host(Context c) {
    HomeKeyService s = HomeKeyService.instance;
    return s != null && HomeKeyService.connected ? s : c;
  }
  static boolean available(Context c) { return type(host(c)) != NONE; }
  /** Logged, visible failure. Never a silent fallback to another screen. */
  static void fail(Context c, String why) {
    lastFailure = why;
    Log.w("OsdWindow", why);
    try { Toast.makeText(c.getApplicationContext(), UNAVAILABLE, Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {}
  }
}
