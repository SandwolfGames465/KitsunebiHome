package com.android.cts.kitsunebihome;

import android.content.Context;
import java.util.List;

/** One global policy. Reuse its Session across VLC retries until process death. */
final class AudioNormalization {
  static final String KEY = "audioNormalization";

  static boolean enabled(Context c) {
    return c.getSharedPreferences("k", 0).getBoolean(KEY, true);
  }

  static Session create(Context context) {
    boolean on = enabled(context);
    return new Session(on, on ? AudioLimiter.create(context) : null);
  }

  static final class Session {
    final boolean enabled;
    final boolean limited;
    final int sessionId;
    final String description;
    private final AudioLimiter limiter; // Keep platform effect strongly referenced.

    private Session(boolean on, AudioLimiter handle) {
      enabled = on;
      limiter = handle;
      limited = handle != null;
      sessionId = limited ? handle.sessionId : 0;
      description = !on ? "Volume normalization off" : limited
          ? "Compressor (6 dB makeup) + platform limiter configured (best effort)"
          : "Compressor only (6 dB makeup; platform limiter unavailable)";
    }

    void addOptions(List<String> opts) {
      if (!enabled) return;
      // Integer PCM conversion may clip before the platform effect.
      compressorOptions(opts, 6);
      if (limited) {
        opts.add("--aout=audiotrack");
        opts.add("--audiotrack-session-id=" + sessionId);
      }
    }
  }

  /** Compatibility path without an attached session must use conservative gain. */
  static void addOptions(Context c, List<String> opts) {
    if (enabled(c)) compressorOptions(opts, 6);
  }

  private static void compressorOptions(List<String> opts, int makeup) {
    opts.add("--audio-filter=compressor");
    opts.add("--compressor-makeup-gain=" + makeup);
    opts.add("--compressor-ratio=4");
    opts.add("--compressor-threshold=-20");
    opts.add("--compressor-attack=1.5");
    opts.add("--compressor-release=100");
    opts.add("--compressor-rms-peak=1");
    opts.add("--compressor-knee=1");
  }
}
