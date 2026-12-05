package com.android.cts.kitsunebihome;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/** Screen aspect chooses a row count; the grid's own inset/chrome-reduced viewport chooses row pixels. */
final class PhoneGridRows {
  static int count(int width, int height) {
    if (width <= 0 || height <= width) return 0;
    if (100L * height < 189L * width) return 4;
    return 100L * height < 208L * width ? 5 : 6;
  }
  static int from(MainActivity a) {
    if (a.land || a.compact() || a.tablet != null || DevicePresentation.television(a)) return 0;
    WindowManager wm = (WindowManager) a.getSystemService(Context.WINDOW_SERVICE);
    Display display = wm == null ? null : wm.getDefaultDisplay();
    if (display == null) return 0;
    DisplayMetrics screen = new DisplayMetrics(); display.getRealMetrics(screen);
    return count(screen.widthPixels, screen.heightPixels);
  }
  private PhoneGridRows() {}
}
