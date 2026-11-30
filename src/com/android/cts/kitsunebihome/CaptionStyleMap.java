package com.android.cts.kitsunebihome;

import java.util.ArrayList;

/** Maps Android caption preferences to libVLC freetype options. Only values the user actually set are emitted. */
final class CaptionStyleMap {
  private CaptionStyleMap() {}
  /** VLC relsize is a percent divisor: text height = 100/N percent of the video. Smaller N is bigger text; default is 16. */
  static int relFontSize(float scale) {
    if (Float.isNaN(scale) || scale <= 0f || Math.abs(scale - 1f) < 0.01f) return 0;
    return Math.max(6, Math.min(40, Math.round(16f / scale)));
  }
  static int alpha(int argb) { return (argb >>> 24) & 255; }
  static int rgb(int argb) { return argb & 0xffffff; }
  static void color(ArrayList<String> o, String key, boolean has, int argb) {
    if (!has) return;
    o.add("--freetype-" + key + "color=" + rgb(argb));
    o.add("--freetype-" + (key.isEmpty() ? "" : key) + "opacity=" + alpha(argb));
  }
  /** Edge types follow Android: 1 outline, 2 drop shadow, 0 none. Unknown types are ignored. */
  static ArrayList<String> options(float scale, boolean hasFg, int fg, boolean hasBg, int bg, boolean hasEdge, int edgeType, int edge) {
    ArrayList<String> o = new ArrayList<String>();
    int size = relFontSize(scale);
    if (size > 0) o.add("--freetype-rel-fontsize=" + size);
    color(o, "", hasFg, fg);
    color(o, "background-", hasBg, bg);
    if (hasEdge) {
      if (edgeType == 1) { o.add("--freetype-outline-color=" + rgb(edge)); o.add("--freetype-outline-opacity=" + alpha(edge)); }
      else if (edgeType == 2) { o.add("--freetype-shadow-color=" + rgb(edge)); o.add("--freetype-shadow-opacity=" + alpha(edge)); }
      else if (edgeType == 0) o.add("--freetype-outline-thickness=0");
    }
    return o;
  }
}
