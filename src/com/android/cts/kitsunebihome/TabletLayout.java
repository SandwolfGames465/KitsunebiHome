package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/**
 * Runtime tablet opt-in. TV first, then smallestScreenWidthDp base (sw700+ always HD10),
 * then an optional corroborated physical ceiling below sw700. Logical density is never a shortcut.
 */
final class TabletLayout {
  static final int NONE = 0, FIRE7 = 1, HD8 = 2, HD10 = 3;

  /** One display reading. modeW/modeH are 0 when no Display.Mode cross-check exists (API 21/22). */
  static final class Sample {
    final int displayId, modeId, rotation, density, realW, realH, modeW, modeH;
    final float xdpi, ydpi;
    Sample(int displayId, int modeId, int rotation, int density, int realW, int realH, int modeW, int modeH, float xdpi, float ydpi) {
      this.displayId = displayId; this.modeId = modeId; this.rotation = rotation; this.density = density;
      this.realW = realW; this.realH = realH; this.modeW = modeW; this.modeH = modeH; this.xdpi = xdpi; this.ydpi = ydpi;
    }
    boolean landscape() { return realW > realH; }
  }

  /** Remembers earlier samples per display and mode to catch rotation disagreement and density echoing. */
  static final class Tracker {
    private final java.util.HashMap<Long, Sample> byOrientation = new java.util.HashMap<>();
    private final java.util.HashMap<Long, Sample> byDensity = new java.util.HashMap<>();
    private final java.util.HashSet<Long> echoing = new java.util.HashSet<>();
    private static long key(Sample s) { return ((long) s.displayId << 32) ^ (s.modeId & 0xffffffffL); }
    private static long key(Sample s, boolean land) { return key(s) * 2 + (land ? 1 : 0); }
    /** Records the sample and returns false when history shows its physical metrics cannot be trusted. */
    synchronized boolean record(Sample s) {
      long k = key(s);
      boolean ok = !echoing.contains(k);
      Sample prev = byDensity.get(k);
      if (prev != null && prev.density != s.density) {
        float d = (float) s.density / prev.density;
        if (near(s.xdpi / prev.xdpi, d, 0.02f) && near(s.ydpi / prev.ydpi, d, 0.02f)) { echoing.add(k); ok = false; }
      }
      byDensity.put(k, s);
      Sample other = byOrientation.get(key(s, !s.landscape()));
      if (other != null && other.density == s.density && !comparable(s, other)) ok = false;
      byOrientation.put(key(s, s.landscape()), s);
      return ok;
    }
    synchronized void clear() { byOrientation.clear(); byDensity.clear(); echoing.clear(); }
  }
  static final Tracker TRACKER = new Tracker();

  private static boolean near(float a, float b, float tol) { return Math.abs(a - b) <= tol * Math.max(Math.abs(b), 1e-6f); }
  private static float[] axes(Sample s) { // sorted physical inch lengths, short then long
    float x = s.realW / s.xdpi, y = s.realH / s.ydpi;
    return x < y ? new float[] {x, y} : new float[] {y, x};
  }
  static boolean comparable(Sample a, Sample b) {
    float[] p = axes(a), q = axes(b);
    return near(p[0], q[0], 0.05f) && near(p[1], q[1], 0.05f)
        && near((float) Math.hypot(p[0], p[1]), (float) Math.hypot(q[0], q[1]), 0.05f);
  }

  static int base(int sw) { return sw < 476 ? NONE : sw < 600 ? FIRE7 : sw < 700 ? HD8 : HD10; }
  static int ceiling(float inches) { return inches < 6.5f ? NONE : inches < 7.5f ? FIRE7 : inches < 9f ? HD8 : HD10; }

