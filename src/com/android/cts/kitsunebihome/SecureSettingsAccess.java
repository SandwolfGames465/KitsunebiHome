package com.android.cts.kitsunebihome;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * Optional auto-enable of HomeKeyService. Only acts when the user has granted WRITE_SECURE_SETTINGS over ADB.
 * Checks this app's own grant, not a caller's. Without the grant every call is a no-op that writes nothing. Whether an OEM honors the write is not assumed.
 */
final class SecureSettingsAccess {
  static final String WRITE_SECURE = "android.permission.WRITE_SECURE_SETTINGS", DUMP = "android.permission.DUMP";
  static final String LIST = "enabled_accessibility_services", GLOBAL = "accessibility_enabled";

  /** Seam over Settings.Secure so failures can be tested. */
  interface Store {
    String get(String key) throws RuntimeException;
    int getInt(String key, int def) throws RuntimeException;
    boolean put(String key, String value) throws RuntimeException;
    boolean putInt(String key, int value) throws RuntimeException;
  }

  static Store real(final Context c) {
    return new Store() {
      public String get(String k) { return Settings.Secure.getString(c.getContentResolver(), k); }
      public int getInt(String k, int d) { return Settings.Secure.getInt(c.getContentResolver(), k, d); }
      public boolean put(String k, String v) { return Settings.Secure.putString(c.getContentResolver(), k, v); }
      public boolean putInt(String k, int v) { return Settings.Secure.putInt(c.getContentResolver(), k, v); }
    };
  }

  static boolean has(Context c, String permission) {
    try { return c.checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED; }
    catch (RuntimeException e) { return false; }
  }

  /** New list value with me appended, or null when me is already listed. Other raw tokens are kept as they are. */
  static String appended(String current, ComponentName me) {
    if (HomeKeyService.listed(current, me)) return null;
    String flat = me.flattenToString();
    if (current == null) return flat;
    if (current.trim().isEmpty()) return flat;
    return current.endsWith(":") ? current + flat : current + ":" + flat;
  }

  /** Returns true when our service is listed and accessibility is on after the call. Never throws. */
  static boolean ensure(Context c) {
    return ensure(c, real(c), has(c, WRITE_SECURE));
  }

  static boolean ensure(Context c, Store s, boolean permitted) {
    if (!permitted) return false;
    try {
      ComponentName me = new ComponentName(c, HomeKeyService.class);
      String cur = s.get(LIST);
      String next = appended(cur, me);
      if (next != null && !s.put(LIST, next)) return false;
      if (s.getInt(GLOBAL, 0) != 1 && !s.putInt(GLOBAL, 1)) return false;
      return true;
    } catch (RuntimeException e) { return false; }
  }
}
