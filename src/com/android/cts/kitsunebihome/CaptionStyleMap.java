package com.android.cts.kitsunebihome;

import java.util.ArrayList;

/** Maps Android caption preferences to libVLC options at player creation. Only values the user actually set are emitted.
 *  Text scale uses --sub-text-scale (percent, default 100, continuous); grid-mode CEA ignores it (known limit). */
final class CaptionStyleMap {
  private CaptionStyleMap() {}
  /** Percent for --sub-text-scale, clamped 10..500. Returns 0 when the scale is default or invalid (nothing emitted). */
  static int textScalePercent(float scale) {
    if (Float.isNaN(scale) || Float.isInfinite(scale) || scale <= 0f) return 0;
    int p = Math.max(10, Math.min(500, Math.round(scale * 100f)));
    return p == 100 ? 0 : p;
  }
  static int alpha(int argb) { return (argb >>> 24) & 255; }
  static int rgb(int argb) { return argb & 0xffffff; }
  static void color(ArrayList<String> o, String key, boolean has, int argb) {
    if (!has) return;
    o.add("--freetype-" + key + "color=" + rgb(argb));
    o.add("--freetype-" + key + "opacity=" + alpha(argb));
  }
  /** Edge types follow Android: 1 outline, 2 drop shadow, 0 none. The opposite style is always cleared. Unknown types are ignored. */
  static ArrayList<String> options(float scale, boolean hasFg, int fg, boolean hasBg, int bg, boolean hasEdgeType, int edgeType, boolean hasEdgeColor, int edge) {
    ArrayList<String> o = new ArrayList<String>();
    int pct = textScalePercent(scale);
    if (pct > 0) o.add("--sub-text-scale=" + pct);
    color(o, "", hasFg, fg);
    color(o, "background-", hasBg, bg);
    if (!hasEdgeType) return o;
    if (edgeType == 1) {
      if (hasEdgeColor) { o.add("--freetype-outline-color=" + rgb(edge)); o.add("--freetype-outline-opacity=" + alpha(edge)); }
      o.add("--freetype-shadow-opacity=0");
    } else if (edgeType == 2) {
      if (hasEdgeColor) { o.add("--freetype-shadow-color=" + rgb(edge)); o.add("--freetype-shadow-opacity=" + alpha(edge)); }
      o.add("--freetype-outline-thickness=0");
    } else if (edgeType == 0) {
      o.add("--freetype-outline-thickness=0"); o.add("--freetype-shadow-opacity=0");
    }
    return o;
  }
}
