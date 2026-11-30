package com.android.cts.kitsunebihome;

import android.content.Context;

/** Persisted opt-in for technical text, separate from ordinary tune/buffer UI. */
final class DebugOverlay {
  static boolean enabled(Context c) {
    return c.getSharedPreferences("k", 0).getBoolean("debugOverlay", false);
  }
  static String status(boolean debug, boolean error, String text, String digits) {
    if (!digits.isEmpty()) return "Channel " + digits + "...";
    if (error && (text.startsWith("Your subscription card may be invalid.\n") || text.equals("Could not acquire satellite. Press Play or OK to re-tune."))) return text;
    if (debug) return error && !text.contains("Press Play to retry") ? text + " Press Play to retry." : text;
    if (error) return "Unable to play. Press Play to retry.";
    if (text.startsWith("Playing")) return "";
    if (text.startsWith("Acquiring Satellite: ")) {
      int end = text.indexOf('%');
      return end >= 0 ? text.substring(0, end + 1) : "Acquiring Satellite...";
    }
    if (text.startsWith("Buffering")) {
      int end = text.indexOf('%');
      return end >= 0 ? text.substring(0, end + 1) : "Buffering...";
    }
    if (text.startsWith("Tuning")) return "Tuning...";
    if (text.startsWith("Retrying")) return "Retrying...";
    return text;
  }
}
