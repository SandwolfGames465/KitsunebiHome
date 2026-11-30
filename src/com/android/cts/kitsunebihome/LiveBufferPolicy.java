package com.android.cts.kitsunebihome;

/**
 * Per-channel network-caching target. Every true post-start stall episode raises the target by
 * STEP_MS (any number of times) up to CAP_MS. Startup percentages are never stalls.
 * Pure Java 8, no Android types.
 */
final class LiveBufferPolicy {
  static final int[] CHOICES = {1000, 3000, 5000, 10000};
  static final int DEFAULT = 3000;
  static final int STEP_MS = 4000, CAP_MS = 30000;
  /** Stalls closer together than this are one episode (percent flapping). */
  static final long MIN_GAP_MS = 2000;
  final int manualMs;
  int cacheMs, stalls;
  boolean bumped, settled, inStall;
  long lastStall = Long.MIN_VALUE;
  /** manual = user setting, learned = persisted per-channel target (0 = none). */
  LiveBufferPolicy(int manual, int learned) {
    manualMs = valid(manual);
    cacheMs = Math.min(CAP_MS, Math.max(manualMs, learned));
    bumped = cacheMs > manualMs;
  }
  LiveBufferPolicy(int manual) { this(manual, 0); }
  static int valid(int value) {
    for (int choice : CHOICES) if (choice == value) return value;
    return DEFAULT;
  }
  /** Learn from build-up evidence: target = initial cache + estimated delay, monotonic, capped. Returns new target. */
  int learnedFromBuildUp(int actualInitialCacheMs, long estimatedDelayMs) {
    if (actualInitialCacheMs < 0 || estimatedDelayMs <= 0) return cacheMs;
    long t = Math.min((long) CAP_MS, actualInitialCacheMs + estimatedDelayMs);
    if (t > cacheMs) { cacheMs = (int) t; bumped = true; }
    return cacheMs;
  }
  /** Retune/restart: waits for the next 100% before stalls count again. Target is kept. */
  void restarting() { settled = false; inStall = false; }
  /** Returns true when the target was raised by this call (episode start only). */
  boolean buffering(int percent, long now) {
    if (percent >= 100) { settled = true; inStall = false; return false; }
    if (percent < 0 || !settled || inStall) return false;
    inStall = true;
    if (lastStall != Long.MIN_VALUE && now >= lastStall && now - lastStall < MIN_GAP_MS) return false;
    lastStall = now; stalls++;
    if (cacheMs >= CAP_MS) return false;
    cacheMs = Math.min(CAP_MS, cacheMs + STEP_MS);
    bumped = true;
    return true;
  }
}
