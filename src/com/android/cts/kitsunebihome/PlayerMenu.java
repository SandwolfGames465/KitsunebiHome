package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small receiver-style mini menu and Signal Info panel, matching the orange-framed OSD. Plain colours, no blur. */
final class PlayerMenu {
  final LinearLayout view;
  private final Activity activity;
  private String[] labels = new String[0], values = new String[0];
  private int sel;
  private boolean signal;
  PlayerMenu(Activity a, FrameLayout root) {
    activity = a;
    view = new LinearLayout(a); view.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable bg = new GradientDrawable(); bg.setColor(0xf0101c2b); bg.setStroke(dp(2), 0xffff9900);
    view.setBackground(bg); view.setPadding(dp(6), dp(6), dp(6), dp(6));
    view.setVisibility(View.GONE); view.setFocusable(false);
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL);
    lp.rightMargin = dp(16); root.addView(view, lp);
  }
  boolean open() { return view.getVisibility() == View.VISIBLE; }
  boolean signalOpen() { return open() && signal; }
  int selected() { return sel; }
  void show(String[] l, String[] v, int selected) {
    signal = false; labels = l; values = v; sel = Math.max(0, Math.min(selected, l.length - 1)); render(); view.bringToFront(); view.setVisibility(View.VISIBLE);
  }
  void move(int d) { if (signal || labels.length == 0) return; sel = (sel + d + labels.length) % labels.length; render(); }
  void showSignal(String[] lines) {
    signal = true; view.removeAllViews();
    view.addView(row("Signal Info", false, true));
    for (String s : lines) view.addView(row(s, false, false));
    view.bringToFront(); view.setVisibility(View.VISIBLE);
  }
  void updateSignal(String[] lines) {
    if (!signalOpen()) return;
    showSignal(lines);
  }
  void hide() { view.setVisibility(View.GONE); view.removeAllViews(); signal = false; }
  private void render() {
    view.removeAllViews();
    for (int i = 0; i < labels.length; i++) {
      String t = labels[i] + (values != null && i < values.length && values[i] != null && !values[i].isEmpty() ? "   " + values[i] : "");
      view.addView(row(t, i == sel, false));
    }
  }
  private TextView row(String t, boolean on, boolean title) {
    TextView v = new TextView(activity); v.setText(t); v.setSingleLine(); v.setTextSize(15);
    v.setTextColor(on ? 0xff101c2b : title ? 0xffffb54a : 0xffffffff);
    v.setTypeface(Typeface.DEFAULT, on || title ? Typeface.BOLD : Typeface.NORMAL);
    if (!on) v.setShadowLayer(2, 1, 1, 0xff000000);
    v.setPadding(dp(14), dp(8), dp(14), dp(8));
    if (on) v.setBackgroundColor(0xffffa329);
    return v;
  }
  private int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }
}
