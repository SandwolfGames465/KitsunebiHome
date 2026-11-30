package com.android.cts.kitsunebihome;

/** Pure helpers for the Home favorites grid and the Home widget area (no Android types). */
final class HomeFavoritesPolicy {
  static final int NONE = 0, WRAP = 1;

  /** How tall the Home widget area is: nothing, exactly its content, or the old weighted share. */
  static int widgetArea(boolean widgetsOk, boolean dataVisible, boolean hasInputs, int homeWidgets, boolean addShown) {
    int android = widgetsOk ? homeWidgets : 0;
    boolean content = dataVisible || hasInputs || android > 0 || addShown;
    if (!content) return NONE;
    return WRAP;
  }

  /** Widget zone height: sum of the placed items' real heights plus a gap between each pair; 0 when empty. */
  static int zoneHeight(int[] heights, int gap) {
    int sum = 0, n = 0;
    for (int h : heights) { if (h <= 0) continue; sum += h; n++; }
    return n == 0 ? 0 : sum + gap * (n - 1);
  }

  /** Column of a grid with cols columns under horizontal centre x of a width-wide strip. */
  static int nearestColumn(float x, float width, int cols) {
    if (cols <= 0 || width <= 0) return 0;
    int c = (int) Math.floor(x / width * cols);
    return Math.max(0, Math.min(cols - 1, c));
  }

  /** Item position in the last row of count items closest to the given column, or -1 when empty. */
  static int lastRowTarget(int count, int cols, int col) {
    if (count <= 0 || cols <= 0) return -1;
    int start = (count - 1) / cols * cols;
    return Math.min(start + Math.max(0, col), count - 1);
  }

  /** Column the item at pos sits in. */
  static int columnOf(int pos, int cols) { return cols <= 0 ? 0 : pos % cols; }
}
