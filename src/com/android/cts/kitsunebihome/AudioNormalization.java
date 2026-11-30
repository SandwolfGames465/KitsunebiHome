package com.android.cts.kitsunebihome;

import android.content.Context;
import java.util.List;

/** Global compressor policy, applied when a new LibVLC session is created.
 * This is NOT a hard limiter or measured channel loudness calibration.
 */
final class AudioNormalization {
  static final String KEY = "audioNormalization";

  static boolean enabled(Context c) { return c.getSharedPreferences("k", 0).getBoolean(KEY, true); }

  static void addOptions(Context c, List<String> opts) {
    if (!enabled(c)) return;
    opts.add("--audio-filter=compressor");
    opts.add("--compressor-makeup-gain=12");
    opts.add("--compressor-ratio=4");
    opts.add("--compressor-threshold=-20");
    opts.add("--compressor-attack=1.5");
    opts.add("--compressor-release=100");
    opts.add("--compressor-rms-peak=1");
    opts.add("--compressor-knee=1");
  }
}
