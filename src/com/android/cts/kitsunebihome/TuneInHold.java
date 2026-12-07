package com.android.cts.kitsunebihome;

/**
 * Startup hold decision, pure Java 8. The caller feeds cumulative bytes read (widened unsigned)
 * while the player starts and asks release(). The player is not paused externally (that stops
 * adaptive HTTP), so the buffer figure is an estimate of delivery (bytes read / stream rate),
 * not a real queue depth.
 */
final class TuneInHold {
  static final long PROBE_MS = 2000, MAX_MS = 15000;
  static final double FAST_RATIO = 3.0, SLOW_RATIO = 1.3;
  static final long UNKNOWN_HOLD_MS = 6000;
  final long start, targetMs;
  static final long PRIOR_MS = 5000;
  final double streamBps; // bytes/second, 0 = unknown
  /** Remembered server speed (bytes/s, 0 none). Only ever lowers the early estimate; never inflates it. */
  final double priorBps;
  private long firstWall, lastWall, lastBytes, totalBytes, sampleAfter;
  private boolean seen;
  TuneInHold(long wall, int targetMs, double streamBytesPerSec) { this(wall, targetMs, streamBytesPerSec, 0); }
  TuneInHold(long wall, int targetMs, double streamBytesPerSec, double savedServerBps) {
    priorBps = (savedServerBps > 0 && savedServerBps <= LiveBufferStore.MAX_BPS) ? savedServerBps : 0;
    start = wall; sampleAfter = wall; lastWall = wall; this.targetMs = targetMs;
    streamBps = (streamBytesPerSec > 0 && !Double.isNaN(streamBytesPerSec) && !Double.isInfinite(streamBytesPerSec)) ? streamBytesPerSec : 0;
  }
  void sample(long wall, long bytes) {
    // Only independently acquired, monotonic samples from this tune are evidence.
    if (wall < sampleAfter || bytes < 0 || (seen && wall <= lastWall)) return;
    if (!seen) { seen = true; firstWall = lastWall = wall; lastBytes = bytes; return; }
    long d = LiveBufferCounters.bytesDelta(lastBytes, bytes);
    lastBytes = bytes; lastWall = wall;
    if (d < 0) { firstWall = wall; totalBytes = 0; return; } // reset starts a new window
    totalBytes += d;
  }
  /** A user pause/resume breaks continuity; ignore already acquired pre-boundary snapshots. */
  void restartSamplesAt(long wall) {
    sampleAfter = Math.max(sampleAfter, wall);
    seen = false; totalBytes = 0; firstWall = lastWall = sampleAfter;
  }
  /** Observed input delivery over the actual sample window, not server capacity or queue depth. */
  double throughput(long wall) {
    long el = lastWall - firstWall;
    return !seen || wall < lastWall || el <= 0 ? 0 : totalBytes * 1000.0 / el;
  }
  /** Rate used for decisions: measured only, except in the first PRIOR_MS a slower saved rate caps it. */
  double effectiveThroughput(long wall) {
    double thr = throughput(wall);
    if (priorBps > 0 && thr > 0 && wall - start < PRIOR_MS) return Math.min(thr, priorBps);
    return thr;
  }
  /** Estimated delivered media ms (bytes read / stream rate), not a queue depth;, or -1 when stream rate unknown. */
  long estimatedBufferMs() { return streamBps > 0 ? (long) (totalBytes * 1000.0 / streamBps) : -1; }
  /** Desired hold length in ms given evidence so far (probe not over = PROBE_MS). */
  long desiredHoldMs(long wall) {
    long el = wall - start;
    if (el < PROBE_MS) return PROBE_MS;
    double thr = effectiveThroughput(wall);
    if (!(thr > 0)) return MAX_MS;
    if (streamBps <= 0) return Math.min(MAX_MS, UNKNOWN_HOLD_MS);
    double ratio = thr / streamBps;
    if (ratio >= FAST_RATIO) return PROBE_MS;
    if (ratio < SLOW_RATIO) return MAX_MS;
    // in between: time to fetch targetMs of media at the observed rate, within bounds
    double need = targetMs * streamBps / thr;
    return Math.max(PROBE_MS, Math.min(MAX_MS, (long) need + PROBE_MS / 2));
  }
  /**
   * As release(wall), but when no byte progress is observed (counter unavailable) and the
   * native player reports ready (Buffering 100 plus an actual frame, not a queue claim), release
   * from PROBE_MS instead of forcing MAX_MS. Positive measured slow evidence is still honored.
   */
  boolean release(long wall, boolean nativeReady) {
    long el = wall - start;
    if (el >= MAX_MS) return true;
    if (el < PROBE_MS) return false;
    if (!(effectiveThroughput(wall) > 0)) return nativeReady;
    return release(wall);
  }
  boolean release(long wall) {
    long el = wall - start;
    if (el >= MAX_MS) return true;
    if (el < PROBE_MS) return false;
    return el >= desiredHoldMs(wall);
  }
}
