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
  final HomeEntry.Env env = new HomeEntry.Env() {
    public boolean gridHasFocus() { return rv.hasFocus(); }
    public boolean sourceHasFocus() { return entrySource != null && entrySource.hasFocus(); }
    public boolean sourceAttached() { return entrySource != null && entrySource.isAttachedToWindow(); }
    public boolean positionAttached(int pos) { return validPosition(pos) && lm.findViewByPosition(pos) != null; }
    public boolean focus(int pos) { View v = validPosition(pos) ? lm.findViewByPosition(pos) : null; return v != null && IconGrid.focusCell(v); }
    public void scrollTo(int pos) { if (validPosition(pos)) lm.scrollToPosition(pos); }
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
  private HomeFavoritesGrid(MainActivity a, int cols) {
    act = a; this.cols = cols; rv = new RecyclerView(a);
    final HomeFavoritesGrid self = this;
    lm = new GridLayoutManager(a, cols) {
      @Override public View onInterceptFocusSearch(View focused, int dir) {
        int d = dir == View.FOCUS_LEFT ? FocusPolicy.LEFT : dir == View.FOCUS_RIGHT ? FocusPolicy.RIGHT
          : dir == View.FOCUS_UP ? FocusPolicy.UP : dir == View.FOCUS_DOWN ? FocusPolicy.DOWN : FocusPolicy.NONE;
        if (d == FocusPolicy.NONE || focused == null) return null;
        View item = findContainingItemView(focused);
        int fp = item == null ? -1 : getPosition(item);
        int t = FocusPolicy.move(pending.base(fp), getItemCount(), self.cols, d);
        if (t == FocusPolicy.NONE) { pending.clear(); return null; }
        if (t == FocusPolicy.EXIT_UP) { pending.clear(); return null; }
        if (t == FocusPolicy.EXIT_DOWN) { pending.clear(); View dock = self.dockTarget(item); return dock != null ? dock : focused; }
        if (t == FocusPolicy.STAY) return focused;
        View v = findViewByPosition(t);
        if (v != null) { pending.clear(); return IconGrid.focusTarget(v); }
        pending.set(t); scrollToPosition(t);
        return focused;
      }
      @Override public View onFocusSearchFailed(View focused, int dir, RecyclerView.Recycler r, RecyclerView.State s) { return null; }
      @Override public void onLayoutCompleted(RecyclerView.State state) {
        super.onLayoutCompleted(state);
        if (self.pending.pos >= self.apps.size()) self.entry.clear();
        self.entry.onLayout(self.env);
      }
    };
  }

  /** Dock row 1 cell closest to the focused favorite's centre, or null. */
  View dockTarget(View item) {
    ViewGroup row = owner != null ? owner.dockRow1 : act.dockRow1;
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
    int count = lm.getItemCount();
    if (count <= 0 || rv.getWidth() <= 0) return false;
    int[] loc = new int[2]; rv.getLocationOnScreen(loc);
    int col = HomeFavoritesPolicy.nearestColumn(screenX - loc[0] - rv.getPaddingLeft(), rv.getWidth() - rv.getPaddingLeft() - rv.getPaddingRight(), cols);
    int t = HomeFavoritesPolicy.lastRowTarget(count, cols, col);
    entrySource = source;
    return entry.enter(env, t);
  }

  static HomeFavoritesGrid build(final MainActivity a, final List<ApplicationInfo> initial, int cols) {
    final HomeFavoritesGrid g = new HomeFavoritesGrid(a, cols);
    g.apps.addAll(initial);
    final RecyclerView rv = g.rv;
    rv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { g.entry.clear(); g.entrySource = null; }
    });
    rv.setLayoutManager(g.lm); rv.setItemAnimator(null); rv.setClipToPadding(false); rv.setFocusable(false);
    rv.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4));
    g.physics = new IconGrid(a, a.owner(), IconLayout.HOME, cols, rv, g.lm);
    g.physics.home = g; g.physics.reload();
    return g;
  }
}
