package com.android.cts.kitsunebihome;

import java.util.ArrayList;
import java.util.List;

/** Pure tab-order policy: fresh default, and migration only for the untouched legacy default. */
final class TabOrder {
  static final String LEGACY = "home,books,video,games,apps,music,audiobooks,livetv,widgets";
  static final String LEGACY_NO_WIDGETS = "home,books,video,games,apps,music,audiobooks,livetv";
  static final String DEFAULT = "home,apps,livetv,games,books,music,video,audiobooks";

  /** saved may be null (fresh install). Returns the ordered tab ids before capability filtering. */
  static List<String> resolve(String saved, boolean customized, boolean recoEnabled, boolean widgetsOk) {
    String use;
    if (saved == null) use = fresh(recoEnabled);
    else if (!customized && (saved.equals(LEGACY) || saved.equals(LEGACY_NO_WIDGETS))) use = fresh(recoEnabled);
    else use = saved;
    List<String> out = new ArrayList<String>();
    for (String s : use.split(",")) {
      if (s.length() == 0 || out.contains(s)) continue;
      if (!widgetsOk && (s.equals("widgets") || s.startsWith("w:"))) continue;
      out.add(s);
    }
    return out;
  }
  static String fresh(boolean recoEnabled) { return DEFAULT + (recoEnabled ? ",recommendations" : "") + ",widgets"; }
}
