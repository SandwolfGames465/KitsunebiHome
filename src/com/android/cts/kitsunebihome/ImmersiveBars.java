package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** Launcher only. Hides status and navigation bars while the control hint strip is shown, restores the exact prior state when it hides. */
final class ImmersiveBars {
  static final int FLAGS = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
  private final Activity a;
  /** True while hint strip is shown and immersive is wanted. */
  boolean wanted;
  /** True once bars were actually hidden by us and baseline saved. */
  boolean applied;
  private int baseFlags, baseBehavior;
  private boolean baseDecorFits = true;

  ImmersiveBars(Activity a) { this.a = a; }

  /** Compact and TV-class (including forced vertical) keep the status bar visible in portrait only. Landscape stays fully immersive. */
  static boolean keepStatus(boolean compactOrTv, int orientation) {
    return compactOrTv && orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
  }

  private boolean keepStatus() {
    boolean group;
    try { group = CompactClass.is(a) || DevicePresentation.television(a); } catch (RuntimeException e) { group = false; }
    return keepStatus(group, a.getResources().getConfiguration().orientation);
  }

  /** Called from the one hint visibility source of truth. Idempotent. */
  void set(boolean show) {
    wanted = show;
    if (show) apply(); else restore();
  }

  /** Window focus or resume: put the hide back only when wanted and not already in place, never when touch mode. */
  void reapply() { if (wanted) apply(); }

  private void apply() {
    Window w = a.getWindow(); View d = w.getDecorView();
    if (Build.VERSION.SDK_INT >= 30) {
      WindowInsetsController c = w.getInsetsController();
      if (c == null) return;
      if (!applied) { baseDecorFits = true; baseBehavior = c.getSystemBarsBehavior(); applied = true; }
      // edge-to-edge while hidden so the root's fitsSystemWindows padding follows the real (empty) bar insets
      w.setDecorFitsSystemWindows(false);
      c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
      if (keepStatus()) { c.show(WindowInsets.Type.statusBars()); c.hide(WindowInsets.Type.navigationBars()); }
      else c.hide(WindowInsets.Type.systemBars());
    } else {
      int cur = d.getSystemUiVisibility();
      if (!applied) { baseFlags = cur & FLAGS; applied = true; }
      int target = keepStatus() ? FLAGS & ~(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) : FLAGS;
      if ((cur & FLAGS) != target) d.setSystemUiVisibility((cur & ~FLAGS) | target);
    }
    d.requestApplyInsets();
  }

  private void restore() {
    if (!applied) return;
    Window w = a.getWindow(); View d = w.getDecorView();
    if (Build.VERSION.SDK_INT >= 30) {
      WindowInsetsController c = w.getInsetsController();
      if (c == null) return;
      c.show(WindowInsets.Type.systemBars());
      c.setSystemBarsBehavior(baseBehavior);
      w.setDecorFitsSystemWindows(baseDecorFits);
      applied = false;
    } else { applied = false; d.setSystemUiVisibility((d.getSystemUiVisibility() & ~FLAGS) | baseFlags); }
    d.requestApplyInsets();
  }
}
