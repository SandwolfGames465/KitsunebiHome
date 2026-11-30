package com.android.cts.kitsunebihome;

/** Debug samples have independent rate limits, never a startup-only lifetime quota. */
final class FormatLogGate {
  static final int VIDEO = 0, AUDIO = 1, LAYOUT = 2;
  private final String[] last = new String[3];
  private final long[] at = new long[3];
  void reset() { java.util.Arrays.fill(last, null); java.util.Arrays.fill(at, 0); }
  boolean allow(int kind, String value, long now) {
    if (kind < 0 || kind >= last.length || value == null) return false;
    if (last[kind] != null) {
      long elapsed = now - at[kind];
      if (elapsed >= 0 && elapsed < (value.equals(last[kind]) ? 5000 : 250)) return false;
    }
    last[kind] = value; at[kind] = now; return true;
  }
}
