package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/**
 * Actual 240x320 phone class (flip phones). Rendered pixels (orientation-normalized) must be at most 240x320 AND
 * smallestScreenWidthDp at most 320. API 23+ also requires the default display's physical mode to be at most 240x320,
 * which rejects a high-resolution panel running a wm-size override. API 21/22 have no mode, so they use rendered
 * metrics plus smallest width only; that is the documented limitation.
 */
final class CompactClass {
  static boolean is(int renderedW, int renderedH, int swDp, int modeW, int modeH, boolean modeApi) {
    if (renderedW <= 0 || renderedH <= 0 || swDp <= 0) return false;
    int s = Math.min(renderedW, renderedH), l = Math.max(renderedW, renderedH);
    if (s > 240 || l > 320 || swDp > 320) return false;
    if (!modeApi) return true;
    if (modeW <= 0 || modeH <= 0) return false;
    return Math.min(modeW, modeH) <= 240 && Math.max(modeW, modeH) <= 320;
  }

  static boolean is(Context c) {
    try {
      WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
      Display d = wm.getDefaultDisplay();
      if (d == null) return false;
      DisplayMetrics m = new DisplayMetrics();
      d.getRealMetrics(m);
      int sw = c.getResources().getConfiguration().smallestScreenWidthDp;
      int mw = 0, mh = 0;
      boolean modeApi = Build.VERSION.SDK_INT >= 23;
      if (modeApi) {
        Display.Mode mode = d.getMode();
        if (mode == null) return false;
        mw = mode.getPhysicalWidth(); mh = mode.getPhysicalHeight();
      }
      return is(m.widthPixels, m.heightPixels, sw, mw, mh, modeApi);
    } catch (RuntimeException e) { return false; }
  }
}
