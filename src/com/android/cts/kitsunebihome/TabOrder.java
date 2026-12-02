package com.android.cts.kitsunebihome;

import java.util.ArrayList;
import java.util.List;

/** Pure tab-order policy: fresh defaults, preserving every persisted order. */
final class TabOrder {
  static final String LEGACY = "home,books,video,games,apps,music,audiobooks,livetv,widgets";
  static final String LEGACY_NO_WIDGETS = "home,books,video,games,apps,music,audiobooks,livetv";
  static final String PREVIOUS_DEFAULT = "home,apps,livetv,games,books,music,video,audiobooks";
  static final String DEFAULT = "home,apps,games,livetv,files";

  /** saved may be null (fresh install). Returns the ordered tab ids before capability filtering. */
  static List<String> resolve(String saved, boolean customized, boolean recoEnabled, boolean widgetsOk) {
    return resolve(saved, customized, recoEnabled, widgetsOk, true);
  }

  /** True when the tab needs a framework this device lacks. Gates are independent. */
  static boolean unavailable(String id, boolean widgetsOk, boolean recoOk) {
    return unavailable(id, widgetsOk, recoOk, true);
  }

  static boolean unavailable(String id, boolean widgetsOk, boolean recoOk, boolean liveTvOk) {
    if (!liveTvOk && id.equals("livetv")) return true;
    if (!widgetsOk && (id.equals("widgets") || id.startsWith("w:"))) return true;
    return !recoOk && id.equals("recommendations");
  }

  /** Same as above, hiding tabs whose framework (widgets, TV provider) is missing. */
  static List<String> resolve(String saved, boolean customized, boolean recoEnabled, boolean widgetsOk, boolean recoOk) {
    return resolve(saved, customized, recoEnabled, widgetsOk, recoOk, true);
  }

  /** Live TV is hidden by configuration only, without modifying the saved order. */
  static List<String> resolve(String saved, boolean customized, boolean recoEnabled, boolean widgetsOk, boolean recoOk, boolean liveTvOk) {
    return resolve(saved, customized, recoEnabled, widgetsOk, recoOk, liveTvOk, false);
  }

  /** TV-only Notifications default. Persisted orders, even without provenance, stay untouched. */
  static List<String> resolve(String saved, boolean customized, boolean recoEnabled, boolean widgetsOk,
      boolean recoOk, boolean liveTvOk, boolean television) {
    String use;
    if (saved == null) use = fresh(recoEnabled, television);
    else use = saved;
    List<String> out = new ArrayList<String>();
    for (String s : use.split(",")) {
      if (s.length() == 0 || out.contains(s)) continue;
      if (unavailable(s, widgetsOk, recoOk, liveTvOk)) continue;
      out.add(s);
    }
    return out;
  }
  // A missing customization marker cannot prove a saved layout was never chosen.
  static final String FILES = "files";
  static final String[] ADDABLE = {"books", "documents", "video", "games", "apps", "music", "audiobooks", "livetv", "widgets", "recommendations", "notifications"};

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
    return available(tabs, widgetsOk, recoOk, true);
  }

  static List<String> available(List<String> tabs, boolean widgetsOk, boolean recoOk, boolean liveTvOk) {
    List<String> out = new ArrayList<String>();
    for (String s : ADDABLE) if (!tabs.contains(s) && !unavailable(s, widgetsOk, recoOk, liveTvOk)) out.add(s);
    return out;
  }

  /** Saved order to persist, retaining gated ids after their old predecessor. */
  static List<String> merge(List<String> full, List<String> visible, boolean widgetsOk, boolean recoOk) {
    return merge(full, visible, widgetsOk, recoOk, true);
  }

  static List<String> merge(List<String> full, List<String> visible, boolean widgetsOk, boolean recoOk, boolean liveTvOk) {
    List<String> out = new ArrayList<String>(visible);
    if (full == null) return out;
    for (int i = 0; i < full.size(); i++) {
      String s = full.get(i);
      if (!unavailable(s, widgetsOk, recoOk, liveTvOk) || out.contains(s)) continue;
      int at = 0;
      for (int j = i - 1; j >= 0; j--) { int k = out.indexOf(full.get(j)); if (k >= 0) { at = k + 1; break; } }
      out.add(Math.min(at, out.size()), s);
    }
    return out;
  }

  static boolean setFiles(List<String> tabs, boolean on) {
    if (on) { if (!tabs.contains(FILES)) tabs.add(FILES); return true; }
    return tabs.remove(FILES);
  }

  static String fresh(boolean recoEnabled) { return fresh(recoEnabled, false); }
  static String fresh(boolean recoEnabled, boolean television) {
    String base = television ? "home,apps,games,livetv,notifications,files" : DEFAULT;
    return base + (recoEnabled ? ",recommendations" : "") + ",widgets";
  }
}
