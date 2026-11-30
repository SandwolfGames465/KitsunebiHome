package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import java.security.MessageDigest;

/** Per-document reading position, keyed by the stable URI string (never the display name). */
final class ReaderPosition {
  static final int FONT_MIN = 60, FONT_MAX = 240, FONT_STEP = 10, FONT_DEFAULT = 100;

  static String key(String uri) {
    try {
      byte[] d = MessageDigest.getInstance("SHA-1").digest(uri.getBytes("UTF-8"));
      StringBuilder sb = new StringBuilder("docpos_");
      for (byte b : d) sb.append(String.format("%02x", b & 0xff));
      return sb.toString();
    } catch (Exception e) { return "docpos_" + Integer.toHexString(uri.hashCode()); }
  }

  static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
  static int clampFont(int f) { return clamp(f, FONT_MIN, FONT_MAX); }

  /** PDF: stored as "p:page". Returns a page in [0,count-1] even if the file changed. */
  static void savePdf(SharedPreferences sp, String uri, int page) {
    sp.edit().putString(key(uri), "p:" + Math.max(0, page)).apply();
  }
  static int loadPdf(SharedPreferences sp, String uri, int pageCount) {
    String s = sp.getString(key(uri), null);
    if (s == null || !s.startsWith("p:") || pageCount <= 0) return 0;
    try { return clamp(Integer.parseInt(s.substring(2)), 0, pageCount - 1); } catch (NumberFormatException e) { return 0; }
  }

  /** EPUB: "e:chapter:progressPermille:font". Progress is a fraction so it survives font and size changes. */
  static void saveEpub(SharedPreferences sp, String uri, int chapter, int page, int pages, int font) {
    int permille = pages <= 1 ? 0 : clamp(page * 1000 / pages, 0, 999);
    sp.edit().putString(key(uri), "e:" + Math.max(0, chapter) + ":" + permille + ":" + clampFont(font)).apply();
  }
  /** Returns {chapter, permille, font}. */
  static int[] loadEpub(SharedPreferences sp, String uri, int chapterCount) {
    int[] r = {0, 0, FONT_DEFAULT};
    String s = sp.getString(key(uri), null);
    if (s == null || !s.startsWith("e:") || chapterCount <= 0) return r;
    String[] p = s.split(":");
    if (p.length != 4) return r;
    try {
      r[0] = clamp(Integer.parseInt(p[1]), 0, chapterCount - 1);
      r[1] = clamp(Integer.parseInt(p[2]), 0, 999);
      r[2] = clampFont(Integer.parseInt(p[3]));
    } catch (NumberFormatException e) { return new int[]{0, 0, FONT_DEFAULT}; }
    return r;
  }
  static int pageFromPermille(int permille, int pages) {
    return pages <= 1 ? 0 : clamp(permille * pages / 1000, 0, pages - 1);
  }
}
