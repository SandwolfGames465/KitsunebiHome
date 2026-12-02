package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.view.WindowInsets;
import java.util.HashMap;
import java.util.Map;

/** Read-only runtime evidence. No grants, provider queries, disk walks or privileged probes. */
final class DeviceClassification {
  private static final Map<Integer, boolean[]> BARS = new HashMap<Integer, boolean[]>();
  private static DeviceFormFactor.State state(boolean present) {
    return present ? DeviceFormFactor.State.PRESENT : DeviceFormFactor.State.ABSENT;
  }
  /** Positive capability evidence survives hiding bars on this display, but is never persisted.
   * Zero, consumed and legacy insets cannot prove system bars are unsupported. */
  static synchronized boolean observe(Context c, WindowInsets in) {
    if (Build.VERSION.SDK_INT < 30 || in == null || in.isConsumed()) return false;
    int display = TabletLayout.displayId(c);
    if (display < 0) return false;
    android.graphics.Insets n = in.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars());
    android.graphics.Insets s = in.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars());
    boolean nav = (n.left | n.top | n.right | n.bottom) != 0;
    boolean status = (s.left | s.top | s.right | s.bottom) != 0;
    boolean[] prior = BARS.get(display);
    if (prior == null) prior = new boolean[2];
    boolean changed = (nav && !prior[0]) || (status && !prior[1]);
    prior[0] |= nav; prior[1] |= status;
    BARS.put(display, prior);
    return changed;
  }
  static DeviceFormFactor.Evidence read(Context c) {
    DeviceFormFactor.Evidence e = new DeviceFormFactor.Evidence();
    e.televisionUi = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK)
        == Configuration.UI_MODE_TYPE_TELEVISION;
    try {
      android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
      e.televisionUi |= ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
    } catch (RuntimeException ex) {}
    PackageManager pm = c.getPackageManager();
    try { e.televisionFeature = pm.hasSystemFeature("android.hardware.type.television"); }
    catch (RuntimeException ex) {}
    try { e.leanback = pm.hasSystemFeature("android.software.leanback"); }
    catch (RuntimeException ex) {}
    try { e.leanbackOnly = pm.hasSystemFeature("android.software.leanback_only"); }
    catch (RuntimeException ex) {}
    try { e.widgets = state(pm.hasSystemFeature("android.software.app_widgets")); }
    catch (RuntimeException ex) {}
    try {
      pm.getPackageInfo("com.android.providers.tv", 0);
      e.providerPackage = DeviceFormFactor.State.PRESENT;
    } catch (PackageManager.NameNotFoundException ex) {
      // Package visibility may filter the result; do not claim physical absence.
      e.providerPackage = DeviceFormFactor.State.UNKNOWN;
    } catch (RuntimeException ex) {}
    try {
      if (pm.resolveContentProvider("android.media.tv", 0) != null)
        e.providerAuthority = DeviceFormFactor.State.PRESENT;
      // An unresolved provider may be disabled or visibility-filtered.
    } catch (RuntimeException ex) {}
    try {
      pm.getPermissionInfo("android.permission.READ_TV_LISTINGS", 0);
      e.listingsPermission = DeviceFormFactor.State.PRESENT;
    } catch (PackageManager.NameNotFoundException ex) {
      e.listingsPermission = DeviceFormFactor.State.ABSENT;
    } catch (RuntimeException ex) {}
    synchronized (DeviceClassification.class) {
      boolean[] bars = BARS.get(TabletLayout.displayId(c));
      if (bars != null) {
        if (bars[0]) e.navigation = DeviceFormFactor.State.PRESENT;
        if (bars[1]) e.status = DeviceFormFactor.State.PRESENT;
      }
    }
    return e;
  }
  static DeviceFormFactor.Kind kind(Context c) { return DeviceFormFactor.classify(read(c)); }
  private DeviceClassification() {}
}
