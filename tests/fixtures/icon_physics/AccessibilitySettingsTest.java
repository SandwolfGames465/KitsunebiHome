package com.android.cts.kitsunebihome;

import android.content.ComponentName;
import java.util.HashMap;
import java.util.Map;
import org.junit.*;
import static org.junit.Assert.*;

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk={21,24},manifest=org.robolectric.annotation.Config.NONE,packageName="com.android.cts.kitsunebihome")
public class AccessibilitySettingsTest {
  static final ComponentName A = new ComponentName("pkg.a", "pkg.a.Svc"), B = new ComponentName("pkg.b", "pkg.b.B");
  static class Fake implements SecureSettingsAccess.Store {
    Map<String,String> m = new HashMap<String,String>(); Map<String,Integer> n = new HashMap<String,Integer>();
    boolean failList, failGlobal; String intervene; int puts;
    public String get(String k) { String v = m.get(k); if (intervene != null) { m.put(k, intervene); intervene = null; } return v; }
    public int getInt(String k, int d) { Integer v = n.get(k); return v == null ? d : v; }
    public boolean put(String k, String v) { puts++; if (failList) return false; m.put(k, v); return true; }
    public boolean putInt(String k, int v) { puts++; if (failGlobal) return false; n.put(k, v); return true; }
  }
  @Test public void addPreservesEveryByte() {
    assertEquals("x/y:" + A.flattenToString(), AccessibilitySettings.added("x/y", A));
    assertEquals("  :" + A.flattenToString(), AccessibilitySettings.added("  ", A));
    assertEquals("junk::x/y::" + A.flattenToString(), AccessibilitySettings.added("junk::x/y:", A));
    assertEquals(A.flattenToString(), AccessibilitySettings.added("", A));
    assertNull(AccessibilitySettings.added("q:" + A.flattenToString(), A));
  }
  @Test public void removeKeepsOthersExactly() {
    String cur = "u/n::" + A.flattenToString() + ": z/z:";
    assertEquals("u/n:: z/z:", AccessibilitySettings.removed(cur, A));
    assertNull(AccessibilitySettings.removed("u/n", A));
  }
  @Test public void enableWritesListAndGlobalAndVerifies() {
    Fake f = new Fake(); f.m.put("enabled_accessibility_services", "u/n");
    assertEquals(AccessibilitySettings.Result.OK, AccessibilitySettings.toggle(f, true, A, true));
    assertEquals("u/n:" + A.flattenToString(), f.m.get("enabled_accessibility_services")); assertEquals(1, (int) f.n.get("accessibility_enabled"));
  }
  @Test public void disableLeavesGlobalFlagAndOthers() {
    Fake f = new Fake(); f.m.put("enabled_accessibility_services", "u/n:" + A.flattenToString()); f.n.put("accessibility_enabled", 1);
    assertEquals(AccessibilitySettings.Result.OK, AccessibilitySettings.toggle(f, true, A, false));
    assertEquals("u/n", f.m.get("enabled_accessibility_services")); assertEquals(1, (int) f.n.get("accessibility_enabled"));
  }
  @Test public void revokedOrMissingGrantWritesNothing() {
    Fake f = new Fake(); assertEquals(AccessibilitySettings.Result.NO_GRANT, AccessibilitySettings.toggle(f, false, A, true)); assertEquals(0, f.puts);
  }
  @Test public void interveningWriteIsRereadNotClobbered() {
    Fake f = new Fake(); f.m.put("enabled_accessibility_services", "u/n"); f.intervene = "u/n:" + B.flattenToString();
    assertEquals(AccessibilitySettings.Result.OK, AccessibilitySettings.toggle(f, true, A, true));
    String v = f.m.get("enabled_accessibility_services"); assertTrue(v.contains(B.flattenToString())); assertTrue(AccessibilitySettings.listed(v, A));
  }
  @Test public void partialFailureIsReportedWithoutRollback() {
    Fake f = new Fake(); f.m.put("enabled_accessibility_services", "u/n"); f.failGlobal = true;
    assertEquals(AccessibilitySettings.Result.PARTIAL, AccessibilitySettings.toggle(f, true, A, true));
    assertTrue(AccessibilitySettings.listed(f.m.get("enabled_accessibility_services"), A));
    Fake g = new Fake(); g.failList = true; assertEquals(AccessibilitySettings.Result.FAILED, AccessibilitySettings.toggle(g, true, A, true));
  }

