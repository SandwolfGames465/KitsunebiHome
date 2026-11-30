package com.android.cts.kitsunebihome;

import android.content.Context;
import java.io.*;
import java.text.Normalizer;
import java.util.*;

/** Synthetic cable/satellite-style clusters, never provider-assigned numbers. */
final class ChannelOrder {
  static final String[] LABELS = {"Playlist order", "Satellite order", "Alphabetic order"};
  static final String[] CATEGORIES = {"locals", "news", "entertainment", "sports", "kids", "music", "movies", "international", "shopping"};
  static final class Entry {
    final int category, rank;
    Entry(int c, int r) { category = c; rank = r; }
  }
  final Map<String, Entry> ids = new HashMap<String, Entry>();
  final Map<String, Entry> names = new HashMap<String, Entry>();
  static ChannelOrder bundled;
  static int mode(Context c) {
    int m = c.getSharedPreferences("k", 0).getInt("liveGuideOrder", 0);
    return m >= 0 && m < LABELS.length ? m : 0;
  }
  static synchronized ChannelOrder bundled(Context c) {
    if (bundled == null) {
      bundled = new ChannelOrder();
      try (Reader r = new InputStreamReader(c.getAssets().open("satellite_order.tsv"), "UTF-8")) { bundled.read(r); }
      catch (IOException e) { android.util.Log.w("KitsunebiGuide", "Channel ordering table unavailable", e); }
    }
    return bundled;
  }
  void read(Reader input) throws IOException {
    BufferedReader r = new BufferedReader(input);
    String line;
    while ((line = r.readLine()) != null) {
      if (line.startsWith("#") || line.trim().isEmpty()) continue;
      String[] parts = line.split("\t", -1);
      if (parts.length != 4) throw new IOException("Invalid channel ordering entry");
      int c = Arrays.asList(CATEGORIES).indexOf(parts[0]);
      if (c < 0) throw new IOException("Unknown channel category");
      int rank;
      try { rank = Integer.parseInt(parts[1]); } catch (NumberFormatException e) { throw new IOException(e); }
      Entry entry = new Entry(c, rank);
      for (String alias : parts[2].split("[|]")) names.put(normalize(alias), entry);
      for (String alias : parts[3].split("[|]")) if (!alias.isEmpty()) ids.put(idKey(alias), entry);
    }
  }
  static String idKey(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }
  static String normalize(String s) {
    if (s == null) return "";
    s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    s = s.toLowerCase(Locale.ROOT).replace('&', ' ');
    // Strip country/quality/feed decorations as whole tokens, not parts of names.
    s = s.replaceAll("(?i)\\b(?:us|usa|hd|fhd|uhd|sd|4k|1080p|720p|east|west|eastern|western)\\b", " ");
    s = s.replaceAll("\\((?:e|w)\\)", " ");
    return s.replaceAll("[^a-z0-9]+", "");
  }
  static boolean events(LiveData.Channel ch) {
    String g = normalize(ch.group);
    return g.equals("liveevents") || g.equals("liveevent") || g.endsWith("liveevents");
  }
  Entry exact(LiveData.Channel ch) {
    Entry e = ids.get(idKey(ch.tvgId));
    if (e == null) e = names.get(normalize(ch.name));
    return e;
  }
  int category(LiveData.Channel ch) {
    Entry e = exact(ch); if (e != null) return e.category;
    String h = (ch.name + " " + ch.tvgId + " " + ch.group).toLowerCase(Locale.ROOT);
    h = Normalizer.normalize(h, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    if (has(h, "shopping|shop lc|qvc|hsn|jewelry")) return 8;
    if (has(h, "espanol|latino|international|regional|univision|telemundo|deportes|galavision|arabic|hindi|punjabi|francais|religio|faith")) return 7;
    if (has(h, "kids|children|cartoon|nick|disney|baby|toons")) return 4;
    if (has(h, "sports?|espn|nfl|nba|nhl|mlb|soccer|football|hockey|tennis|golf|racing|fanduel|bally")) return 3;
    if (has(h, "news|weather|cnn|cnbc|msnbc|ms now|bloomberg|cspan|c-span")) return 1;
    if (has(h, "music|mtv|vh1|radio|sirius|vevo|concert")) return 5;
    if (has(h, "movies?|cinema|hbo|starz|showtime|epix|mgm|premium")) return 6;
    if (has(h, "local|broadcast|affiliate") || has(ch.name.toLowerCase(Locale.ROOT), "abc|cbs|nbc|fox|pbs|cw|mytv")
        || ch.name.matches("(?i).*\\b[kw][a-z]{2,3}(?:[- .](?:tv|dt))?\\b.*")) return 0;
    if (has(h, "entertainment|comedy|drama|documentary|lifestyle|reality|cooking|discovery|history|crime|classic|family")) return 2;
    return 9;
  }
  static boolean has(String s, String pattern) { return java.util.regex.Pattern.compile("\\b(?:" + pattern + ")\\b").matcher(s).find(); }
  // Unknown members sit alongside the nearest family within their inferred cluster.
  int rank(LiveData.Channel ch, int category) {
    Entry e = exact(ch); if (e != null) return e.rank * 2;
    String n = normalize(ch.name);
    Entry nearest = null; int length = 0;
    for (Map.Entry<String, Entry> item : names.entrySet()) {
      String alias = item.getKey(); Entry candidate = item.getValue();
      if (candidate.category == category && alias.length() >= 3 && n.startsWith(alias)
          && (alias.length() > length || (alias.length() == length && nearest != null && candidate.rank < nearest.rank))) {
        nearest = candidate; length = alias.length();
      }
    }
    return nearest == null ? 90000 : nearest.rank * 2 + 1;
  }
  List<LiveData.Channel> sorted(List<LiveData.Channel> input, final int mode) {
    List<LiveData.Channel> out = new ArrayList<LiveData.Channel>(input);
    if (mode == 0) return out; // Precisely preserve playlist order.
    final Map<LiveData.Channel, Entry> positions = new IdentityHashMap<LiveData.Channel, Entry>();
    final Map<LiveData.Channel, String> labels = new IdentityHashMap<LiveData.Channel, String>();
    for (LiveData.Channel ch : out) {
      int c = category(ch);
      positions.put(ch, new Entry(c, rank(ch, c)));
      labels.put(ch, normalize(ch.name));
    }
    Collections.sort(out, new Comparator<LiveData.Channel>() {
      public int compare(LiveData.Channel a, LiveData.Channel b) {
        int cmp = Boolean.compare(events(a), events(b)); if (cmp != 0) return cmp;
        if (mode == 1) {
          Entry x = positions.get(a), y = positions.get(b);
          cmp = Integer.compare(x.category, y.category); if (cmp != 0) return cmp;
          cmp = Integer.compare(x.rank, y.rank); if (cmp != 0) return cmp;
        }
        return labels.get(a).compareTo(labels.get(b)); // Stable ties keep feed/slot order.
      }
    });
    return out;
  }
  static void show(final MainActivity a, final Runnable redraw) {
    new android.app.AlertDialog.Builder(a).setTitle("Guide channel order").setSingleChoiceItems(LABELS, mode(a),
      new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int which) {
        a.getSharedPreferences("k", 0).edit().putInt("liveGuideOrder", which).apply();
        d.dismiss();
        if (redraw != null) redraw.run(); else if ("livetv".equals(a.cur)) a.select("livetv");
      }}).setNegativeButton("Cancel", null).show();
  }
}
