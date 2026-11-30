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
  private boolean cycling, started;
  private long cycleStart, restStart, lastWall, lastMedia, lastBytes, lastByteWall;
  private int rejects;
  private boolean disabled;
  private double streamBps, density; // bytes/s known bitrate, learned bytes per media ms
  static final float RATE_EPS = 0.004f;
  static final long WINDOW_MS = 3000, GRACE_MS = 6000;
  private long winWall, winMedia, winBytes, winCredit;
  private boolean winRateOk;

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
  /** Known stream rate, bytes/s (0 unknown). With it, a window needs >=80% of expected bytes. */
  void setStreamBytesPerSec(double bps) { streamBps = bps > 0 && bps < 1e9 ? bps : 0; }
  boolean done() { return disabled || baseMs + estDelayMs >= goalMs; }
  boolean disabled() { return disabled; }
  /** Disabled (rate rejected) is sticky for this instance; use a new instance on a new tune. */
  /** Pause, stall, retune, seek: credit forfeited, estimate drained, back to 1.0. */
  void reset(long wall) {
    estDelayMs = 0; cycling = false; requested = 1f; started = false; restStart = wall; winWall = 0; winMedia = 0; winBytes = 0; winCredit = 0; winRateOk = true;
  }
  /** Returns rate to request. */
  float tick(long wall, long mediaMs, float reportedRate, long bytes, boolean playing) {
    if (disabled) return 1f;
    if (!playing) { reset(wall); lastWall = wall; return 1f; }
    if (!started) {
      started = true; lastWall = wall; lastMedia = mediaMs; lastBytes = bytes; lastByteWall = wall;
      winWall = 0; winMedia = 0; winBytes = 0; winCredit = 0; winRateOk = true;
      if (done()) { cycling = false; requested = 1f; return 1f; }
      cycling = true; cycleStart = wall; requested = slow;
      return requested;
    }
    long dw = wall - lastWall, dm = mediaMs - lastMedia, db = bytesDelta(lastBytes, bytes);
    lastWall = wall; lastMedia = mediaMs; lastBytes = bytes;
    if (dw <= 0 || dw > MAX_GAP_MS || dm < 0 || db < 0) { reset(wall); return 1f; }
    if (db > 0) lastByteWall = wall;
    boolean accepted = reportedRate > 0f && Math.abs(reportedRate - requested) <= RATE_EPS;
    if (requested < 1f) {
      if (reportedRate > 0f && reportedRate > requested + (1f - requested) * 0.5f) {
        if (++rejects >= MAX_REJECTS) { disabled = true; estDelayMs = 0; return 1f; }
      } else if (accepted) rejects = 0;
    }
    // Credit is pending per window and committed only if rate was accepted every tick, media
    // advanced no faster than wall, and bytes kept pace with the stream.
    if (requested < 1f) {
      winWall += dw; winMedia += dm; winBytes += db;
      if (!accepted || dm <= 0 || dm > dw) winRateOk = false;
      else if (dw > dm) winCredit += Math.min(dw - dm, Math.round(dw * (1f - requested) * 1.5f) + 20);
      if (winWall >= WINDOW_MS) {
        boolean pace;
        if (streamBps > 0) pace = winBytes >= streamBps * winMedia / 1000.0 * 0.8;
        else pace = winBytes > 0 && (density <= 0 || winBytes >= density * winMedia * 0.5);
        if (winBytes > 0 && winMedia > 0) density = density > 0 ? density * 0.7 + 0.3 * winBytes / winMedia : (double) winBytes / winMedia;
        if (winRateOk && pace) estDelayMs += winCredit;
        winWall = 0; winMedia = 0; winBytes = 0; winCredit = 0; winRateOk = true;
      }
    }
    if (wall - lastByteWall > GRACE_MS) { // network silent beyond HLS burst grace
      requested = 1f; winWall = 0; winMedia = 0; winBytes = 0; winCredit = 0; winRateOk = true;
      cycling = false; restStart = wall; return 1f;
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
