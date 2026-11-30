package com.android.cts.kitsunebihome;

/** Pure cursor math for mouse mode: continuous, monotonic acceleration by held time, not by key repeat rate. */
final class CursorMotion {
  static float speed(long heldMs, float density) {
    float t = Math.max(0, Math.min(1, heldMs / 1400f));
    return (120f + (1100f - 120f) * t * t) * density; // pixels per second
  }
  /** Normalized movement for the held direction vector, so diagonals are not faster. */
  static float[] step(int dx, int dy, long heldMs, long dtMs, float density) {
    float len = (float) Math.sqrt(dx * dx + dy * dy);
    if (len == 0 || dtMs <= 0) return new float[] {0, 0};
    float px = speed(heldMs, density) * dtMs / 1000f;
    return new float[] {dx / len * px, dy / len * px};
  }
  /** 0 none, 1 up, 2 down, 3 left, 4 right: outward direction held at a 2 percent edge band. */
  static int edge(float cx, float cy, int sw, int sh, int dx, int dy) {
    float mx = sw * 0.02f, my = sh * 0.02f;
    if (dy < 0 && cy <= my) return 1;
    if (dy > 0 && cy >= sh - 1 - my) return 2;
    if (dx < 0 && cx <= mx) return 3;
    if (dx > 0 && cx >= sw - 1 - mx) return 4;
    return 0;
  }
}
