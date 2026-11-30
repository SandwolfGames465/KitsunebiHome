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
    return resolve(saved, customized, recoEnabled, widgetsOk, true);
  }

  /** True when the tab needs a framework this device lacks. Gates are independent. */
  static boolean unavailable(String id, boolean widgetsOk, boolean recoOk) {
    if (!widgetsOk && (id.equals("widgets") || id.startsWith("w:"))) return true;
    return !recoOk && id.equals("recommendations");
  }

  /** Same as above, hiding tabs whose framework (widgets, TV provider) is missing. */
  static List<String> resolve(String saved, boolean customized, boolean recoEnabled, boolean widgetsOk, boolean recoOk) {
    String use;
    if (saved == null) use = fresh(recoEnabled);
    else if (!customized && (saved.equals(LEGACY) || saved.equals(LEGACY_NO_WIDGETS))) use = fresh(recoEnabled);
    else use = saved;
    List<String> out = new ArrayList<String>();
    for (String s : use.split(",")) {
      if (s.length() == 0 || out.contains(s)) continue;
      if (unavailable(s, widgetsOk, recoOk)) continue;
      out.add(s);
    }
    return out;
  }
  static final String FILES = "files";
  static final String[] ADDABLE = {"books", "video", "games", "apps", "music", "audiobooks", "livetv", "widgets", "recommendations"};

  /** Removes id unless it is home or the last tab. Returns the tab to show (a neighbor if cur was removed). */
  static String remove(List<String> tabs, String cur, String id) {
    int i = tabs.indexOf(id);
    if (i < 0 || id.equals("home") || tabs.size() <= 1) return cur;
    tabs.remove(i);
    if (!cur.equals(id)) return cur;
    if (tabs.isEmpty()) return "home";
    return tabs.get(i > 0 ? i - 1 : 0);
  }

  /** Tabs that can be added from the plain list. Files is enabled separately. */
  static List<String> available(List<String> tabs, boolean widgetsOk) { return available(tabs, widgetsOk, true); }

  static List<String> available(List<String> tabs, boolean widgetsOk, boolean recoOk) {
    List<String> out = new ArrayList<String>();
    for (String s : ADDABLE) if (!tabs.contains(s) && !unavailable(s, widgetsOk, recoOk)) out.add(s);
    return out;
  }

  /** Saved order to persist: visible tabs as shown, plus hidden-by-framework ids kept after their old predecessor. */
  static List<String> merge(List<String> full, List<String> visible, boolean widgetsOk, boolean recoOk) {
    List<String> out = new ArrayList<String>(visible);
    if (full == null) return out;
    for (int i = 0; i < full.size(); i++) {
      String s = full.get(i);
      if (!unavailable(s, widgetsOk, recoOk) || out.contains(s)) continue;
      int at = out.size();
      for (int j = i - 1; j >= 0; j--) { int k = out.indexOf(full.get(j)); if (k >= 0) { at = k + 1; break; } if (j == 0) at = 0; }
      out.add(Math.min(at, out.size()), s);
    }
    return out;
  }

  static boolean setFiles(List<String> tabs, boolean on) {
    if (on) { if (!tabs.contains(FILES)) tabs.add(FILES); return true; }
    return tabs.remove(FILES);
  }

  static String fresh(boolean recoEnabled) { return DEFAULT + (recoEnabled ? ",recommendations" : "") + ",widgets"; }
}
