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

  /**
   * One display reading. realW/realH are the current (rotated) metrics. modeW/modeH, xdpi and ydpi are as
   * Android reports them for the natural (rotation 0) panel: AOSP keeps physicalXDpi/YDpi and Display.Mode sizes
   * unrotated while logical width/height rotate. modeW/modeH are 0 when no Display.Mode cross-check exists (API 21/22).
   */
  static final class Sample {
    final int displayId, modeId, rotation, density, realW, realH, modeW, modeH;
    final float xdpi, ydpi;
    Sample(int displayId, int modeId, int rotation, int density, int realW, int realH, int modeW, int modeH, float xdpi, float ydpi) {
      this.displayId = displayId; this.modeId = modeId; this.rotation = rotation; this.density = density;
      this.realW = realW; this.realH = realH; this.modeW = modeW; this.modeH = modeH; this.xdpi = xdpi; this.ydpi = ydpi;
    }
    private boolean turned() { return (rotation & 1) == 1; }
    int naturalW() { return turned() ? realH : realW; }
    int naturalH() { return turned() ? realW : realH; }
    /** Panel inch lengths along the natural x and y axes. */
    float inchesX() { return naturalW() / xdpi; }
    float inchesY() { return naturalH() / ydpi; }
    boolean sameReading(Sample o) {
      return o != null && displayId == o.displayId && modeId == o.modeId && rotation == o.rotation && density == o.density
          && realW == o.realW && realH == o.realH && modeW == o.modeW && modeH == o.modeH
          && Float.compare(xdpi, o.xdpi) == 0 && Float.compare(ydpi, o.ydpi) == 0;
    }
    String historyKey() { return displayId + ":" + modeId + ":" + modeW + "x" + modeH + ":" + naturalW() + "x" + naturalH(); }
  }

  /**
   * Remembers credible samples per display, mode and natural geometry. Only credible samples are recorded, so an
   * invalid reading never poisons later ones. A proven bad physical mode stays distrusted.
   */
  static final class Tracker {
    private final java.util.HashMap<String, Sample> last = new java.util.HashMap<>();
    private final java.util.HashSet<String> bad = new java.util.HashSet<>();
    /** Records a credible sample; false when history proves its physical metrics cannot be trusted. */
    synchronized boolean record(Sample s) {
      String k = s.historyKey();
      if (bad.contains(k)) return false;
      Sample prev = last.get(k);
      if (prev != null) {
        if (prev.density != s.density) {
          float d = (float) s.density / prev.density;
          if (near(s.xdpi / prev.xdpi, d, 0.02f) && near(s.ydpi / prev.ydpi, d, 0.02f)) { bad.add(k); return false; }
        } else if (!comparable(s, prev)) { bad.add(k); return false; }
      }
      last.put(k, s);
      return true;
    }
    synchronized void clear() { last.clear(); bad.clear(); }
  }
  static final Tracker TRACKER = new Tracker();

  private static boolean near(float a, float b, float tol) { return Math.abs(a - b) <= tol * Math.max(Math.abs(b), 1e-6f); }
  /** Same natural axes, within 5% per axis and diagonal. */
  static boolean comparable(Sample a, Sample b) {
    return near(a.inchesX(), b.inchesX(), 0.05f) && near(a.inchesY(), b.inchesY(), 0.05f)
        && near((float) Math.hypot(a.inchesX(), a.inchesY()), (float) Math.hypot(b.inchesX(), b.inchesY()), 0.05f);
  }

  static int base(int sw) { return sw < 476 ? NONE : sw < 600 ? FIRE7 : sw < 700 ? HD8 : HD10; }
  static int ceiling(float inches) { return inches < 6.5f ? NONE : inches < 7.5f ? FIRE7 : inches < 9f ? HD8 : HD10; }

  /**
   * Diagonal in inches when the sample is credible for this configuration, else -1. API 23+ requires the active
   * Display.Mode to equal the natural real size. API 21/22 have no mode, so the app must also span (nearly) the full
   * short side; that is a conservative fullscreen heuristic, not a panel guarantee.
   */
  static float inches(Sample s, int sw, boolean modeApi) {
    if (s == null || s.density <= 0 || s.realW <= 0 || s.realH <= 0) return -1;
    if (!(s.xdpi >= 60 && s.xdpi <= 1000 && s.ydpi >= 60 && s.ydpi <= 1000)) return -1; // also rejects NaN
    if (Math.max(s.xdpi, s.ydpi) / Math.min(s.xdpi, s.ydpi) > 1.20f) return -1;
    float fullShortDp = Math.min(s.realW, s.realH) * 160f / s.density;
    if (sw > fullShortDp + Math.max(8f, fullShortDp * 0.02f)) return -1;
    if (modeApi) {
      if (s.modeW <= 0 || s.modeH <= 0 || s.modeW != s.naturalW() || s.modeH != s.naturalH()) return -1;
    } else if (sw < fullShortDp * 0.90f) return -1;
    float diagonal = (float) Math.hypot(s.inchesX(), s.inchesY());
    return diagonal >= 3f && diagonal <= 24f ? diagonal : -1;
  }

  /** Pure classification. sample may be null; tracker may be null (no history checks). */
  static int profile(int sw, boolean tv, Sample sample, boolean modeApi, Tracker tracker) {
    if (tv) return NONE;
    int base = base(sw);
    if (base == NONE || sw >= 700) return base;
    float inches = inches(sample, sw, modeApi);
    if (inches >= 0 && tracker != null && !tracker.record(sample)) inches = -1;
    return inches < 0 ? base : Math.min(base, ceiling(inches));
  }
  static int profile(int sw, boolean tv) { return profile(sw, tv, null, false, null); }

  private static Sample read(Context context, int density) {
    WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    Display d = wm.getDefaultDisplay();
    if (d == null) return null;
    DisplayMetrics m = new DisplayMetrics();
    d.getRealMetrics(m);
    int modeId = 0, mw = 0, mh = 0;
    if (Build.VERSION.SDK_INT >= 23) {
      Display.Mode mode = d.getMode();
      if (mode == null) return null;
      modeId = mode.getModeId(); mw = mode.getPhysicalWidth(); mh = mode.getPhysicalHeight();
    }
    return new Sample(d.getDisplayId(), modeId, d.getRotation(), density,
        m.widthPixels, m.heightPixels, mw, mh, m.xdpi, m.ydpi);
  }

  /** Two identical reads around the same instant; any mid-sample display, mode or rotation change yields null. */
  static Sample sample(Context context, int density) {
    try {
      if (Build.VERSION.SDK_INT < 23) {
        // no Display.Mode: only a regular activity on the default display is eligible
        if (!(context instanceof android.app.Activity)) return null;
      } else if (Build.VERSION.SDK_INT >= 24 && context instanceof android.app.Activity
          && ((android.app.Activity) context).isInMultiWindowMode()) return null;
      Sample first = read(context, density);
      if (first == null || Build.VERSION.SDK_INT < 23 && first.displayId != Display.DEFAULT_DISPLAY) return null;
      Sample second = read(context, density);
      return first.sameReading(second) ? first : null;
    } catch (RuntimeException e) { return null; }
  }

  /** Same classification, so no layout rebuild is needed. */
  static boolean same(TabletLayout a, TabletLayout b) { return a == null ? b == null : b != null && a.profile == b.profile; }

  /** Display id the context renders on, or -1. */
  static int displayId(Context context) {
    try { return ((WindowManager) context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getDisplayId(); }
    catch (RuntimeException e) { return -1; }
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
