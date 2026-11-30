package com.android.cts.kitsunebihome;

import android.view.KeyEvent;
import android.view.View;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.List;

/** A page is a viewport of whole channel rows, not a fixed channel count. */
final class GuidePager extends ScrollView {
  final int rowHeight;
  final List<View> channelCells = new ArrayList<View>();
  final List<View> programmeRows = new ArrayList<View>();
  GuidePager(MainActivity a, int rowHeight) { super(a); this.rowHeight = rowHeight; }
  static int direction(int key) {
    switch (key) {
      case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_MEDIA_REWIND: return -1;
      case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return 1;
      default: return 0;
    }
  }
  static int pageRows(int viewport, int rowHeight) {
    return Math.max(1, viewport / Math.max(1, rowHeight));
  }
  void page(int direction) {
    if (getHeight() <= 0 || getChildCount() == 0 || channelCells.isEmpty()) return;
    int viewport = getHeight() - getPaddingTop() - getPaddingBottom();
    int count = pageRows(viewport, rowHeight);
    int limit = Math.max(0, getChildAt(0).getHeight() - viewport);
    int oldY = getScrollY();
    int targetY = Math.max(0, Math.min(limit, oldY + direction * count * rowHeight));
    int focused = -1; boolean programme = false;
    for (int i = 0; i < channelCells.size(); i++) {
      if (channelCells.get(i).hasFocus()) { focused = i; break; }
      if (programmeRows.get(i).hasFocus()) { focused = i; programme = true; break; }
    }
    int delta = Math.round((float) (targetY - oldY) / rowHeight);
    if (focused >= 0) {
      int target = Math.max(0, Math.min(channelCells.size() - 1, focused + delta));
      View row = programme ? programmeRows.get(target) : channelCells.get(target);
      // Prefer the programme under the old horizontal viewport, not an off-screen
      // six-hour cell which would pull the horizontal guide back to its start.
      if (programme) {
        View oldFocus = findFocus();
        if (oldFocus != null) {
          int[] pos = new int[2]; oldFocus.getLocationOnScreen(pos);
          for (View cell : row.getFocusables(View.FOCUS_FORWARD)) {
            int[] xy = new int[2]; cell.getLocationOnScreen(xy);
            if (pos[0] >= xy[0] && pos[0] < xy[0] + cell.getWidth()) { row = cell; break; }
          }
        }
        if (!row.requestFocus()) channelCells.get(target).requestFocus();
      } else row.requestFocus();
    }
    // Focus changes must not trigger ScrollView's default overlapping-page jump.
    scrollTo(getScrollX(), targetY);
  }
  static GuidePager current() {
    MainActivity a = MainActivity.foreground;
    if (a == null || !a.hasWindowFocus() || !"livetv".equals(a.cur)) return null;
    GuidePager pager = a.guidePager;
    return pager != null && pager.isAttachedToWindow() && pager.isShown() ? pager : null;
  }
  static boolean dispatch(KeyEvent event) {
    GuidePager pager = current(); int direction = direction(event.getKeyCode());
    if (pager == null || direction == 0) return false;
    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) pager.page(direction);
    return true;
  }
}
