package com.android.cts.kitsunebihome;

/**
 * Per-channel network-caching target. Every true post-start stall episode raises the target by
 * STEP_MS (any number of times) up to CAP_MS. Startup percentages are never stalls.
 * Pure Java 8, no Android types.
 */
final class LiveBufferPolicy {
  static final int[] CHOICES = {1000, 3000, 5000, 7500, 10000};
  static final int DEFAULT = 7500;
  static final int STEP_MS = 4000, CAP_MS = 30000;
  /** Stalls closer together than this are one episode (percent flapping). */
  static final long MIN_GAP_MS = 2000;
  final int manualMs;
  final boolean explicit;
  final boolean fromLearned;
  int cacheMs, stalls;
  boolean bumped, settled, inStall;
  long lastStall = Long.MIN_VALUE;
  /** manual = user setting, learned = persisted per-channel target (0 = none). */
  LiveBufferPolicy(int manual, int learned) {
    this(manual, learned, false);
  }
  LiveBufferPolicy(int manual, int learned, boolean explicit) {
    manualMs = valid(manual);
    this.explicit = explicit;
    cacheMs = explicit ? manualMs : Math.min(CAP_MS, Math.max(manualMs, learned));
    fromLearned = !explicit && cacheMs > manualMs;
    bumped = fromLearned;
  }
  LiveBufferPolicy(int manual) { this(manual, 0); }
  String targetSource() {
    if (stalls > 0 && bumped) return "auto-raised";
    if (fromLearned) return "learned";
    return explicit ? "setting" : "default";
  }
  static int valid(int value) {
    for (int choice : CHOICES) if (choice == value) return value;
    return DEFAULT;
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
