package com.android.cts.kitsunebihome;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/** Real display pixels, orientation-normalized, and the existing valid smallest-width range define the flip class.
 * Display.Mode metadata is not authoritative: some flip firmwares report a conflicting mode size.
 */
final class CompactClass {
  static boolean is(int renderedW, int renderedH, int swDp, int ignoredModeW, int ignoredModeH, boolean ignoredModeApi) {
    if (renderedW <= 0 || renderedH <= 0 || swDp <= 0) return false;
    int s = Math.min(renderedW, renderedH), l = Math.max(renderedW, renderedH);
    if (s > 240 || l > 320 || swDp > 320) return false;
    return true;
  }

  static boolean is(Context c) {
    try {
      WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
      Display d = wm.getDefaultDisplay();
      if (d == null) return false;
      DisplayMetrics m = new DisplayMetrics();
      d.getRealMetrics(m);
      int sw = c.getResources().getConfiguration().smallestScreenWidthDp;
      // Do not query Display.Mode: its pixels can disagree with getRealMetrics on a real flip.
      return is(m.widthPixels, m.heightPixels, sw, 0, 0, false);
    } catch (RuntimeException e) { return false; }
  }
}
