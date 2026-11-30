package com.android.cts.kitsunebihome;

/** Pushes exact measured dp size to a hosted search widget via options only. AppWidgetHostView.updateAppWidgetSize (no public ignorePadding overload) would re-subtract default provider padding, so it is never called for search. */
final class SearchWidgetSizer {
  interface Sink {
    void options(int minW, int minH, int maxW, int maxH);
  }
  private int lastW = -1, lastH = -1;
  private final Sink sink;
  SearchWidgetSizer(Sink sink) { this.sink = sink; }

  /** Returns true if an update was applied. Cache is set only after success so failures retry on next layout. */
  boolean apply(int widthPx, int heightPx, float density, boolean attached) {
    if (!attached || widthPx <= 0 || heightPx <= 0 || density <= 0) return false;
    int w = Math.round(widthPx / density), h = Math.round(heightPx / density);
    if (w <= 0 || h <= 0) return false;
    if (w == lastW && h == lastH) return false;
    try {
      sink.options(w, h, w, h);
    } catch (RuntimeException | LinkageError e) { return false; }
    lastW = w; lastH = h;
    return true;
  }
}
