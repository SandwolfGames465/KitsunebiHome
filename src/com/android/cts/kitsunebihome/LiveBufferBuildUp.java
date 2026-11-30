package com.android.cts.kitsunebihome;

/**
 * Slow-play build-up controller. Pure Java 8. Player calls tick() about once a second with
 * monotonic wall time, player media time, the rate libvlc reports and cumulative bytes read.
 * It returns the rate to request (1.0f or SLOW). Estimated delay counts only time when the
 * player really advanced slower than wall time, bytes were arriving, and nothing paused.
 * It never claims to know the real queue.
 */
final class LiveBufferBuildUp {
  static final long CYCLE_MS = 60000, MAX_GAP_MS = 2500, REST_MS = 5000;
  static final int GOAL_CAP_MS = 30000;
  static final int MAX_REJECTS = 3;
  final float slow;
  final int baseMs, goalMs;
  long estDelayMs;
  private float requested = 1f;
  private boolean cycling, wantSlow, started;
  private long cycleStart, restStart, lastWall, lastMedia, lastBytes;
  private int rejects;
  private boolean disabled;

  /** fps <= 0 falls back to 25. baseMs = initial network-caching used for this tune. */
  LiveBufferBuildUp(float fps, int baseMs, int goalMs) {
    if (!(fps >= 5 && fps <= 120)) fps = 25f;
    slow = 1f - 1f / (2f * fps);
    this.baseMs = baseMs;
    this.goalMs = Math.min(GOAL_CAP_MS, goalMs);
  }
  static long bytesDelta(long prev, long now) {
    return now >= prev ? now - prev : -1;
  }
  /** libvlc readBytes is a signed int that can wrap; widen to unsigned. */
  static long unsigned(int v) { return v & 0xFFFFFFFFL; }
  boolean done() { return disabled || baseMs + estDelayMs >= goalMs; }
  boolean disabled() { return disabled; }
  /** Pause, stall, retune, seek: credit forfeited, estimate drained, back to 1.0. */
  void reset(long wall) {
    estDelayMs = 0; cycling = false; wantSlow = false; requested = 1f; started = false; restStart = wall;
  }
  /** Returns rate to request. */
  float tick(long wall, long mediaMs, float reportedRate, long bytes, boolean playing) {
    if (disabled) return 1f;
    if (!playing) { reset(wall); lastWall = wall; return 1f; }
    if (!started) {
      started = true; lastWall = wall; lastMedia = mediaMs; lastBytes = bytes;
      cycling = true; cycleStart = wall; wantSlow = true; requested = slow;
      return requested;
    }
    long dw = wall - lastWall, dm = mediaMs - lastMedia, db = bytesDelta(lastBytes, bytes);
    lastWall = wall; lastMedia = mediaMs; lastBytes = bytes;
    if (dw <= 0 || dw > MAX_GAP_MS || dm < 0) { reset(wall); return 1f; }
    // Rate rejection: asked for slow, libvlc still reports ~1.
    if (requested < 1f && reportedRate > 0f && reportedRate > requested + (1f - requested) * 0.5f) {
      if (++rejects >= MAX_REJECTS) { disabled = true; estDelayMs = 0; return 1f; }
    } else if (requested < 1f) rejects = 0;
    if (requested < 1f && db > 0 && dm < dw) {
      long credit = dw - dm;
      long cap = Math.round(dw * (1f - requested) * 1.5f) + 20;
      estDelayMs += Math.min(credit, cap);
    }
    if (db == 0) { // network delivered nothing this tick: never keep slowing blind
      requested = 1f; wantSlow = false; return 1f;
    }
    if (done()) { requested = 1f; cycling = false; return 1f; }
    if (cycling) {
      if (wall - cycleStart >= CYCLE_MS) { cycling = false; restStart = wall; requested = 1f; }
      else { requested = slow; }
    } else if (wall - restStart >= REST_MS) {
      cycling = true; cycleStart = wall; requested = slow;
    } else requested = 1f;
    return requested;
  }
}
