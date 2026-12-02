package com.android.cts.kitsunebihome;

import android.content.pm.ApplicationInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;

/** Home favorites: real RecyclerView so D-pad focus lands on visible, highlighted cells. */
final class HomeFavoritesGrid {
  final RecyclerView rv;
  final GridLayoutManager lm;
  final int cols;
  final FocusPolicy.Pending pending = new FocusPolicy.Pending();
  final HomeEntry entry = new HomeEntry(pending);
  View entrySource;
  final View header;
  View headerSource;
  int headerCount() { return header == null ? 0 : 1; }
  int adapterPosition(int pos) { return pos + headerCount(); }
  final HomeEntry.Env env = new HomeEntry.Env() {
    public boolean gridHasFocus() { return rv.hasFocus(); }
    public boolean sourceHasFocus() { return entrySource != null && entrySource.hasFocus(); }
    public boolean sourceAttached() { return entrySource != null && entrySource.isAttachedToWindow(); }
    public boolean positionAttached(int pos) { return validPosition(pos) && lm.findViewByPosition(adapterPosition(pos)) != null; }
    public boolean focus(int pos) { View v = validPosition(pos) ? lm.findViewByPosition(adapterPosition(pos)) : null; return v != null && IconGrid.focusCell(v); }
    public boolean ownerActive() { return owner != null && act.page == owner && owner.active; }
    public void escape() { if (entrySource != null) { View s = entrySource; entrySource = null; if (owner != null && owner.dock != null) owner.dock.leaveUp(s); } }
    public void retryLater(long ms, Runnable r) { rv.postDelayed(r, ms); }
    public void scrollTo(int pos) { if (validPosition(pos)) lm.scrollToPosition(adapterPosition(pos)); }
  };
  final MainActivity act;
  final List<ApplicationInfo> apps = new ArrayList<ApplicationInfo>();

  boolean validPosition(int pos) { return pos >= 0 && pos < apps.size(); }

  void submit(List<ApplicationInfo> fresh) {
    entry.clear(); entrySource = null;
    if (physics != null) physics.reload();
  }

