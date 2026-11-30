package com.android.cts.kitsunebihome;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Build;
import android.view.*;
import android.widget.*;

/** Launcher-only clock, above wallpaper/content and outside bars and the active dock. */
final class LauncherClock implements ViewTreeObserver.OnGlobalLayoutListener {
  static final String[] LABELS = {"Off", "Top left", "Top right", "Bottom left", "Bottom right"};
  final MainActivity a;
  final FrameLayout host;
  final TextClock clock;
  final int[] origin = new int[2], point = new int[2];
  int corner;
  LauncherClock(MainActivity activity, FrameLayout stage) {
    a = activity; host = stage;
    clock = new TextClock(a); clock.setTextSize(14); clock.setTextColor(0xffeeeeee);
    a.shadow(clock); clock.setSingleLine(true); clock.setPadding(a.dp(2), a.dp(1), a.dp(2), a.dp(1));
    clock.setFocusable(false); clock.setClickable(false); clock.setLongClickable(false);
    // TextClock handles locale, 12/24-hour preference, minute/time/timezone changes.
    host.addView(clock, new FrameLayout.LayoutParams(-2, -2));
    host.getViewTreeObserver().addOnGlobalLayoutListener(this);
    refresh();
  }
  static int valid(int value) { return value >= 0 && value < LABELS.length ? value : 0; }
  void refresh() {
    corner = valid(a.sp.getInt("cornerClock", 0));
    clock.setVisibility(corner == 0 ? View.GONE : View.VISIBLE);
    place();
  }
  void detach() {
    if (host.getViewTreeObserver().isAlive()) host.getViewTreeObserver().removeOnGlobalLayoutListener(this);
    host.removeView(clock);
  }
  @Override public void onGlobalLayout() { place(); }
  void place() {
    if (corner == 0 || host.getHeight() <= 0) return;
    int left = a.root.getPaddingLeft(), top = a.root.getPaddingTop();
    int right = a.root.getPaddingRight(), bottom = a.root.getPaddingBottom();
    if (Build.VERSION.SDK_INT >= 23) {
      WindowInsets insets = host.getRootWindowInsets();
      if (insets != null) {
        left = Math.max(left, insets.getSystemWindowInsetLeft());
        top = Math.max(top, insets.getSystemWindowInsetTop());
        right = Math.max(right, insets.getSystemWindowInsetRight());
        bottom = Math.max(bottom, insets.getSystemWindowInsetBottom());
        if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
          DisplayCutout cutout = insets.getDisplayCutout();
          left = Math.max(left, cutout.getSafeInsetLeft()); top = Math.max(top, cutout.getSafeInsetTop());
          right = Math.max(right, cutout.getSafeInsetRight()); bottom = Math.max(bottom, cutout.getSafeInsetBottom());
        }
      }
    }
    host.getLocationInWindow(origin);
    if (corner >= 3) {
      bottom = avoid(a.dockAvoidance, bottom);
      bottom = avoid(a.hint, bottom);
    }
    int gap = a.dp(8);
    int gravity = (corner <= 2 ? Gravity.TOP : Gravity.BOTTOM)
        | (corner == 1 || corner == 3 ? Gravity.LEFT : Gravity.RIGHT);
    FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) clock.getLayoutParams();
    left += gap; top += gap; right += gap; bottom += gap;
    if (p.gravity == gravity && p.leftMargin == left && p.topMargin == top
        && p.rightMargin == right && p.bottomMargin == bottom) return;
    p.gravity = gravity; p.leftMargin = left; p.topMargin = top; p.rightMargin = right; p.bottomMargin = bottom;
    clock.setLayoutParams(p);
  }
  int avoid(View obstacle, int bottom) {
    if (obstacle == null || !obstacle.isShown() || obstacle.getHeight() <= 0 || !obstacle.isAttachedToWindow()) return bottom;
    obstacle.getLocationInWindow(point);
    return Math.max(bottom, host.getHeight() - (point[1] - origin[1]));
  }
  static void menu(final MainActivity a) {
    int selected = valid(a.sp.getInt("cornerClock", 0));
    new AlertDialog.Builder(a).setTitle("Corner clock").setSingleChoiceItems(LABELS, selected,
      new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
        a.sp.edit().putInt("cornerClock", which).apply();
        if (a.cornerClock != null) a.cornerClock.refresh();
        d.dismiss();
      }}).setNegativeButton("Cancel", null).show();
  }
}
