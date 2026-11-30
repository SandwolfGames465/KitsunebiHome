package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** Launcher only. Hides status and navigation bars while the control hint strip is shown, restores the exact prior state when it hides. */
final class ImmersiveBars {
  static final int FLAGS = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
  private final Activity a;
  /** True while hint strip is shown and immersive is wanted. */
  boolean wanted;
  /** True once bars were actually hidden by us and baseline saved. */
  boolean applied;
  private int baseFlags, baseBehavior;

  ImmersiveBars(Activity a) { this.a = a; }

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
      if (!applied) { baseBehavior = c.getSystemBarsBehavior(); applied = true; }
      c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
      c.hide(WindowInsets.Type.systemBars());
    } else {
      int cur = d.getSystemUiVisibility();
      if (!applied) { baseFlags = cur & FLAGS; applied = true; }
      if ((cur & FLAGS) != FLAGS) d.setSystemUiVisibility(cur | FLAGS);
    }
  }

  private void restore() {
    if (!applied) return;
    Window w = a.getWindow(); View d = w.getDecorView();
    if (Build.VERSION.SDK_INT >= 30) {
      WindowInsetsController c = w.getInsetsController();
      if (c == null) return;
      c.show(WindowInsets.Type.systemBars());
      c.setSystemBarsBehavior(baseBehavior);
      applied = false;
    } else { applied = false; d.setSystemUiVisibility((d.getSystemUiVisibility() & ~FLAGS) | baseFlags); }
  }
}
