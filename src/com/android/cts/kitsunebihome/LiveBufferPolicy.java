package com.android.cts.kitsunebihome;

/** Per-tune policy. Count buffer episodes, never individual percentage events. */
final class LiveBufferPolicy {
  static final int[] CHOICES = {1000, 3000, 5000, 10000};
  static final int DEFAULT = 3000;
  static final long WINDOW_MS = 90000;
  int cacheMs, stalls;
  boolean bumped, settled, inStall;
  long windowStart;
  LiveBufferPolicy(int value) { cacheMs = valid(value); }
  static int valid(int value) {
    for (int choice : CHOICES) if (choice == value) return value;
    return DEFAULT;
  }
  void restarting() { settled = false; inStall = false; stalls = 0; windowStart = 0; }
  boolean buffering(int percent, long now) {
    if (percent >= 100) { settled = true; inStall = false; return false; }
    if (percent < 0 || !settled || inStall || bumped) return false;
    inStall = true;
    if (stalls == 0 || now - windowStart > WINDOW_MS || now < windowStart) {
      stalls = 0; windowStart = now;
    }
    if (++stalls < 3) return false;
    int next = cacheMs;
    for (int choice : CHOICES) if (choice > cacheMs) { next = choice; break; }
    if (next == cacheMs) return false;
    cacheMs = next; bumped = true;
    return true;
  }
}
