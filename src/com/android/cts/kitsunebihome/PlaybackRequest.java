package com.android.cts.kitsunebihome;

import java.net.URLDecoder;
import java.util.Locale;

/** Only the two supported HTTP headers become VLC options, never arbitrary playlist options. */
final class PlaybackRequest {
  final String uri, userAgent, referrer;
  PlaybackRequest(String raw, String agent, String refer) {
    String u = raw == null ? "" : raw.trim();
    int pipe = u.indexOf('|');
    if (pipe >= 0) {
      String suffix = u.substring(pipe + 1); u = u.substring(0, pipe);
      for (String pair : suffix.split("&")) {
        int eq = pair.indexOf('='); if (eq < 0) continue;
        String key = decode(pair.substring(0, eq)).toLowerCase(Locale.US);
        String value = decode(pair.substring(eq + 1));
        if (key.equals("user-agent") || key.equals("http-user-agent")) agent = value;
        if (key.equals("referer") || key.equals("referrer") || key.equals("http-referrer")) refer = value;
      }
    }
    uri = u; userAgent = header(agent); referrer = header(refer);
  }
  static String decode(String s) {
    try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
  }
  static String header(String s) {
    if (s == null || s.length() > 4096) return "";
    for (int i = 0; i < s.length(); i++) if (s.charAt(i) < 32 || s.charAt(i) == 127) return "";
    return s.trim();
  }
  static int next(int index, int delta, int count, boolean wrap) {
    if (count <= 0) return -1;
    int n = index + delta;
    return wrap ? ((n % count) + count) % count : (n >= 0 && n < count ? n : -1);
  }
  static int findNumber(String[] numbers, String digits) {
    if (digits.length() == 0) return -1;
    for (int i = 0; i < numbers.length; i++) if (digits.equals(numbers[i])) return i;
    // Accept leading zeroes, without turning 2.1 into 21.
    String d = digits.replaceFirst("^0+(?!$)", "");
    for (int i = 0; i < numbers.length; i++)
      if (d.equals(numbers[i].replaceFirst("^0+(?!$)", ""))) return i;
    return -1;
  }
  static boolean portrait(int width, int height, int sarNum, int sarDen, boolean rotated) {
    double w = width * (sarNum > 0 && sarDen > 0 ? (double) sarNum / sarDen : 1.0);
    return rotated ? w > height : height > w;
  }
}
