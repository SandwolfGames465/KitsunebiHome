package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Toast;

/** One place that decides how every OSD window is attached: SAW grant uses TYPE_APPLICATION_OVERLAY, otherwise the connected accessibility service uses TYPE_ACCESSIBILITY_OVERLAY. Never an Activity window. */
final class OsdWindow {
  static final String OPEN_ACTION = "com.android.cts.kitsunebihome.OPEN_OSD";
  private static android.content.BroadcastReceiver receiver;
  /** A different process (notably :player) cannot see the accessibility singleton.
   * Send a permission-protected request to the already connected service, never start it or an Activity. */
  static void open(final Context c) {
    if (type(c) != NONE && !PlayerKill.isPlayerProcess(PlayerKill.processName(c), c.getPackageName())) { GlobalOsd.open(c); return; }
    c.sendOrderedBroadcast(new android.content.Intent(OPEN_ACTION).setPackage(c.getPackageName()),
      RemoteControl.PERMISSION, new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context x, android.content.Intent i) {
          if (getResultCode() != android.app.Activity.RESULT_OK) {
            // SAW-only installations still work without an accessibility connection.
            if (type(c) != NONE) GlobalOsd.open(c);
            else fail(c, "no connected overlay host");
          }
        }
      }, new android.os.Handler(android.os.Looper.getMainLooper()), android.app.Activity.RESULT_CANCELED, null, null);
  }
  static void register(final HomeKeyService s) {
    if (receiver != null) return;
    receiver = new android.content.BroadcastReceiver() {
      @Override public void onReceive(Context c, android.content.Intent i) {
        if (OPEN_ACTION.equals(i.getAction()) && service() == s && GlobalOsd.open(s)) setResultCode(android.app.Activity.RESULT_OK);
      }
    };
    android.content.IntentFilter f = new android.content.IntentFilter(OPEN_ACTION);
    if (Build.VERSION.SDK_INT >= 33) s.registerReceiver(receiver, f, RemoteControl.PERMISSION, null, Context.RECEIVER_NOT_EXPORTED);
    else s.registerReceiver(receiver, f, RemoteControl.PERMISSION, null);
  }
  static void unregister(HomeKeyService s) {
    if (receiver == null) return;
    try { s.unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
    receiver = null;
  }
  static final int NONE = 0;
  static final String UNAVAILABLE = "Menu unavailable. Allow Display over other apps or enable the Kitsunebi accessibility service.";
  static volatile String lastFailure = "";

  /** The live connected service, or null. Stale instances are never trusted. */
  static HomeKeyService service() {
    HomeKeyService s = HomeKeyService.instance;
    return s != null && HomeKeyService.connected ? s : null;
  }
  /** Window type available right now for this caller, whatever kind of context it is. */
  static int type(Context c) {
    if (c == null) return NONE;
    if (GlobalOsd.canDraw(c)) return GlobalOsd.overlayType();
    if (service() != null && Build.VERSION.SDK_INT >= 22) return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    return NONE;
  }
  /** Context to build the window with: the connected service when only the accessibility path exists, else the application. */
  static Context host(Context c) {
    if (c == null) return null;
    if (GlobalOsd.canDraw(c)) return c.getApplicationContext() != null ? c.getApplicationContext() : c;
    HomeKeyService s = service();
    return s != null ? s : c;
  }
  static boolean available(Context c) { return type(c) != NONE; }
  /** Logged, visible failure. Never a silent fallback to another screen. */
  static void fail(Context c, String why) {
    lastFailure = why;
    Log.w("OsdWindow", why);
    try { Toast.makeText(c.getApplicationContext(), UNAVAILABLE, Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {}
  }
}
