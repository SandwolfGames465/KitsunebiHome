package com.android.cts.kitsunebihome;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;

/** Shared UI accent. Orange by default; on API 31+ only, an accent derived from the ACTUAL wallpaper colors the system reports.
 * Health crimson/blue, success green and other semantic colors are not routed through here. */
final class Accent {
  static final int ORANGE = 0xffff9900;
  private static volatile int color = ORANGE;
  private static volatile boolean wallpaper = false;
  private static Object listener;

  static int get() { return color; }
  /** True only when the current accent came from the wallpaper palette. */
  static boolean fromWallpaper() { return wallpaper; }
  /** Accent with its own alpha, for translucent fills. */
  static int fill(int alpha) { return (alpha << 24) | (color & 0xffffff); }

  /** Pure policy. primary is the wallpaper primary color or 0 when none reported. Returns ORANGE below API31 or without a color. */
  static int choose(int sdk, int primary) {
    if (sdk < 31 || primary == 0) return ORANGE;
    float[] hsv = new float[3];
    Color.colorToHSV(primary | 0xff000000, hsv);
    if (hsv[1] < 0.15f) return ORANGE; // grey wallpaper: no usable hue
    hsv[1] = Math.max(hsv[1], 0.55f);
    hsv[2] = Math.max(hsv[2], 0.85f); // stays readable over the dark navy panels
    return Color.HSVToColor(hsv);
  }

  /** Reads the current wallpaper colors and publishes. Returns true when the accent changed. */
  static boolean refresh(Context c) {
    int primary = 0;
    if (Build.VERSION.SDK_INT >= 31) {
      try {
        WallpaperManager wm = (WallpaperManager) c.getSystemService(Context.WALLPAPER_SERVICE);
        WallpaperColors wc = wm == null ? null : wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
        if (wc != null) primary = wc.getPrimaryColor().toArgb();
      } catch (RuntimeException ignored) {}
    }
    return publish(choose(Build.VERSION.SDK_INT, primary), primary != 0 && Build.VERSION.SDK_INT >= 31);
  }

  static boolean publish(int next, boolean fromWp) {
    boolean changed = next != color;
    color = next; wallpaper = fromWp && next != ORANGE;
    MainActivity.ORANGE = next; OsdDialog.ORANGE = next; PermActivity.ORANGE = next; PermissionMenu.ORANGE = next; RemoteButtonsMenu.ORANGE = next;
    return changed;
  }

  interface Changed { void run(); }

  /** API31+: wallpaper changes refresh the accent and call back on the main thread. Idempotent; stop() unregisters. */
  static synchronized void watch(final Context c, final Changed cb) {
    if (Build.VERSION.SDK_INT < 31 || listener != null) return;
    final Context app = c.getApplicationContext();
    final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    WallpaperManager.OnColorsChangedListener l = new WallpaperManager.OnColorsChangedListener() {
      @Override public void onColorsChanged(WallpaperColors colors, int which) {
        if ((which & WallpaperManager.FLAG_SYSTEM) == 0) return;
        h.post(new Runnable() { public void run() { if (refresh(app) && cb != null) cb.run(); }});
      }
    };
    try {
      ((WallpaperManager) app.getSystemService(Context.WALLPAPER_SERVICE)).addOnColorsChangedListener(l, h);
      listener = l;
    } catch (RuntimeException ignored) {}
  }

  static synchronized void stop(Context c) {
    if (listener == null) return;
    try { ((WallpaperManager) c.getApplicationContext().getSystemService(Context.WALLPAPER_SERVICE)).removeOnColorsChangedListener((WallpaperManager.OnColorsChangedListener) listener); } catch (RuntimeException ignored) {}
    listener = null;
  }
}
