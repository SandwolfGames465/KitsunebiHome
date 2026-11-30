package com.android.cts.kitsunebihome;

/** Pure Aero dock geometry and cache keys. No framework state, no blur. */
final class AeroMath {
  private AeroMath() {}
  /** Cached blur is stored at screen aspect, divided by this factor (blur radius is in cached pixels). */
  static final int SCALE = 8;
  static final int RADIUS = 6;
  static int cacheW(int screenW) { return Math.max(1, screenW / SCALE); }
  static int cacheH(int screenH) { return Math.max(1, screenH / SCALE); }
  /** Cache identity. Changes ONLY on wallpaper change, rotation or window resize. Never position, scroll, drag, toggle, reopen. */
  static String key(long wallpaperId, int screenW, int screenH, int rotation) {
    return wallpaperId + ":" + screenW + "x" + screenH + "@" + rotation;
  }
  /** Source rect inside the cached full-screen blur for a dock currently at screen rect (l,t,r,b). Clamped, so moving or resizing the dock never needs a reblur. */
  static int[] source(int l, int t, int r, int b, int screenW, int screenH) {
    int cw = cacheW(screenW), ch = cacheH(screenH);
    float sx = cw / (float) Math.max(1, screenW), sy = ch / (float) Math.max(1, screenH);
    int a = clamp(Math.round(l * sx), 0, cw - 1), c = clamp(Math.round(t * sy), 0, ch - 1);
    int e = clamp(Math.round(r * sx), a + 1, cw), f = clamp(Math.round(b * sy), c + 1, ch);
    return new int[]{a, c, e, f};
  }
  /** Wallpaper center-crop to screen: the part of a w x h wallpaper that fills screenW x screenH, as a source rect. */
  static int[] centerCrop(int w, int h, int screenW, int screenH) {
    float s = Math.max(screenW / (float) w, screenH / (float) h);
    int vw = Math.min(w, Math.round(screenW / s)), vh = Math.min(h, Math.round(screenH / s));
    int x = (w - vw) / 2, y = (h - vh) / 2;
    return new int[]{x, y, x + vw, y + vh};
  }
  static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