  /** Diagonal in inches when the sample is credible for this configuration, else -1. */
  static float inches(Sample s, int sw, boolean modeApi) {
    if (s == null || s.density <= 0 || s.realW <= 0 || s.realH <= 0) return -1;
    if (!(s.xdpi >= 60 && s.xdpi <= 1000 && s.ydpi >= 60 && s.ydpi <= 1000)) return -1; // also rejects NaN
    float ratio = Math.max(s.xdpi, s.ydpi) / Math.min(s.xdpi, s.ydpi);
    if (ratio > 1.20f) return -1;
    float fullShortDp = Math.min(s.realW, s.realH) * 160f / s.density;
    if (sw > fullShortDp + Math.max(8f, fullShortDp * 0.02f)) return -1;
    if (modeApi) {
      if (s.modeW <= 0 || s.modeH <= 0 || s.modeW != s.realW || s.modeH != s.realH) return -1;
    }
    float[] a = axes(s);
    float diagonal = (float) Math.hypot(a[0], a[1]);
    return diagonal >= 3f && diagonal <= 24f ? diagonal : -1;
  }

  /** Pure classification. sample may be null; tracker may be null (no history checks). */
  static int profile(int sw, boolean tv, Sample sample, boolean modeApi, Tracker tracker) {
    if (tv) return NONE;
    int base = base(sw);
    if (base == NONE || base == HD10 && sw >= 700) return base;
    boolean trusted = sample != null && (tracker == null || tracker.record(sample));
    float inches = trusted ? inches(sample, sw, modeApi) : -1;
    return inches < 0 ? base : Math.min(base, ceiling(inches));
  }
  static int profile(int sw, boolean tv) { return profile(sw, tv, null, false, null); }

  static Sample sample(Context context, int density) {
    try {
      WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
      Display d = wm.getDefaultDisplay();
      if (d == null) return null;
      DisplayMetrics m = new DisplayMetrics();
      d.getRealMetrics(m);
      int modeId = 0, mw = 0, mh = 0;
      if (Build.VERSION.SDK_INT >= 23) {
        Display.Mode mode = d.getMode();
        if (mode == null) return null;
        modeId = mode.getModeId();
        boolean swap = d.getRotation() == 1 || d.getRotation() == 3;
        mw = swap ? mode.getPhysicalHeight() : mode.getPhysicalWidth();
        mh = swap ? mode.getPhysicalWidth() : mode.getPhysicalHeight();
      } else if (d.getDisplayId() != Display.DEFAULT_DISPLAY) return null;
      return new Sample(d.getDisplayId(), modeId, d.getRotation(), density, m.widthPixels, m.heightPixels, mw, mh, m.xdpi, m.ydpi);
    } catch (RuntimeException e) { return null; }
  }

  static TabletLayout from(Context context) {
    Configuration c = context.getResources().getConfiguration();
    boolean tv = (c.uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        || context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION);
    int sw = c.smallestScreenWidthDp;
    int profile = tv || base(sw) == NONE || sw >= 700 ? profile(sw, tv)
        : profile(sw, false, sample(context, c.densityDpi), Build.VERSION.SDK_INT >= 23, TRACKER);
    return profile == NONE ? null : new TabletLayout(context.getResources(), profile);
  }
  final int profile, columns, icon, row, search, tabHorizontal, tabVertical;
  final float label, tabText;
  private TabletLayout(Resources r, int p) {
    profile = p;
    columns = r.getInteger(R.integer.tablet_columns);
    boolean low = p == FIRE7;
    icon = r.getDimensionPixelSize(low ? R.dimen.tablet_low_icon : R.dimen.tablet_icon);
    row = r.getDimensionPixelSize(low ? R.dimen.tablet_low_row : R.dimen.tablet_row);
    label = r.getDimension(low ? R.dimen.tablet_low_label : R.dimen.tablet_label);
    search = r.getDimensionPixelSize(low ? R.dimen.tablet_low_search : R.dimen.tablet_search);
    tabText = r.getDimension(low ? R.dimen.tablet_low_tab_text : R.dimen.tablet_tab_text);
    tabHorizontal = r.getDimensionPixelSize(R.dimen.tablet_tab_horizontal);
    tabVertical = r.getDimensionPixelSize(R.dimen.tablet_tab_vertical);
  }
}
