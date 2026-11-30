package com.android.cts.kitsunebihome;

/** Pure guide time geometry, no Android types. */
final class GuideTimeline {
  static final long MINUTE = 60000L, SLOT = 30 * MINUTE;
  private GuideTimeline() {}

  /** Non-negative remainder; Math.floorMod needs API 24. */
  static long positiveRem(long a, long m) { long r = a % m; return r < 0 ? r + m : r; }

  /** Epoch ms of the half-hour boundary at or before now (UTC epoch based, so DST safe). */
  static long floorSlot(long now) { return now - positiveRem(now, SLOT); }

  /** Pixel x of now inside the program grid, or -1 when outside [t0, t0+hours*60min). */
  static float lineX(long now, long t0, float ppm, int hours) {
    long end = t0 + hours * 60 * MINUTE;
    if (now < t0 || now >= end) return -1f;
    return (now - t0) / 60000f * ppm;
  }

  /** Ms until the next wall clock minute, always 1..60000. */
  static long untilNextMinute(long now) {
    long d = MINUTE - positiveRem(now, MINUTE);
    return d <= 0 ? MINUTE : d;
  }

  /** Width in pixels of one half-hour header slot. */
  static int slotWidth(float ppm) { return Math.max(1, Math.round(30 * ppm)); }

  /** Visible span of the line within a scroll viewport; true when drawn on screen. */
  static boolean visibleInViewport(float x, float lineW, int scrollX, int viewportW) {
    return x >= 0 && x + lineW > scrollX && x < scrollX + viewportW;
  }
}