  @Test public void revocationBetweenReadsAndWriteWritesNothing() {
    final Fake f = new Fake(); f.m.put("enabled_accessibility_services", "u/n"); final int[] calls = {0};
    AccessibilitySettings.Permit p = new AccessibilitySettings.Permit() { public boolean ok() { return ++calls[0] < 2; } };
    assertEquals(AccessibilitySettings.Result.NO_GRANT, AccessibilitySettings.toggle(f, p, A, true));
    assertEquals(0, f.puts); assertEquals("u/n", f.m.get("enabled_accessibility_services"));
  }
  @Test public void postVerifyDetectsAlteredOtherEntries() {
    Fake f = new Fake() { public boolean putInt(String k, int v) { m.put("enabled_accessibility_services", "other/changed"); return super.putInt(k, v); } };
    f.m.put("enabled_accessibility_services", "u/n");
    assertEquals(AccessibilitySettings.Result.UNVERIFIED, AccessibilitySettings.toggle(f, true, A, true));
    assertEquals("other/changed", f.m.get("enabled_accessibility_services")); // never rolled back
  }
  @Test public void enumerationIsDynamicFromPlatform() throws Exception {
    android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
    assertTrue(AccessibilitySettings.installed(app).isEmpty());
    java.util.List<android.accessibilityservice.AccessibilityServiceInfo> l = new java.util.ArrayList<android.accessibilityservice.AccessibilityServiceInfo>();
    for (String n : new String[]{"one.pkg/one.pkg.S1", "two.pkg/two.pkg.S2"}) {
      android.content.pm.ResolveInfo ri = new android.content.pm.ResolveInfo(); ri.serviceInfo = new android.content.pm.ServiceInfo();
      ComponentName c = ComponentName.unflattenFromString(n); ri.serviceInfo.packageName = c.getPackageName(); ri.serviceInfo.name = c.getClassName();
      android.accessibilityservice.AccessibilityServiceInfo i = new android.accessibilityservice.AccessibilityServiceInfo();
      java.lang.reflect.Field fld = android.accessibilityservice.AccessibilityServiceInfo.class.getDeclaredField("mResolveInfo"); fld.setAccessible(true); fld.set(i, ri); l.add(i);
    }
    org.robolectric.shadows.ShadowAccessibilityManager sh = org.robolectric.Shadows.shadowOf((android.view.accessibility.AccessibilityManager) app.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE));
    sh.setInstalledAccessibilityServiceList(l);
    java.util.List<AccessibilitySettings.Svc> got = AccessibilitySettings.installed(app);
    assertEquals(2, got.size()); assertEquals("one.pkg/one.pkg.S1", got.get(0).component.flattenToString()); assertEquals("two.pkg/two.pkg.S2", got.get(1).component.flattenToString());
    sh.setInstalledAccessibilityServiceList(new java.util.ArrayList<android.accessibilityservice.AccessibilityServiceInfo>());
    assertTrue(AccessibilitySettings.installed(app).isEmpty());
  }
  @Test public void currentStateReadsLiveList() {
    android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
    android.provider.Settings.Secure.putString(app.getContentResolver(), "enabled_accessibility_services", A.flattenToString());
    android.provider.Settings.Secure.putInt(app.getContentResolver(), "accessibility_enabled", 0);
    assertFalse("a listed service is not enabled while the global flag is off",AccessibilitySettings.enabledNow(app,A));
    android.provider.Settings.Secure.putInt(app.getContentResolver(), "accessibility_enabled", 1);
    assertTrue(AccessibilitySettings.enabledNow(app, A)); assertFalse(AccessibilitySettings.enabledNow(app, B));
    android.provider.Settings.Secure.putString(app.getContentResolver(), "enabled_accessibility_services", "");
    assertFalse(AccessibilitySettings.enabledNow(app, A));
  }
  @Test @org.robolectric.annotation.Config(qualifiers = "w240dp-h320dp-port-mdpi") public void entryNavigatesOnCompactWithoutGrant() { nav(); }
  @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp-port-mdpi") public void entryNavigatesOnPhoneWithoutGrant() { nav(); }
  @Test @org.robolectric.annotation.Config(qualifiers = "w720dp-h1024dp-land-mdpi") public void entryNavigatesOnTabletWithoutGrant() { nav(); }
  void nav() {
    android.app.Application app = org.robolectric.RuntimeEnvironment.getApplication();
    boolean found = false;
    for (LauncherControls.MenuEntry e : LauncherControls.topLevelModel(app)) if ("accessibility".equals(e.section) && "Accessibility Settings".equals(e.label)) found = true;
    assertTrue(found); assertTrue(GlobalOsd.allowedSection("accessibility"));
    LauncherControls.open(app, "accessibility");
    android.content.Intent i = org.robolectric.Shadows.shadowOf(app).getNextStartedActivity();
    assertNotNull(i); assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, i.getAction());
  }
}
