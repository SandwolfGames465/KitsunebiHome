package com.android.cts.kitsunebihome;

import java.util.Locale;

/** Source format metadata, not the audio output device's configuration. */
final class StreamFormat {
  int width, height;
  boolean resolution(int w, int h) {
    if (w <= 0 || h <= 0) return false;
    boolean changed = width > 0 && height > 0 && (w != width || h != height);
    width = w; height = h;
    return changed;
  }
  String video() { return height <= 0 ? "[...]" : height >= 800 ? "[HDTV]" : height >= 600 ? "[HQ]" : "[SD]"; }
  static String audio(int fourcc, String fallback, int channels) {
    // VLC FourCC packs its first ASCII character in the low byte.
    StringBuilder code = new StringBuilder(4);
    for (int i = 0; i < 4; i++) {
      char c = (char) ((fourcc >>> (i * 8)) & 255);
      if (c < 32 || c > 126) return audio(fallback, channels);
      code.append(c);
    }
    return audio(code.toString(), channels);
  }
  static String audio(String codec, int channels) {
    String c = codec == null ? "" : codec.trim().toLowerCase(Locale.ROOT);
    if (c.equals("mp4a") || c.equals("aac")) c = "AAC";
    else if (c.equals("a52") || c.equals("ac-3") || c.equals("ac3")) c = "AC3";
    else if (c.equals("eac3") || c.equals("ec-3") || c.equals("e-ac-3")) c = "EAC3";
    else if (c.equals("mpga")) c = "MPEG";
    else if (c.isEmpty()) c = "Audio";
    else c = c.toUpperCase(Locale.ROOT);
    String layout;
    switch (channels) {
      case 1: layout = "1.0"; break;
      case 2: layout = "2.0"; break;
      case 3: layout = "3.0"; break;
      case 4: layout = "4.0"; break;
      case 5: layout = "5.0"; break;
      case 6: layout = "5.1"; break;
      case 7: layout = "6.1"; break;
      case 8: layout = "7.1"; break;
      default: layout = channels > 0 ? channels + " ch" : "?"; break;
    }
    return c + " " + layout;
  }
}
