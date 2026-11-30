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
      ChannelOrder loaded = new ChannelOrder();
      try (Reader r = new InputStreamReader(c.getAssets().open("satellite_order.tsv"), "UTF-8")) {
        loaded.read(r);
        if (loaded.names.isEmpty()) throw new IOException("Empty channel ordering table");
      } catch (IOException e) { throw new IllegalStateException("Channel ordering table unavailable", e); }
      bundled = loaded;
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
  static String text(String s) { return s == null ? "" : s; }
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
  /** Major cable networks, in numbering priority order. Premiums (HBO etc.) are intentionally not here, they live in the higher genre blocks. */
  static final String[] MAJORS = ("espn|espn2|cnn|foxnews|msnbc|cnbc|tnt|tbs|usa|usanetwork|fx|fxx|amc|hgtv|foodnetwork|food|discovery|discoverychannel|tlc|lifetime|ae|history|historychannel|comedycentral|mtv|vh1|nickelodeon|nick|cartoonnetwork|disneychannel|bravo|e|syfy|trutv|travelchannel|animalplanet|nationalgeographic|natgeo|fs1|nflnetwork|weatherchannel|cspan|paramountnetwork|freeform|hallmarkchannel|tvland|bet|oxygen|ifc|adultswim").split("[|]");
  static int major(LiveData.Channel ch) {
    String n = normalize(ch.name);
    for (int i = 0; i < MAJORS.length; i++) if (MAJORS[i].equals(n)) return i;
    return -1;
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
    String h = (text(ch.name) + " " + text(ch.tvgId) + " " + text(ch.group)).toLowerCase(Locale.ROOT);
    h = Normalizer.normalize(h, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    if (has(h, "shopping|shop lc|qvc|hsn|jewelry")) return 8;
    if (has(h, "espanol|latino|international|regional|univision|telemundo|deportes|galavision|arabic|hindi|punjabi|francais|religio|faith")) return 7;
    if (has(h, "kids|children|cartoon|nick|disney|baby|toons")) return 4;
    if (has(h, "sports?|espn|nfl|nba|nhl|mlb|soccer|football|hockey|tennis|golf|racing|fanduel|bally")) return 3;
    if (has(h, "news|weather|cnn|cnbc|msnbc|ms now|bloomberg|cspan|c-span")) return 1;
    if (has(h, "music|mtv|vh1|radio|sirius|vevo|concert")) return 5;
    if (has(h, "movies?|cinema|hbo|starz|showtime|epix|mgm|premium")) return 6;
    if (has(h, "local|broadcast|affiliate") || has(text(ch.name).toLowerCase(Locale.ROOT), "abc|cbs|nbc|fox|pbs|cw|mytv")
        || text(ch.name).matches("(?i).*\\b[kw][a-z]{2,3}(?:[- .](?:tv|dt))?\\b.*")) return 0;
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
  static final class Key {
    final LiveData.Channel channel;
    final int category, rank;
    final boolean event;
    final String label;
    Key(LiveData.Channel ch, int c, int r, boolean e, String n) {
      channel = ch; category = c; rank = r; event = e; label = n;
    }
  }
  static Comparator<Key> comparator(final int mode) {
    return new Comparator<Key>() { public int compare(Key a, Key b) {
      // Compare only immutable, precomputed values. Never inspect mutable
      // playlist metadata or run regex/alias matching from TimSort.
      if (a.event != b.event) return a.event ? 1 : -1;
      if (mode == 1) {
        if (a.category != b.category) return a.category < b.category ? -1 : 1;
        if (a.rank != b.rank) return a.rank < b.rank ? -1 : 1;
      }
      return a.label.compareTo(b.label);
    }};
  }
  List<Key> keys(List<LiveData.Channel> input, int mode) {
    List<Key> keys = new ArrayList<Key>(input.size());
    for (LiveData.Channel ch : input) {
      if (ch == null) continue;
      int c = mode == 1 ? category(ch) : 9;
      keys.add(new Key(ch, c, mode == 1 ? rank(ch, c) : 0, events(ch), normalize(ch.name)));
    }
    return keys;
  }
  List<LiveData.Channel> sorted(List<LiveData.Channel> input, final int mode) {
    if (mode == 0) return new ArrayList<LiveData.Channel>(input);
    List<Key> keys = keys(input, mode);
    Collections.sort(keys, comparator(mode));
    List<LiveData.Channel> out = new ArrayList<LiveData.Channel>(keys.size());
    for (Key key : keys) out.add(key.channel);
    return out;
  }
  static final class Result {
    final List<LiveData.Channel> channels;
    final String failure;
    Result(List<LiveData.Channel> c, String f) { channels = c; failure = f; }
  }
  static Result attempt(ChannelOrder order, List<LiveData.Channel> playlist, int mode) {
    try {
      return new Result(mode == 0 ? playlist : order.sorted(playlist, mode), "");
    } catch (RuntimeException | LinkageError failure) {
      // Keep original order, never a partially sorted list. Do not include
      // playlist metadata or stream URLs in failure reports.
      return new Result(playlist, failure.getClass().getSimpleName());
    }
  }
  static void show(final Context a, final Runnable redraw) {
    new OsdDialog.Builder(a).setTitle("Guide channel order").setSingleChoiceItems(LABELS, mode(a),
      new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int which) {
        a.getSharedPreferences("k", 0).edit().putInt("liveGuideOrder", which).apply();
        d.dismiss();
        if (redraw != null) redraw.run(); LauncherSync.changed(a);
      }}).setNegativeButton("Cancel", null).show();
  }
}
