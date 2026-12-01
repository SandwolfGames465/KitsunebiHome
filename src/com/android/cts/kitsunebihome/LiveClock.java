package com.android.cts.kitsunebihome;

import android.app.Activity;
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
  final TextView clock;
  int corner;
  boolean fontLoaded, started;
  ClockEvents events;
  final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
  final Runnable tick=new Runnable(){public void run(){updateTime();}};
  void updateTime(){
    PerformanceReport.note(PerformanceProcess.CLOCK);
    handler.removeCallbacks(tick);
    if(!started || corner==0 || clock.getVisibility()!=View.VISIBLE || !VisibleWork.interactive(a))return;
    clock.setText(ClockFormat.time(a,System.currentTimeMillis()));
    handler.postDelayed(tick,ClockFormat.delay(a,System.currentTimeMillis()));
  }
  void start(){
    started=true;
    if(events==null){events=new ClockEvents(a,new Runnable(){public void run(){refresh(); if(a instanceof PlayerActivity){PlayerActivity p=(PlayerActivity)a;if(p.banner!=null && p.banner.view.getVisibility()==View.VISIBLE)p.updateBanner();}}});events.start();}
    refresh();
  }
  void stop(){started=false;handler.removeCallbacks(tick);if(events!=null){events.stop();events=null;}}

  LiveClock(Activity activity, FrameLayout stage) {
    a = activity; host = stage;
    clock = new TextView(a);
    clock.setTextSize(16); clock.setTextColor(0xe6ffffff);
    clock.setShadowLayer(1f, 1f, 1f, 0xe6000000);

    clock.setSingleLine(true); clock.setIncludeFontPadding(false);
    clock.setPadding(dp(2), dp(2), dp(2), dp(2));
    clock.setFocusable(false); clock.setClickable(false); clock.setLongClickable(false);
    // Shared formatting and lifecycle-owned timer, no focus or key handling.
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
    place(); updateTime();
  }
  void detach() {
    stop();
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
  static void menu(final Context a) {
    new OsdDialog.Builder(a).setTitle("Live TV corner clock").setSingleChoiceItems(LABELS, corner(a),
      new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
        a.getSharedPreferences("k", 0).edit().putInt(PREF, valid(which)).apply();
        PlayerActivity player = PlayerActivity.current;
        if (player != null && player.cornerClock != null) player.cornerClock.refresh();
        d.dismiss(); LauncherSync.changed(a);
      }}).setNegativeButton("Cancel", null).show();
  }
}
