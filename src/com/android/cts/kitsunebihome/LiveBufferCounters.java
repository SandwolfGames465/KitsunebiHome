package com.android.cts.kitsunebihome;

/** Byte counter handling only; neither buffer occupancy nor playback-rate control. */
final class LiveBufferCounters {
  static long bytesDelta(long prev, long now) { return now >= prev ? now - prev : -1; }
  /** libvlc readBytes is a signed int that can wrap; widen to unsigned. */
  static long unsigned(int value) { return value & 0xFFFFFFFFL; }
}