  IconGrid physics;
  PageRecord owner;
  private HomeFavoritesGrid(MainActivity a, int cols, View header) {
    act = a; this.cols = cols; this.header = header; rv = new RecyclerView(a);
    LauncherProbe.get(a).watchScroll(rv, LauncherProbe.HOME);
    final HomeFavoritesGrid self = this;
    lm = new GridLayoutManager(a, cols) {
      @Override public View onInterceptFocusSearch(View focused, int dir) {
        int d = dir == View.FOCUS_LEFT ? FocusPolicy.LEFT : dir == View.FOCUS_RIGHT ? FocusPolicy.RIGHT
          : dir == View.FOCUS_UP ? FocusPolicy.UP : dir == View.FOCUS_DOWN ? FocusPolicy.DOWN : FocusPolicy.NONE;
        if (d == FocusPolicy.NONE || focused == null) return null;
        View item = findContainingItemView(focused);
        int fp = item == null ? -1 : getPosition(item) - headerCount();
        // The full-width header keeps normal focus traversal between widget shells.
        if (item != null && getPosition(item) < headerCount()) {
          if (dir != View.FOCUS_DOWN || apps.isEmpty()) return null;
          View next = android.view.FocusFinder.getInstance().findNextFocus((ViewGroup) self.header, focused, dir);
          if (next != null) return next;
          int[] xy = new int[2]; focused.getLocationOnScreen(xy);
          int[] grid = new int[2]; rv.getLocationOnScreen(grid);
          int col = HomeFavoritesPolicy.nearestColumn(xy[0] + focused.getWidth()/2f - grid[0] - rv.getPaddingLeft(), rv.getWidth()-rv.getPaddingLeft()-rv.getPaddingRight(), self.cols);
          int target = Math.min(col, apps.size()-1);
          entrySource = focused; entry.enter(env, target);
          View attached = findViewByPosition(adapterPosition(target));
          return attached != null ? IconGrid.focusTarget(attached) : focused;
        }
        if ((d == FocusPolicy.LEFT || d == FocusPolicy.RIGHT) && item != null && self.act.dockHost != null && self.act.dockHost.getVisibility() == View.VISIBLE
            && self.act.dockRight() == (d == FocusPolicy.RIGHT)) {
          // Landscape side dock: the grid edge facing the dock leaves into it, at the nearest height.
          int col = fp % self.cols;
          if (d == FocusPolicy.RIGHT ? (col == self.cols - 1 || fp == apps.size() - 1) : col == 0) {
            pending.clear(); View dock = self.act.dockSlotNear(self.owner, item); if (dock != null) return dock;
          }
        }
        int t = FocusPolicy.move(pending.base(fp), apps.size(), self.cols, d);
        if (t == FocusPolicy.NONE) { pending.clear(); return null; }
        if (t == FocusPolicy.EXIT_UP) {
          pending.clear();
          if (self.header == null || self.header.getFocusables(View.FOCUS_FORWARD).isEmpty()) return null;
          headerSource = focused; scrollToPositionWithOffset(0, 0);
          rv.requestLayout(); return focused;
        }
        if (t == FocusPolicy.EXIT_DOWN) { pending.clear(); View dock = self.dockTarget(item); return dock != null ? dock : focused; }
        if (t == FocusPolicy.STAY) return focused;
        View v = findViewByPosition(adapterPosition(t));
        if (v != null) { pending.clear(); return IconGrid.focusTarget(v); }
        pending.set(t); scrollToPosition(adapterPosition(t));
        return focused;
      }
      @Override public View onFocusSearchFailed(View focused, int dir, RecyclerView.Recycler r, RecyclerView.State s) { return null; }
      @Override public void onLayoutCompleted(RecyclerView.State state) {
        super.onLayoutCompleted(state);
        if (self.pending.pos >= self.apps.size()) self.entry.abandon(self.env);
        self.entry.onLayout(self.env);
        if (self.headerSource != null) {
          View source = self.headerSource; self.headerSource = null;
          if (source.hasFocus() && self.header.isAttachedToWindow()) {
            java.util.ArrayList<View> stops = self.header.getFocusables(View.FOCUS_FORWARD);
            if (!stops.isEmpty()) stops.get(stops.size()-1).requestFocus();
          }
        }
      }
    };
    lm.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
      @Override public int getSpanSize(int position) { return position < headerCount() ? HomeFavoritesGrid.this.cols : 1; }
    });
  }

  /** Dock row 1 cell closest to the focused favorite's centre, or null. */
  View dockTarget(View item) {
    ViewGroup row = owner != null ? owner.dockRow1 : act.dockRow1;
    if (owner != null && owner.dockVertical) return null;
    if (row == null || row.getChildCount() == 0 || item == null) return null;
    int[] loc = new int[2]; item.getLocationOnScreen(loc);
    float x = loc[0] + item.getWidth() / 2f;
    int[] rl = new int[2]; row.getLocationOnScreen(rl);
    int col = HomeFavoritesPolicy.nearestColumn(x - rl[0], row.getWidth(), row.getChildCount());
    View v = row.getChildAt(col);
    return v != null && v.isFocusable() ? v : null;
  }

  /** Dock Up: focus the last favorites row, closest column to screen x. Returns false if no favorites. */
  boolean enterFromBelow(float screenX, View source) {
    int count = apps.size();
    if (count <= 0 || rv.getWidth() <= 0) return false;
    int[] loc = new int[2]; rv.getLocationOnScreen(loc);
    int col = HomeFavoritesPolicy.nearestColumn(screenX - loc[0] - rv.getPaddingLeft(), rv.getWidth() - rv.getPaddingLeft() - rv.getPaddingRight(), cols);
    int t = HomeFavoritesPolicy.lastRowTarget(count, cols, col);
    entrySource = source;
    if (entry.enter(env, t)) return true;
    // Nearest valid favorite: scan outward from the target, last rows first, for an attached focusable cell.
    for (int d = 1; d < count; d++) {
      for (int p : new int[]{t - d, t + d}) if (validPosition(p) && env.positionAttached(p) && env.focus(p)) return true;
    }
    entry.clear(); entrySource = null;
    return false;
  }

  static HomeFavoritesGrid build(final MainActivity a, final List<ApplicationInfo> initial, int cols) {
    return build(a, initial, cols, null);
  }

  static HomeFavoritesGrid build(final MainActivity a, final List<ApplicationInfo> initial, int cols, View header) {
    final HomeFavoritesGrid g = new HomeFavoritesGrid(a, cols, header);
    g.apps.addAll(initial);
    final RecyclerView rv = g.rv;
    rv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { g.entry.clear(); g.entrySource = null; g.headerSource = null; }
    });
    rv.setLayoutManager(g.lm); rv.setItemAnimator(null); rv.setClipToPadding(false); rv.setFocusable(false);
    rv.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4));
    g.physics = new IconGrid(a, a.owner(), IconLayout.HOME, cols, rv, g.lm, header);
    g.physics.home = g; g.physics.reload();
    return g;
  }
}
