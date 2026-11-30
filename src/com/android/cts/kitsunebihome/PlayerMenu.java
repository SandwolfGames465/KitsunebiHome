package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Small receiver-style mini menu and Signal Info panel, matching the orange-framed OSD. Plain colours, no blur.
 *  Rows are touch-selectable, long lists scroll inside a bounded box, and a row can be disabled (grey, not selectable). */
final class PlayerMenu {
  interface Listener { void onRow(int index); }
  /** ScrollView that really enforces a max width and height (wrap_content otherwise grows past the screen) and keeps the selected row visible. */
  static final class Bounded extends ScrollView {
    int maxW, maxH; View selected;
    Bounded(android.content.Context c) { super(c); }
    @Override protected void onMeasure(int w, int h) {
      super.onMeasure(clamp(w, maxW), clamp(h, maxH));
    }
    private static int clamp(int spec, int max) {
      int mode = MeasureSpec.getMode(spec), size = MeasureSpec.getSize(spec);
      if (max <= 0) return spec;
      if (mode == MeasureSpec.UNSPECIFIED) return MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST);
      return MeasureSpec.makeMeasureSpec(Math.min(size, max), mode == MeasureSpec.EXACTLY ? MeasureSpec.AT_MOST : mode);
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
      super.onLayout(c, l, t, r, b);
      View s = selected;
      if (s == null || s.getParent() == null) return;
      int viewport = getHeight() - getPaddingTop() - getPaddingBottom();
      if (s.getTop() < getScrollY()) scrollTo(0, s.getTop());
      else if (s.getBottom() > getScrollY() + viewport) scrollTo(0, s.getBottom() - viewport);
    }
  }
  final Bounded view;
  private final LinearLayout list;
  private final Activity activity;
  private String[] labels = new String[0], values = new String[0];
  private boolean[] disabled = new boolean[0];
  private String[] descriptions = new String[0];
  private int sel;
  private boolean signal;
  private Listener listener;
  PlayerMenu(Activity a, FrameLayout root) {
    activity = a;
    list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
    view = new Bounded(a); view.addView(list, new FrameLayout.LayoutParams(-2, -2));
    GradientDrawable bg = new GradientDrawable(); bg.setColor(0xf0101c2b); bg.setStroke(dp(2), Accent.get());
    view.setBackground(bg); view.setPadding(dp(6), dp(6), dp(6), dp(6));
    view.setVisibility(View.GONE); view.setFocusable(false); view.setVerticalScrollBarEnabled(false);
    DisplayMetrics dm = a.getResources().getDisplayMetrics();
    int maxH = Math.max(dp(120), Math.min(dm.heightPixels - dp(32), Math.round(dm.heightPixels * 0.8f)));
    int maxW = Math.max(dp(160), Math.min(dm.widthPixels - dp(32), Math.round(dm.widthPixels * 0.6f)));
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL);
    lp.rightMargin = dp(16); root.addView(view, lp);
    maxHeightPx = maxH; maxWidthPx = maxW; view.maxH = maxH; view.maxW = maxW;
  }
  final int maxHeightPx, maxWidthPx;
  void setListener(Listener l) { listener = l; }
  boolean open() { return view.getVisibility() == View.VISIBLE; }
  boolean signalOpen() { return open() && signal; }
  int selected() { return sel; }
  int rowCount() { return signal ? 0 : labels.length; }
  boolean rowEnabled(int i) { return i >= 0 && i < labels.length && !(i < disabled.length && disabled[i]); }
  TextView rowView(int i) { return i >= 0 && i < list.getChildCount() ? (TextView) list.getChildAt(i) : null; }
  void show(String[] l, String[] v, int selected) { show(l, v, null, null, selected); }
  void show(String[] l, String[] v, boolean[] off, String[] desc, int selected) {
    signal = false; labels = l; values = v; disabled = off == null ? new boolean[l.length] : off; descriptions = desc == null ? new String[l.length] : desc;
    sel = Math.max(0, Math.min(selected, l.length - 1)); render(); view.bringToFront(); view.setVisibility(View.VISIBLE);
  }
  void move(int d) {
    if (signal || labels.length == 0) return;
    int n = labels.length, s = sel;
    for (int k = 0; k < n; k++) { s = (s + d + n) % n; if (rowEnabled(s)) { sel = s; break; } }
    render();
  }
  void showSignal(String[] lines) {
    signal = true; list.removeAllViews(); view.selected = null;
    list.addView(row("Signal Info", false, true, false, -1));
    for (String s : lines) list.addView(row(s, false, false, false, -1));
    view.bringToFront(); view.setVisibility(View.VISIBLE);
  }
  void updateSignal(String[] lines) { if (signalOpen()) showSignal(lines); }
  void hide() { view.setVisibility(View.GONE); list.removeAllViews(); signal = false; }
  private void render() {
    list.removeAllViews(); view.selected = null;
    for (int i = 0; i < labels.length; i++) {
      String t = labels[i] + (values != null && i < values.length && values[i] != null && !values[i].isEmpty() ? "   " + values[i] : "");
      boolean off = i < disabled.length && disabled[i];
      TextView r = row(t, i == sel && !off, false, off, i);
      if (i < descriptions.length && descriptions[i] != null) r.setContentDescription(descriptions[i]);
      list.addView(r);
      if (i == sel) view.selected = r;
    }
    view.requestLayout();
  }
  private TextView row(String t, boolean on, boolean title, boolean off, final int index) {
    TextView v = new TextView(activity); v.setText(t); v.setSingleLine(); v.setTextSize(15);
    v.setEllipsize(android.text.TextUtils.TruncateAt.END); v.setMaxWidth(maxWidthPx);
    v.setTextColor(on ? 0xff101c2b : off ? 0xff7a8594 : title ? 0xffffb54a : 0xffffffff);
    v.setTypeface(Typeface.DEFAULT, on || title ? Typeface.BOLD : Typeface.NORMAL);
    if (!on && !off) v.setShadowLayer(2, 1, 1, 0xff000000);
    v.setPadding(dp(14), dp(8), dp(14), dp(8));
    if (on) v.setBackgroundColor(0xffffa329);
    if (index >= 0) {
      v.setEnabled(!off);
      if (!off) { v.setClickable(true); v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { sel = index; if (listener != null) listener.onRow(index); } }); }
    }
    return v;
  }
  private int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }
}
