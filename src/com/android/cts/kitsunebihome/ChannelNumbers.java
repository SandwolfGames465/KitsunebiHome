package com.android.cts.kitsunebihome;

import java.util.*;

/** Persistent channel numbers. Blocks by genre, optional gaps, never renumbered once assigned. Pure logic. */
final class ChannelNumbers {
  // Index = ChannelOrder category (0 locals,1 news,2 entertainment,3 sports,4 kids,5 music,6 movies,7 international,8 shopping,9 other)
  static final int[] BASE = {1, 200, 100, 300, 400, 600, 500, 700, 800, 900};
  static final int PPV_BASE = 1000;
  static int base(int category, boolean event) { return event ? PPV_BASE : BASE[Math.max(0, Math.min(9, category))]; }

  /** ids, cats, events are in deterministic sorted order. stored: id to number from earlier runs. Keeps every valid stored number. */
  static Map<String, Integer> assign(List<String> ids, int[] cats, boolean[] events, Map<String, Integer> stored) {
    Map<String, Integer> out = new HashMap<String, Integer>();
    Set<Integer> used = new HashSet<Integer>();
    for (String id : ids) {
      Integer n = stored.get(id);
      if (n != null && n > 0 && used.add(n)) out.put(id, n);
    }
    int[] cursor = new int[11];
    for (int i = 0; i < ids.size(); i++) {
      String id = ids.get(i);
      if (out.containsKey(id)) continue;
      int b = events[i] ? 10 : Math.max(0, Math.min(9, cats[i]));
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
