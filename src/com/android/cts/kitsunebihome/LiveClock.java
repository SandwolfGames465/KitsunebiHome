package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Build;
import android.view.*;
import android.widget.*;

/** Noninteractive broadcast-style clock, attached only to the Live TV video root. */
final class LiveClock implements ViewTreeObserver.OnGlobalLayoutListener {
  static final String[] LABELS = {"Off", "Top left", "Top right", "Bottom left", "Bottom right"};
  static final String PREF = "liveCornerClock";
  final Activity a;
  final FrameLayout host;
  final TextClock clock;
  int corner;
  boolean fontLoaded;
  LiveClock(Activity activity, FrameLayout stage) {
    a = activity; host = stage;
    clock = new TextClock(a);
    clock.setTextSize(16); clock.setTextColor(0xe6ffffff);
    clock.setShadowLayer(1f, 1f, 1f, 0xe6000000);
    clock.setFormat12Hour("H:mm"); clock.setFormat24Hour("H:mm");
    clock.setSingleLine(true); clock.setIncludeFontPadding(false);
    clock.setPadding(dp(2), dp(2), dp(2), dp(2));
    clock.setFocusable(false); clock.setClickable(false); clock.setLongClickable(false);
    // TextClock handles minute/time/timezone changes and stops ticking when hidden.
    host.addView(clock, new FrameLayout.LayoutParams(-2, -2));
    host.getViewTreeObserver().addOnGlobalLayoutListener(this);
    refresh();
  }
  int dp(int n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
  static int valid(int value) { return value >= 0 && value < LABELS.length ? value : 0; }
  static int corner(Context c) {
    // Deliberately do not inherit the old, incorrectly placed launcher preference.
    return valid(c.getSharedPreferences("k", 0).getInt(PREF, 0));
  }
  void refresh() {
    corner = corner(a);
    if (corner != 0 && !fontLoaded) {
      try { clock.setTypeface(Typeface.createFromAsset(a.getAssets(), "fonts/PressStart2P-Regular.ttf")); }
      catch (RuntimeException missingFont) { /* Retain platform font rather than interrupt TV. */ }
      fontLoaded = true;
    }
    clock.setVisibility(corner == 0 ? View.GONE : View.VISIBLE);
    place();
  }
  void detach() {
    if (host.getViewTreeObserver().isAlive()) host.getViewTreeObserver().removeOnGlobalLayoutListener(this);
    host.removeView(clock);
  }
  @Override public void onGlobalLayout() { place(); }
  void place() {
    if (corner == 0 || host.getHeight() <= 0 || host.getWidth() <= 0) return;
    int left = 0, top = 0, right = 0, bottom = 0;
    if (Build.VERSION.SDK_INT >= 23) {
      WindowInsets insets = host.getRootWindowInsets();
      if (insets != null) {
        left = insets.getSystemWindowInsetLeft(); top = insets.getSystemWindowInsetTop();
        right = insets.getSystemWindowInsetRight(); bottom = insets.getSystemWindowInsetBottom();
        if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
          DisplayCutout cutout = insets.getDisplayCutout();
          left = Math.max(left, cutout.getSafeInsetLeft()); top = Math.max(top, cutout.getSafeInsetTop());
          right = Math.max(right, cutout.getSafeInsetRight()); bottom = Math.max(bottom, cutout.getSafeInsetBottom());
        }
      }
    }
    // Modest broadcast safe area, also protects against TV overscan.
    int xgap = Math.max(dp(16), Math.round(host.getWidth() * .035f));
    int ygap = Math.max(dp(12), Math.round(host.getHeight() * .035f));
    left += xgap; right += xgap; top += ygap; bottom += ygap;
    int gravity = (corner <= 2 ? Gravity.TOP : Gravity.BOTTOM)
        | (corner == 1 || corner == 3 ? Gravity.LEFT : Gravity.RIGHT);
    FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) clock.getLayoutParams();
    if (p.gravity == gravity && p.leftMargin == left && p.topMargin == top
        && p.rightMargin == right && p.bottomMargin == bottom) return;
    p.gravity = gravity; p.leftMargin = left; p.topMargin = top; p.rightMargin = right; p.bottomMargin = bottom;
    clock.setLayoutParams(p);
  }
  static void menu(final Activity a) {
    new AlertDialog.Builder(a).setTitle("Live TV corner clock").setSingleChoiceItems(LABELS, corner(a),
      new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
        a.getSharedPreferences("k", 0).edit().putInt(PREF, valid(which)).apply();
        PlayerActivity player = PlayerActivity.current;
        if (player != null && player.cornerClock != null) player.cornerClock.refresh();
        d.dismiss();
      }}).setNegativeButton("Cancel", null).show();
  }
}
