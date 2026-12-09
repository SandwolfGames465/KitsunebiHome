package com.android.cts.kitsunebihome;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.view.accessibility.AccessibilityManager;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Top-level Accessibility Settings: lists every installed accessibility service and toggles it only when WRITE_SECURE_SETTINGS is really granted. */
final class AccessibilitySettings {
  static final String LABEL = "Accessibility Settings";
  enum Result { OK, NO_GRANT, FAILED, PARTIAL, UNVERIFIED }

  static final class Svc {
    final ComponentName component; final String label;
    Svc(ComponentName c, String l) { component = c; label = l; }
  }

  /** Every installed service, read live from the platform. Nothing is hardcoded. */
  static List<Svc> installed(Context c) {
    List<Svc> out = new ArrayList<Svc>();
    try {
      AccessibilityManager am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
      if (am == null) return out;
      List<AccessibilityServiceInfo> all = am.getInstalledAccessibilityServiceList();
      if (all == null) return out;
      for (AccessibilityServiceInfo i : all) {
        ResolveInfo ri = i.getResolveInfo();
        if (ri == null || ri.serviceInfo == null) continue;
        ServiceInfo si = ri.serviceInfo;
        CharSequence l = null;
        try { l = ri.loadLabel(c.getPackageManager()); } catch (RuntimeException e) {}
        String name = l == null || l.toString().trim().isEmpty() ? si.packageName : l.toString();
        out.add(new Svc(new ComponentName(si.packageName, si.name), name));
      }
    } catch (RuntimeException e) {}
    return out;
  }

  static boolean listed(String list, ComponentName cn) {
    if (list == null) return false;
    for (String seg : list.split(":", -1)) if (cn.equals(ComponentName.unflattenFromString(seg.trim()))) return true;
    return false;
  }

  /** Exact-string append. Every existing byte is kept (blank and colon segments, unknown entries). Null when already listed. */
  static String added(String cur, ComponentName cn) {
    if (listed(cur, cn)) return null;
    String flat = cn.flattenToString();
    if (cur == null || cur.isEmpty()) return flat;
    return cur + ":" + flat; // never consumes an existing trailing empty segment
  }

  /** Exact-string removal of only the segments that name this component. Null when it is not listed. */
  static String removed(String cur, ComponentName cn) {
    if (!listed(cur, cn)) return null;
    String[] segs = cur.split(":", -1);
    StringBuilder b = new StringBuilder(); boolean first = true;
    for (String seg : segs) {
      if (cn.equals(ComponentName.unflattenFromString(seg.trim()))) continue;
      if (!first) b.append(':');
      b.append(seg); first = false;
    }
    return b.toString();
  }

  interface Permit { boolean ok(); }

  static Result toggle(Context c, ComponentName cn, boolean enable) {
    final Context cc = c;
    return toggle(SecureSettingsAccess.real(c), new Permit() { public boolean ok() { return SecureSettingsAccess.has(cc, SecureSettingsAccess.WRITE_SECURE); } }, cn, enable);
  }

  static Result toggle(SecureSettingsAccess.Store s, final boolean permitted, ComponentName cn, boolean enable) {
    return toggle(s, new Permit() { public boolean ok() { return permitted; } }, cn, enable);
  }

  /** Fresh read at action time, bounded reread before the write, permission rechecked right before writing, full-list verify afterwards. The two writes are not atomic and nothing is rolled back from a stale snapshot. */
  static Result toggle(SecureSettingsAccess.Store s, Permit permit, ComponentName cn, boolean enable) {
    if (!permit.ok()) return Result.NO_GRANT;
    try {
      String cur = s.get(SecureSettingsAccess.LIST), next = null; boolean stable = false;
      for (int i = 0; i < 3 && !stable; i++) {
        next = enable ? added(cur, cn) : removed(cur, cn);
        String again = s.get(SecureSettingsAccess.LIST);
        if (eq(again, cur)) stable = true; else cur = again;
      }
      if (!stable) return Result.UNVERIFIED;
      String expected = next == null ? cur : next;
      if (next == null && listed(cur, cn) != enable) return Result.UNVERIFIED;
      if (!permit.ok()) return Result.NO_GRANT;
      if (next != null && !s.put(SecureSettingsAccess.LIST, next)) return Result.FAILED;
      boolean globalNeeded = enable && s.getInt(SecureSettingsAccess.GLOBAL, 0) != 1;
      if (globalNeeded) {
        if (!permit.ok()) return next != null ? Result.PARTIAL : Result.NO_GRANT;
        if (!s.putInt(SecureSettingsAccess.GLOBAL, 1)) return next != null ? Result.PARTIAL : Result.FAILED;
      }
      if (!eq(s.get(SecureSettingsAccess.LIST), expected)) return Result.UNVERIFIED;
      if (enable && s.getInt(SecureSettingsAccess.GLOBAL, 0) != 1) return Result.PARTIAL;
      return Result.OK;
    } catch (RuntimeException e) { return Result.FAILED; }
  }

  static boolean eq(String x, String y) { return x == null ? y == null : x.equals(y); }

  static boolean enabledNow(Context c, ComponentName cn) {
    try {
      SecureSettingsAccess.Store s = SecureSettingsAccess.real(c);
      return s.getInt(SecureSettingsAccess.GLOBAL, 0) == 1 && listed(s.get(SecureSettingsAccess.LIST), cn);
    } catch (RuntimeException e) { return false; }
  }

  static String message(Result r, boolean enable, ComponentName cn, Context c) {
    switch (r) {
      case OK: return enable ? "Enabled" : (cn.equals(new ComponentName(c, HomeKeyService.class)) ? "Disabled (Kitsunebi may turn this back on at boot)" : "Disabled");
      case NO_GRANT: return "Not permitted";
      case PARTIAL: return "Service listed but accessibility is still off";
      case UNVERIFIED: return "Setting changed by something else, not applied";
      default: return "Could not change setting";
    }
  }

  static void show(final Context a) {
    if (!SecureSettingsAccess.has(a, SecureSettingsAccess.WRITE_SECURE)) {
      NativeSettings.launch(a, new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
      return;
    }
    final List<Svc> list = installed(a);
    String[] labels = new String[list.size()];
    for (int i = 0; i < labels.length; i++) labels[i] = list.get(i).label + (enabledNow(a, list.get(i).component) ? "  ON" : "  OFF");
    OsdDialog.Builder b = new OsdDialog.Builder(a).setTitle(LABEL);
    if (labels.length == 0) b.setMessage("No accessibility services installed");
    else b.setItems(labels, new android.content.DialogInterface.OnClickListener() {
      public void onClick(android.content.DialogInterface d, int which) {
        Svc sv = list.get(which);
        boolean enable = !enabledNow(a, sv.component);
        Result r = toggle(a, sv.component, enable);
        try { Toast.makeText(a, message(r, enable, sv.component, a), Toast.LENGTH_SHORT).show(); } catch (RuntimeException e) {}
        show(a);
      }
    });
    b.setNegativeButton("Back", null).create().show();
  }
}
