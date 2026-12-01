package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import java.util.Map;

/** One-time default change. The existing explicit visibility key always wins. */
final class DataWidgetVisibility {
  static final String KEY = "dataHidden";
  static synchronized void ensure(SharedPreferences sp) {
    if (sp.contains(KEY)) return;
    boolean customized = false;
    // There was no global customization marker. Preserve unknown preferences
    // conservatively; exclude only known automatically written housekeeping.
    for (Map.Entry<String, ?> entry : sp.getAll().entrySet()) {
      String k = entry.getKey(); Object v = entry.getValue();
      if (k.equals("permOnboarded") || k.equals("recents") || k.equals(DocumentLibraries.MIGRATED)) continue;
      if (k.equals("tabsCustomized") && Boolean.FALSE.equals(v)) continue;
      if (k.equals("lib_documents") && "".equals(v)) continue;
      if (k.equals("default_documents") && Boolean.TRUE.equals(v)) continue;
      customized = true; break;
    }
    sp.edit().putBoolean(KEY, !customized).apply();
  }
  static boolean hidden(SharedPreferences sp) { ensure(sp); return sp.getBoolean(KEY, true); }
  static void setShown(SharedPreferences sp, boolean shown) { sp.edit().putBoolean(KEY, !shown).apply(); }
  private DataWidgetVisibility() {}
}
