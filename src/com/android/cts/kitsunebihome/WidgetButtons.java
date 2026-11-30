package com.android.cts.kitsunebihome;

import android.content.Context;
import java.util.LinkedHashMap;
import java.util.List;

/** Button visibility only; never disables the page's empty-space hold action. */
final class WidgetButtons {
  static String key(String location) { return "hideAddWidget_" + location; }
  static boolean shown(Context c, String location) {
    return !c.getSharedPreferences("k", 0).getBoolean(key(location), false);
  }
  static LinkedHashMap<String, String> locations(List<String> tabs) {
    LinkedHashMap<String, String> out = new LinkedHashMap<String, String>();
    out.put("home", "Home");
    out.put("widgets", "Widgets tab");
    int number = 0;
    for (String tab : tabs) if (tab.startsWith("w:")) {
      out.put(tab, "fullscreen widget " + (++number));
    }
    return out;
  }
}
