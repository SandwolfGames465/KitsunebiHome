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
        if (v != null) { pending.clear(); return v; }
        pending.set(t); scrollToPosition(t);
        return focused;
      }
      @Override public View onFocusSearchFailed(View focused, int dir, RecyclerView.Recycler r, RecyclerView.State s) { return null; }
      @Override public void onLayoutCompleted(RecyclerView.State state) {
        super.onLayoutCompleted(state);
        if (!rv.hasFocus()) { pending.clear(); return; }
        if (pending.pos >= 0) {
          View v = findViewByPosition(pending.pos);
          if (pending.resolve(v != null)) { pending.clear(); v.requestFocus(); }
        }
      }
    };
    rv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { pending.clear(); }
    });
    rv.setLayoutManager(lm); rv.setItemAnimator(null); rv.setClipToPadding(false);
    rv.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4));
    final Map<String, Long> ids = new HashMap<String, Long>();
    for (ApplicationInfo ai : apps) if (!ids.containsKey(ai.packageName)) ids.put(ai.packageName, (long) ids.size() + 1);
    final class VH extends RecyclerView.ViewHolder {
      ApplicationInfo app; final ImageView icon; final TextView label;
      VH(View c) { super(c); LinearLayout l = (LinearLayout) c; icon = (ImageView) l.getChildAt(0); label = (TextView) l.getChildAt(1); }
    }
    RecyclerView.Adapter<VH> ad = new RecyclerView.Adapter<VH>() {
      public int getItemCount() { return apps.size(); }
      public long getItemId(int i) { return ids.get(apps.get(i).packageName); }
      public VH onCreateViewHolder(ViewGroup p, int t) {
        View c = a.cell(apps.get(0), 0, false);
        c.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        final VH h = new VH(c);
        c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (h.app != null) a.launch(h.app.packageName); }});
        c.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { if (h.app != null) a.itemMenu(h.app); return true; }});
        return h;
      }
      public void onBindViewHolder(VH h, int i) {
        ApplicationInfo ai = apps.get(i);
        if (h.app == ai) return;
        h.app = ai;
        h.icon.setImageDrawable(ai.loadIcon(a.getPackageManager()));
        h.label.setText(ai.loadLabel(a.getPackageManager()));
      }
    };
    ad.setHasStableIds(true);
    rv.setAdapter(ad);
    return rv;
  }
}
