package com.android.cts.kitsunebihome;

import java.util.*;

/** Persistent channel numbers. Blocks by genre, optional gaps, never renumbered once assigned. Pure logic. */
final class ChannelNumbers {
  // Index = ChannelOrder category (0 locals,1 news,2 entertainment,3 sports,4 kids,5 music,6 movies,7 international,8 shopping,9 other)
  static final int[] BASE = {1, 200, 100, 300, 400, 600, 500, 700, 800, 900};
  static final int PPV_BASE = 1000;
  /** Pseudo category for major cable networks (the "20s to 70s"); locals keep 1..22 reserved. */
  static final int MAJOR = 10, MAJOR_BASE = 23, VERSION = 2;
  static int base(int category, boolean event) {
    if (event) return PPV_BASE;
    if (category == MAJOR) return MAJOR_BASE;
    return BASE[Math.max(0, Math.min(9, category))];
  }
  /** Stored numbers are only trusted at the current layout version. Older or unversioned data is dropped once (layout is rebuilt from sorted order, then persisted). */
  static Map<String, Integer> storedFor(String raw, int version) { return version == VERSION ? parse(raw) : new HashMap<String, Integer>(); }
  /** Unique, stable keys: empty ids fall back to name|tvgId, repeats get #2, #3 in list order. */
  static List<String> keys(List<String> id, List<String> fallback) {
    Map<String, Integer> count = new HashMap<String, Integer>();
    List<String> base = new ArrayList<String>();
    for (int i = 0; i < id.size(); i++) { String k = id.get(i) == null || id.get(i).trim().isEmpty() ? "u:" + fallback.get(i) : id.get(i); base.add(k); Integer c = count.get(k); count.put(k, c == null ? 1 : c + 1); }
    // Repeated ids are told apart by name|tvgId (feed order independent); only exact repeats fall back to #n by position.
    List<String> out = new ArrayList<String>(); Map<String, Integer> seen = new HashMap<String, Integer>();
    for (int i = 0; i < base.size(); i++) {
      String k = base.get(i); if (count.get(k) > 1 && !k.startsWith("u:")) k = k + "@" + fallback.get(i);
      Integer c = seen.get(k); seen.put(k, c == null ? 1 : c + 1);
      out.add(c == null ? k : k + "#" + (c + 1));
    }
    return out;
  }

  /** ids, cats, events are in deterministic sorted order. stored: id to number from earlier runs. Keeps every valid stored number. */
  static Map<String, Integer> assign(List<String> ids, int[] cats, boolean[] events, Map<String, Integer> stored) {
    Map<String, Integer> out = new HashMap<String, Integer>();
    Set<Integer> used = new HashSet<Integer>();
    // Numbers of currently absent channels stay reserved so a returning channel never collides or bumps anyone.
    Set<String> present = new HashSet<String>(ids);
    for (Map.Entry<String, Integer> e : stored.entrySet()) if (!present.contains(e.getKey()) && e.getValue() > 0) used.add(e.getValue());
    Set<Integer> mine = new HashSet<Integer>();
    for (String id : ids) {
      Integer n = stored.get(id);
      if (n != null && n > 0 && !used.contains(n) && mine.add(n)) out.put(id, n);
    }
    used.addAll(mine);
    int[] cursor = new int[12];
    for (int i = 0; i < ids.size(); i++) {
      String id = ids.get(i);
      if (out.containsKey(id)) continue;
      int b = events[i] ? 11 : Math.max(0, Math.min(10, cats[i]));
      int n = Math.max(cursor[b], base(cats[i], events[i]));
      while (used.contains(n)) n++;
      used.add(n); out.put(id, n); cursor[b] = n + 1;
    }
    return out;
  }
  static Map<String, Integer> parse(String s) {
    Map<String, Integer> m = new HashMap<String, Integer>();
    if (s == null) return m;
    for (String line : s.split("\n")) {
      int k = line.lastIndexOf('\t'); if (k <= 0) continue;
      try { m.put(line.substring(0, k), Integer.parseInt(line.substring(k + 1).trim())); } catch (NumberFormatException ignored) {}
    }
    return m;
  }
  static String format(Map<String, Integer> m) {
    StringBuilder b = new StringBuilder();
    for (Map.Entry<String, Integer> e : new TreeMap<String, Integer>(m).entrySet()) b.append(e.getKey().replace('\t', ' ').replace('\n', ' ')).append('\t').append(e.getValue()).append('\n');
    return b.toString();
  }
}
