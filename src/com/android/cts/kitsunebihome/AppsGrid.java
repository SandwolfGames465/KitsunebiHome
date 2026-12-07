package com.android.cts.kitsunebihome;

import android.content.pm.ApplicationInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;

/** Apps tab grid: real RecyclerView with in-place binding and deterministic D-pad focus. */
final class AppsGrid {
  static View build(final MainActivity a, final List<ApplicationInfo> apps, final int cols) {
    final RecyclerView rv = new RecyclerView(a);
    LauncherProbe.get(a).watchScroll(rv, LauncherProbe.APPS);
    final FocusPolicy.Pending pending = new FocusPolicy.Pending();
    final GridLayoutManager lm = new GridLayoutManager(a, cols) {
      @Override public View onInterceptFocusSearch(View focused, int dir) {
        int d = dir == View.FOCUS_LEFT ? FocusPolicy.LEFT : dir == View.FOCUS_RIGHT ? FocusPolicy.RIGHT
          : dir == View.FOCUS_UP ? FocusPolicy.UP : dir == View.FOCUS_DOWN ? FocusPolicy.DOWN : FocusPolicy.NONE;
        if (d == FocusPolicy.NONE || focused == null) return null;
        View item = findContainingItemView(focused);
        int fp = item == null ? -1 : getPosition(item);
        int base = pending.base(fp);
        int t = FocusPolicy.move(base, getItemCount(), cols, d);
        if (t == FocusPolicy.NONE || t == FocusPolicy.EXIT_UP || t == FocusPolicy.EXIT_DOWN) { pending.clear(); return null; }
        if (t == FocusPolicy.STAY) return focused;
        View v = findViewByPosition(t);
        if (v != null) { pending.clear(); return IconGrid.focusTarget(v); }
        pending.set(t); scrollToPosition(t);
        return focused;
      }
      @Override public View onFocusSearchFailed(View focused, int dir, RecyclerView.Recycler r, RecyclerView.State s) { return null; }
      @Override public void onLayoutCompleted(RecyclerView.State state) {
        super.onLayoutCompleted(state);
        if (!rv.hasFocus()) { pending.clear(); return; }
        if (pending.pos >= 0) {
          View v = findViewByPosition(pending.pos);
          if (pending.resolve(v != null)) { pending.clear(); IconGrid.focusCell(v); }
        }
      }
    };
    rv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { pending.clear(); }
    });
    rv.setLayoutManager(lm); rv.setItemAnimator(null); rv.setClipToPadding(false);
    if (a.flip48()) rv.setPadding(6, 0, 6, 0);
    else rv.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4));
    new IconGrid(a, a.owner(), a.openFolder == null ? IconLayout.APPS : IconLayout.folderKey(a.openFolder), cols, rv, lm);
    return rv;
  }
}
