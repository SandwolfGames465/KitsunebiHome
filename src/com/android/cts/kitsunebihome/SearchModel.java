package com.android.cts.kitsunebihome;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Android-free ranking, containment and append-only delivery policy used by the real UI. */
final class SearchModel {
  static final int APP = 0, SHORTCUT = 1, FILE = 2, WEB = 3;
  static final int MAX_RESULTS = 60;
  static final class Entry {
    final int kind;
    final String id, label, detail, target, pkg;
    Entry(int kind, String id, String label, String detail, String target, String pkg) {
      this.kind = kind; this.id = id; this.label = clean(label); this.detail = clean(detail);
      this.target = target; this.pkg = pkg == null ? "" : pkg;
    }
  }
  static String clean(String s) {
    if (s == null) return "";
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length() && b.length() < 256; i++) {
      char c = s.charAt(i);
      if (!Character.isISOControl(c) && c != '\u202e' && c != '\u202d' && !(c >= '\u2066' && c <= '\u2069')) b.append(c);
    }
    return b.toString().trim();
  }
  static String norm(String s) { return clean(s).toLowerCase(Locale.ROOT); }
  static int score(Entry e, String query) {
    String q = norm(query), n = norm(e.label);
    if (q.length() == 0) return -1;
    int score = n.equals(q) ? 1000 : n.startsWith(q) ? 800 : n.contains(" " + q) ? 650 : n.contains(q) ? 500 : -1;
    if (score < 0 && e.kind == APP && norm(e.pkg).contains(q)) score = 300;
    return score < 0 ? score : score - (e.kind == WEB ? 250 : 0) + (e.kind == APP ? 35 : e.kind == SHORTCUT ? 20 : e.kind == FILE ? 10 : 0);
  }
  static List<Entry> rank(Collection<Entry> values, final String query) {
    List<Entry> r = new ArrayList<Entry>();
    for (Entry e : values) if (score(e, query) >= 0) r.add(e);
    Collections.sort(r, new Comparator<Entry>() { public int compare(Entry a, Entry b) {
      int s = Integer.compare(score(b, query), score(a, query));
      if (s != 0) return s;
      s = a.label.compareToIgnoreCase(b.label); return s != 0 ? s : a.id.compareTo(b.id);
    }});
    return r.size() > MAX_RESULTS ? new ArrayList<Entry>(r.subList(0, MAX_RESULTS)) : r;
  }
  static boolean publicRelative(String path) {
    if (path == null || path.length() > 2048) return false;
    String[] parts = path.replace('\\', '/').split("/", -1);
    for (String part : parts) {
      String n = part.toLowerCase(Locale.ROOT);
      if (n.equals("..") || n.startsWith(".") || n.equals("android") || n.equals("lost+found") || n.equals("data") || n.equals("obb")) return false;
    }
    return true;
  }
  static boolean allowedFile(File root, File file) {
    try {
      String r = root.getCanonicalPath(), f = file.getCanonicalPath();
      // Reject symlinks even when their destination happens to be inside the root.
      return file.getAbsoluteFile().getPath().equals(f) && f.startsWith(r + File.separator)
        && publicRelative(f.substring(r.length() + 1));
    } catch (IOException e) { return false; }
  }
  static List<Entry> visible(Collection<Entry> entries, Set<String> hidden) {
    List<Entry> out = new ArrayList<Entry>();
    for (Entry e : entries) if (e.pkg.length() == 0 || !hidden.contains(e.pkg)) out.add(e);
    return out;
  }
  /** Main-thread confined. Once published, entries never move for this query generation. */
  static final class Session {
    private long generation;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<String, Entry>();
    long begin() { entries.clear(); return ++generation; }
    long generation() { return generation; }
    List<Entry> deliver(long token, Collection<Entry> batch, String query) {
      List<Entry> added = new ArrayList<Entry>();
      if (token != generation) return added;
      // The first delivery mixes whatever sources completed in the short initial window.
      // Later deliveries are independently ranked, then appended, never globally sorted.
      for (Entry e : rank(batch, query)) if (entries.size() < MAX_RESULTS && !entries.containsKey(e.id)) { entries.put(e.id, e); added.add(e); }
      return added;
    }
    List<Entry> values() { return new ArrayList<Entry>(entries.values()); }
  }
}
