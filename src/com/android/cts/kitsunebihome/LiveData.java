package com.android.cts.kitsunebihome;

import android.content.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.xmlpull.v1.*;
import android.util.Xml;
import org.json.*;

/** Live TV data: exactly SLOTS M3U/M3U8 playlists merged with XMLTV. */
public class LiveData {
  /** The single constant for the number of playlist slots (forks may change it here). */
  public static final int SLOTS = 3;

  public static class Channel { public String id, name, logo = "", group = "", url, tvgId = "", number = "", userAgent = "", referrer = ""; public int slot;
    final Map<String, String> headers = new LinkedHashMap<String, String>();
    final Map<String, String> options = new LinkedHashMap<String, String>();
    final Map<String, String> properties = new LinkedHashMap<String, String>();
    String warning = "";
    String playlistSource = "", guideConfiguration = "";
  }
  public static class Prog { public long start, stop; public String title = "", desc = ""; String source = ""; }

  public static final List<Channel> channels = Collections.synchronizedList(new ArrayList<Channel>());
  public static final Map<String, List<Prog>> progs = Collections.synchronizedMap(new HashMap<String, List<Prog>>());
  public static volatile String status = "";
  static volatile boolean loading, ready;
  static volatile String loadingStage = "Loading guide...";
  /** Real guide-load percent 0..100 from completed stages; -1 when not loading. */
  static volatile int loadPercent = -1;
  static void percent(int slot, int phase, int sub, int total) { loadPercent = GuideLoadProgress.percent(SLOTS, slot, phase, sub, total); }
  static final Object loadLock = new Object();
  static final List<Done> loadCallbacks = new ArrayList<Done>();
  static int configuration;


  /** Fresh disk state shared with :player, independent of Android's per-process preference cache. */
  static String lastTuned(Context c) {
    File f = new File(c.getFilesDir(), "live_last_channel");
    if (f.length() > 1026) return "";
    try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
      String id = in.readUTF();
      return in.read() == -1 && id.length() <= 256 ? id : "";
    } catch (IOException | RuntimeException ignored) { return ""; }
  }

  static void rememberTuned(Context c, Channel[] channels, int index) {
    if (channels == null || index < 0 || index >= channels.length || channels[index] == null) return;
    String id = channels[index].id; int count = 0;
    for (Channel ch : channels) if (ch != null && id != null && id.equals(ch.id)) count++;
    if (count == 1) rememberTuned(c, id);
  }

  /** Single player writer; same atomic temporary-file replacement as the guide cache. */
  static void rememberTuned(Context c, String id) {
    if (id == null || id.isEmpty() || id.length() > 256 || id.equals(lastTuned(c))) return;
    File temp = null;
    try {
      temp = File.createTempFile("live_last_channel", ".tmp", c.getFilesDir());
      try (FileOutputStream out = new FileOutputStream(temp); DataOutputStream data = new DataOutputStream(out)) {
        data.writeUTF(id); data.flush(); out.getFD().sync();
      }
      if (!temp.renameTo(new File(c.getFilesDir(), "live_last_channel"))) throw new IOException("Channel state rename failed");
    } catch (IOException | RuntimeException ignored) {
      // A failed write must not destroy the previous valid channel.
    } finally { if (temp != null && temp.exists()) temp.delete(); }
  }

  static SharedPreferences sp(Context c) { return c.getSharedPreferences("k", 0); }
  public static String m3u(Context c, int i) { return sp(c).getString("live_m3u_" + i, ""); }
  public static String epg(Context c, int i) { return sp(c).getString("live_epg_" + i, ""); }
  public static void setSlot(Context c, int i, String m, String e) { synchronized (loadLock) {
      SharedPreferences.Editor edit = sp(c).edit().putString("live_m3u_" + i, m.trim()).putString("live_epg_" + i, e.trim());
      // A durable invalidation, not an invented identity for pre-provenance caches.
      if (!m3u(c, i).equals(m.trim())) edit.putBoolean("live_legacy_changed_" + i, true);
      if (!epg(c, i).equals(e.trim())) edit.putBoolean("live_legacy_guide_changed_" + i, true);
      edit.apply();
      configuration++; ready = false;
    } }

  public static Set<String> favs(Context c) { return new HashSet<String>(sp(c).getStringSet("live_favs", new HashSet<String>())); }
  public static boolean toggleFav(Context c, String id) {
    Set<String> f = favs(c); boolean on = f.add(id); if (!on) f.remove(id);
    sp(c).edit().putStringSet("live_favs", f).apply(); return on;
  }

  static InputStream open(String u) throws IOException { return open(u, null); }
  static InputStream open(String u, String[] resolved) throws IOException {
    HttpURLConnection cn = (HttpURLConnection) new URL(u).openConnection();
    cn.setConnectTimeout(15000); cn.setReadTimeout(30000); cn.setInstanceFollowRedirects(true);
    cn.setRequestProperty("User-Agent", "KitsunebiHome/0.1");
    BufferedInputStream in = new BufferedInputStream(cn.getInputStream(), 65536);
    if (resolved != null) resolved[0] = cn.getURL().toExternalForm();
    in.mark(2); int a = in.read(), b = in.read(); in.reset();
    if (a == 0x1f && b == 0x8b) return new GZIPInputStream(in, 65536);
    return in;
  }

  /** Parse M3U text. Returns channels; epgUrls gets ordered guide-header candidates. */
  static List<Channel> parseM3u(Reader rd, int slot, List<String> epgUrls) throws IOException {
    return parseM3u(rd, slot, epgUrls, false);
  }
  static List<Channel> parseM3u(Reader rd, int slot, List<String> epgUrls, boolean strict) throws IOException {
    BufferedReader r = new BufferedReader(rd); List<Channel> out = new ArrayList<Channel>(); String l; Channel cur = null;
    while ((l = r.readLine()) != null) {
      l = l.trim(); if (l.length() == 0) continue;
      if (l.startsWith("#EXTM3U")) guideHeaders(l, epgUrls);
      else if (l.startsWith("#EXTINF")) {
        if (strict && cur != null) throw new IOException("Playlist entry missing URL");
        cur = new Channel(); cur.slot = slot; cur.tvgId = attr(l, "tvg-id"); cur.logo = attr(l, "tvg-logo"); cur.group = attr(l, "group-title"); cur.number = attr(l, "tvg-chno");
        int c = l.lastIndexOf(','); cur.name = c >= 0 ? l.substring(c + 1).trim() : attr(l, "tvg-name");
        if (cur.name.length() == 0) cur.name = attr(l, "tvg-name");
      } else if (l.regionMatches(true, 0, "#EXTVLCOPT:", 0, 11) && cur != null) {
        String opt = l.substring(11); int eq = opt.indexOf('=');
        String key = (eq < 0 ? opt : opt.substring(0, eq)).trim().toLowerCase(Locale.US);
        String val = PlaybackRequest.header(eq < 0 ? "" : opt.substring(eq + 1));
        if (key.matches("[a-z][a-z0-9-]{0,63}") && cur.options.size() < 64) cur.options.put(key, val);
        if (key.equals("http-user-agent")) cur.userAgent = val;
        if (key.equals("http-referrer") || key.equals("http-referer")) cur.referrer = val;
      } else if (l.startsWith("#EXTHTTP:") && cur != null) {
        PlaybackRequest.parseHttpJson(l.substring(9), cur);
      } else if (l.startsWith("#KODIPROP:") && cur != null) {
        String prop = l.substring(10); int eq = prop.indexOf('=');
        if (eq > 0) {
          String key = prop.substring(0, eq).trim().toLowerCase(Locale.US), value = PlaybackRequest.header(prop.substring(eq + 1));
          if (key.matches("[a-z][a-z0-9_.-]{0,100}") && cur.properties.size() < 64) {
            cur.properties.put(key, value);
            if (key.endsWith("stream_headers") || key.endsWith("manifest_headers")) PlaybackRequest.parseHeaderPairs(value, cur.headers);
          }
        }
      } else if (!l.startsWith("#") && cur != null) {
        cur.url = l; cur.id = Integer.toHexString((slot + "|" + (cur.tvgId.length() > 0 ? cur.tvgId : cur.name) + "|" + l).hashCode());
        if (cur.name.length() == 0) cur.name = l; out.add(cur); cur = null;
      } else if (strict && !l.startsWith("#")) throw new IOException("Playlist URL missing entry");
    }
    if (strict && cur != null) throw new IOException("Truncated playlist entry");
    return out;
  }
  // Exact attribute boundaries prevent e.g. not-url-tvg from becoming a network request.
  // Preserve attribute and comma-list order, including single quotes and unquoted values.
  private static final java.util.regex.Pattern GUIDE_HEADER = java.util.regex.Pattern.compile(
      "\\G\\s+([a-zA-Z0-9_.-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"']+))",
      java.util.regex.Pattern.CASE_INSENSITIVE);
  static void guideHeaders(String header, List<String> urls) {
    java.util.regex.Matcher match = GUIDE_HEADER.matcher(header.substring("#EXTM3U".length()));
    while (match.find()) {
      if (!match.group(1).equalsIgnoreCase("url-tvg") && !match.group(1).equalsIgnoreCase("x-tvg-url")) continue;
      String value = match.group(2) != null ? match.group(2) : match.group(3) != null ? match.group(3) : match.group(4);
      for (String part : value.split(",")) if (!part.trim().isEmpty()) urls.add(part.trim());
    }
  }

  /** Empty M3U is authoritative only with a complete M3U header. HTML/error bodies are failures. */
  static List<Channel> parsePlaylist(Reader input, int slot, List<String> epgs) throws IOException {
    BufferedReader reader = new BufferedReader(input);
    String first;
    do { first = reader.readLine(); } while (first != null && first.trim().isEmpty());
    if (first == null || !first.replace("\uFEFF", "").trim().matches("#EXTM3U(?:\\s.*)?"))
      throw new IOException("Not an M3U playlist");
    final Reader header = new StringReader(first.replace("\uFEFF", "") + "\n");
    Reader replay = new Reader() {
      boolean readingHeader = true;
      public int read(char[] buffer, int offset, int length) throws IOException {
        if (readingHeader) { int n = header.read(buffer, offset, length); if (n != -1) return n; readingHeader = false; }
        return reader.read(buffer, offset, length);
      }
      public void close() throws IOException { reader.close(); }
    };
    return parseM3u(replay, slot, epgs, true);
  }

  static String sourceKey(String value) {
    try {
      byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));
      StringBuilder result = new StringBuilder();
      for (byte b : digest) result.append(String.format(Locale.US, "%02x", b & 255));
      return result.toString();
    } catch (java.security.NoSuchAlgorithmException | UnsupportedEncodingException impossible) { throw new IllegalStateException(impossible); }
  }

  static void addProgram(Map<String, List<Prog>> programs, String id, Prog program) {
    List<Prog> list = programs.get(id);
    if (list == null) { list = new ArrayList<Prog>(); programs.put(id, list); }
    for (Prog existing : list) if (existing.start == program.start && existing.stop == program.stop
        && existing.title.equals(program.title) && existing.source.equals(program.source)) return;
    list.add(program);
  }

  static String attr(String line, String k) {
    int i = line.indexOf(k + "=\""); if (i < 0) return ""; i += k.length() + 2; int j = line.indexOf('"', i); return j < 0 ? "" : line.substring(i, j);
  }

  static long ptime(String s) {
    try {
      s = s.trim(); SimpleDateFormat f;
      if (s.length() > 14) f = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US); else { f = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US); f.setTimeZone(TimeZone.getTimeZone("UTC")); }
      return f.parse(s).getTime();
    } catch (Exception e) { return 0; }
  }

  /** Streaming XMLTV parse keeping only programmes near now. nameMap: lowercase display-name -> xmltv channel id. */
  static void parseXmltv(InputStream in, Map<String, List<Prog>> out, Map<String, String> nameMap) throws Exception {
    XmlPullParser p = Xml.newPullParser(); p.setInput(in, null);
    long now = System.currentTimeMillis(), lo = now - 2 * 3600000L, hi = now + 36 * 3600000L;
    String curCh = null; Prog cp = null; String tag = null; boolean root = false, rootClosed = false;
    for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
      if (ev == XmlPullParser.START_TAG) {
        tag = p.getName();
        if (rootClosed) throw new IOException("Content after XMLTV root");
        if (!root) { if (!tag.equals("tv") || p.getDepth() != 1) throw new IOException("Not XMLTV"); root = true; }
        if (tag.equals("channel")) curCh = p.getAttributeValue(null, "id");
        else if (tag.equals("programme")) {
          cp = new Prog(); cp.start = ptime(p.getAttributeValue(null, "start")); cp.stop = ptime(p.getAttributeValue(null, "stop")); curCh = p.getAttributeValue(null, "channel");
          if (cp.stop < lo || cp.start > hi || cp.stop <= cp.start) cp = null;
        } else if (tag.equals("display-name") && curCh != null && cp == null) { String n = p.nextText(); nameMap.put(n.trim().toLowerCase(Locale.US), curCh); tag = null; }
        else if (cp != null && (tag.equals("title") || tag.equals("desc"))) { String t = p.nextText(); if (tag.equals("title") && cp.title.length() == 0) cp.title = t; else if (tag.equals("desc")) cp.desc = t; tag = null; }
      } else if (ev == XmlPullParser.END_TAG) {
        if (p.getDepth() == 1 && p.getName().equals("tv")) rootClosed = true;
        if (p.getName().equals("programme") && cp != null && curCh != null) { List<Prog> l = out.get(curCh); if (l == null) { l = new ArrayList<Prog>(); out.put(curCh, l); } l.add(cp); cp = null; }
        if (p.getName().equals("channel")) curCh = null;
      }
    }
    // Some pull parsers report END_DOCUMENT on truncated input without throwing.
    if (!root || !rootClosed) throw new IOException("Incomplete XMLTV document");
  }

  public interface Done { void done(); }
  public interface Progress extends Done { void progress(String stage); }

  static void stage(String text) {
    final List<Done> callbacks;
    synchronized (loadLock) { loadingStage = text; callbacks = new ArrayList<Done>(loadCallbacks); }
    for (Done cb : callbacks) if (cb instanceof Progress) {
      try { ((Progress) cb).progress(text); } catch (RuntimeException ignored) {}
    }
  }

  /** Joins an in-flight load. Publish only after every playlist and XMLTV stage
   * has finished; disk cache alone is never a fully prepared guide. */
  public static void load(final Context ctx, final Done cb) {
    final Context app = ctx.getApplicationContext();
    final int version;
    final String[] playlists = new String[SLOTS], guides = new String[SLOTS];
    synchronized (loadLock) {
      if (cb != null) loadCallbacks.add(cb);
      if (loading) return;
      loading = true; ready = false; version = configuration;
      for (int i = 0; i < SLOTS; i++) { playlists[i] = m3u(ctx, i); guides[i] = epg(ctx, i); }
    }
    new Thread(new Runnable() { public void run() {
      List<Channel> all = new ArrayList<Channel>();
      Map<String, List<Prog>> merged = new HashMap<String, List<Prog>>();
      StringBuilder st = new StringBuilder();
      boolean retry;
      try {
        stage("Loading guide...");
        synchronized (loadLock) { if (version == configuration) loadCache(app); }
        List<Channel> previous;
        Map<String, List<Prog>> previousPrograms = new HashMap<String, List<Prog>>();
        synchronized (channels) { previous = new ArrayList<Channel>(channels); }
        Map<String, Channel> previousById = new HashMap<String, Channel>();
        for (Channel channel : previous) previousById.put(channel.id, channel);
        synchronized (progs) { for (Map.Entry<String, List<Prog>> entry : progs.entrySet())
          previousPrograms.put(entry.getKey(), new ArrayList<Prog>(entry.getValue())); }

        int configured = 0, successful = 0;
        for (int i = 0; i < SLOTS; i++) {
          percent(i, GuideLoadProgress.PLAYLIST, 0, 0); stage("Playlist " + (i + 1) + "/" + SLOTS + (playlists[i].isEmpty() ? " (not configured)" : ""));
          if (playlists[i].isEmpty()) continue;
          configured++;
          String source = sourceKey(playlists[i]), guideConfig = sourceKey(guides[i]);
          List<String> epgs = new ArrayList<String>();
          List<Channel> slotChannels;
          String[] playlistBase = {playlists[i]};
          try (InputStream in = open(playlists[i], playlistBase)) {
            slotChannels = parsePlaylist(new InputStreamReader(in, "UTF-8"), i, epgs);
            for (Channel channel : slotChannels) { channel.playlistSource = source; channel.guideConfiguration = guideConfig; }
            st.append("Slot ").append(i + 1).append(": ").append(slotChannels.size()).append(" channels. ");
          } catch (Exception | LinkageError failure) {
            st.append("Slot ").append(i + 1).append(" playlist failed: ").append(failure.getClass().getSimpleName()).append(". ");
            for (Channel channel : previous) if (channel.slot == i && source.equals(channel.playlistSource)) {
              all.add(channel);
              if (guideConfig.equals(channel.guideConfiguration) && previousPrograms.containsKey(channel.id))
                merged.put(channel.id, previousPrograms.get(channel.id));
            }
            continue;
          }
          successful++;
          all.addAll(slotChannels);
          // The primary is retried on EVERY refresh; never rewrite the user's saved setting.
          List<String> candidates = new ArrayList<String>();
          int primaryCount = guides[i].trim().isEmpty() ? 0 : 1;
          if (primaryCount != 0) candidates.add(guides[i]);
          for (String header : epgs) {
            // RFC URL resolution uses the actual playlist response URL after redirects.
            try { candidates.add(new URL(new URL(playlistBase[0]), header).toExternalForm()); }
            catch (MalformedURLException invalid) { candidates.add(header); }
          }
          epgs = candidates;
          // A malformed or truncated XMLTV document is never a successful partial update.
          Set<String> failedGuides = new HashSet<String>();
          Map<String, List<Prog>> slotPrograms = new HashMap<String, List<Prog>>();
          Set<String> attempted = new HashSet<String>();
          boolean guideLoaded = false;
          if (epgs.isEmpty()) st.append("Slot ").append(i + 1).append(" guide header unavailable. ");
          for (int j = 0; j < epgs.size(); j++) {
            percent(i, GuideLoadProgress.XMLTV, j, epgs.size()); stage("XMLTV slot " + (i + 1) + "/" + SLOTS + " (" + (j + 1) + "/" + epgs.size() + ")");
            String guideSource = sourceKey(epgs.get(j));
            if (!attempted.add(guideSource)) continue;
            String kind = j < primaryCount ? "user" : "header";
            Map<String, List<Prog>> pr = new HashMap<String, List<Prog>>();
            Map<String, String> names = new HashMap<String, String>();
            try {
              try (InputStream in = open(epgs.get(j))) { parseXmltv(in, pr, names); }
              // A valid but empty (or wholly out-of-window) feed must not erase last-good listings.
              if (pr.isEmpty()) throw new IOException("Empty XMLTV");
              Map<String, List<Prog>> matched = new HashMap<String, List<Prog>>();
              for (Channel channel : slotChannels) {
                String key = !channel.tvgId.isEmpty() && pr.containsKey(channel.tvgId) ? channel.tvgId : names.get(channel.name.toLowerCase(Locale.US));
                List<Prog> found = key == null ? null : pr.get(key);
                if (found != null) for (Prog program : found) {
                  program.source = guideSource;
                  addProgram(matched, channel.id, program);
                }
              }
              if (matched.isEmpty()) throw new IOException("No matching XMLTV programmes");
              slotPrograms.putAll(matched);
              st.append("Slot ").append(i + 1).append(" guide ").append(kind).append(" loaded. ");
              guideLoaded = true;
              break; // Ordered alternatives, not additive feeds. Only validated nonzero XMLTV wins.
            } catch (Exception | LinkageError failure) {
              failedGuides.add(guideSource);
              // Exception messages and source URLs can contain credentials; report neither.
              st.append("Slot ").append(i + 1).append(" guide ").append(kind).append(" failed: ")
                  .append(failure.getClass().getSimpleName()).append(". ");
            }
          }
          for (Channel channel : slotChannels) {
            List<Prog> old = previousPrograms.get(channel.id);
            Channel prior = previousById.get(channel.id);
            boolean sameSource = prior != null && source.equals(prior.playlistSource)
                && guideConfig.equals(prior.guideConfiguration);
            if (!guideLoaded && sameSource && old != null) for (Prog program : old)
              if (failedGuides.contains(program.source)) addProgram(slotPrograms, channel.id, program);
          }
          merged.putAll(slotPrograms);
        }
        boolean preserveLegacyCache = false;
        if (configured > 0 && successful == 0) {
          for (Channel channel : previous) if (channel.playlistSource.isEmpty() && channel.slot >= 0 && channel.slot < SLOTS
              && !playlists[channel.slot].isEmpty() && !sp(app).getBoolean("live_legacy_changed_" + channel.slot, false)) {
            all.add(channel); preserveLegacyCache = true;
            if (!sp(app).getBoolean("live_legacy_guide_changed_" + channel.slot, false) && previousPrograms.containsKey(channel.id))
              merged.put(channel.id, previousPrograms.get(channel.id));
          }
          if (preserveLegacyCache) st.append("Showing legacy cache; source identity unverified. ");
        }
        loadPercent = GuideLoadProgress.percent(SLOTS, 0, GuideLoadProgress.MATCH, 0, 0); stage("Matching guide programs...");
        for (List<Prog> list : merged.values()) Collections.sort(list, new Comparator<Prog>() {
          public int compare(Prog a, Prog b) { return a.start < b.start ? -1 : a.start > b.start ? 1 : 0; }
        });
        stage("Saving guide...");
        synchronized (loadLock) {
          // Configuration edited while loading: don't publish stale results.
          if (version == configuration) {
            assignNumbers(app, all);
            synchronized (channels) { channels.clear(); channels.addAll(all); }
            synchronized (progs) { progs.clear(); progs.putAll(merged); }
            status = st.toString();
            loadPercent = GuideLoadProgress.percent(SLOTS, 0, GuideLoadProgress.SAVE, 0, 0);
            // Do not rewrite an inherited cache as though its source provenance had been verified.
            if (!preserveLegacyCache) saveCache(app);
          }
        }
      } catch (RuntimeException | LinkageError failure) {
        status = "Guide loading failed: " + failure.getClass().getSimpleName();
      } finally {
        final List<Done> callbacks;
        synchronized (loadLock) {
          retry = version != configuration;
          loading = false; ready = !retry; loadPercent = -1;
          callbacks = retry ? Collections.<Done>emptyList() : new ArrayList<Done>(loadCallbacks);
          if (!retry) loadCallbacks.clear();
        }
        if (retry) { load(app, null); }
        else for (Done done : callbacks) { try { done.done(); } catch (RuntimeException ignored) {} }
      }
    }}, "KitsunebiGuideLoad").start();
  }

  public static Prog[] nowNext(String chId, long t) {
    List<Prog> l = progs.get(chId); Prog n = null, x = null; if (l == null) return new Prog[]{null, null};
    synchronized (progs) { for (Prog p : l) { if (p.start <= t && p.stop > t) n = p; else if (p.start > t && (x == null || p.start < x.start)) x = p; } }
    return new Prog[]{n, x};
  }
  public static String nowNextText(Context context, String chId) {
    Prog[] nn = nowNext(chId, System.currentTimeMillis()); SimpleDateFormat f = ClockFormat.timeFormatter(context);
    String s = nn[0] != null ? "Now: " + nn[0].title : "Now: no info"; if (nn[1] != null) s += "  |  Next " + f.format(new Date(nn[1].start)) + ": " + nn[1].title; return s;
  }

  // Shared with the dedicated player process. Replace only complete UTF-8 snapshots.
  static final long MAX_CACHE_BYTES = 64L * 1024 * 1024;
  static final int MAX_PROGRAMS = 4096;
  static synchronized void saveCache(Context c) {
    File temp = null;
    try {
      temp = File.createTempFile("live_cache", ".tmp", c.getFilesDir());
      try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(temp), "UTF-8"))) {
        synchronized (channels) { for (Channel ch : channels) {
          String line = t(ch.id) + "\t" + ch.slot + "\t" + t(ch.name) + "\t" + t(ch.logo) + "\t" + t(ch.group) + "\t" + t(ch.tvgId) + "\t" + t(ch.url) + "\t" + t(ch.number) + "\t" + t(ch.userAgent) + "\t" + t(ch.referrer) + "\t" + metadata(ch) + "\t" + programSnapshot(ch.id) + "\t" + t(ch.playlistSource) + "\t" + t(ch.guideConfiguration);
          if (line.length() > 4 * 1024 * 1024) throw new IOException("Guide cache row too large");
          w.write(line);
          w.newLine();
          // Flush also exposes disk-full errors; never replace a valid cache on failure.
          w.flush();
          if (temp.length() > MAX_CACHE_BYTES) throw new IOException("Guide cache too large");
        } }
      }
      if (!temp.renameTo(new File(c.getFilesDir(), "live_cache.tsv"))) throw new IOException("Guide cache rename failed");
    } catch (Exception ignored) {
    } finally { if (temp != null && temp.exists()) temp.delete(); }
  }
  static String programSnapshot(String id) throws JSONException, IOException {
    JSONArray result = new JSONArray();
    synchronized (progs) {
      List<Prog> list = progs.get(id);
      if (list != null) {
        if (list.size() > MAX_PROGRAMS) throw new IOException("Too many cached programs");
        for (Prog p : list) {
          if (p == null || p.stop <= p.start) continue;
          if (p.title != null && p.title.length() > 4096) throw new IOException("Program title too long");
          JSONArray entry = new JSONArray();
          entry.put(p.start); entry.put(p.stop); entry.put(p.title == null ? "" : p.title); entry.put(p.source);
          // Descriptions are optional. Omit them to bound the cross-process snapshot.
          result.put(entry);
        }
      }
    }
    return result.toString();
  }
  static List<Prog> readPrograms(String json) throws JSONException {
    JSONArray array = new JSONArray(json);
    if (array.length() > MAX_PROGRAMS) throw new JSONException("Too many cached programs");
    List<Prog> result = new ArrayList<Prog>();
    for (int i = 0; i < array.length(); i++) {
      JSONArray entry = array.getJSONArray(i);
      Prog p = new Prog(); p.start = entry.getLong(0); p.stop = entry.getLong(1);
      p.title = entry.getString(2);
      if (entry.length() >= 4) p.source = entry.getString(3);
      if (p.title.length() > 4096 || p.stop <= p.start) continue;
      result.add(p);
    }
    return result;
  }
  static String metadata(Channel ch) {
    try { JSONObject obj = new JSONObject();
      obj.put("headers", new JSONObject(ch.headers)); obj.put("options", new JSONObject(ch.options));
      obj.put("properties", new JSONObject(ch.properties)); obj.put("warning", ch.warning); return obj.toString();
    } catch (JSONException ex) { return "{}"; }
  }
  static void readMetadata(String json, Channel ch) {
    try {
      JSONObject obj = new JSONObject(json);
      readMap(obj.optJSONObject("headers"), ch.headers); readMap(obj.optJSONObject("options"), ch.options);
      readMap(obj.optJSONObject("properties"), ch.properties); ch.warning = PlaybackRequest.header(obj.optString("warning", ""));
    } catch (JSONException ignored) { ch.warning = "invalid cached channel options"; }
  }
  static void readMap(JSONObject obj, Map<String, String> out) {
    if (obj == null) return;
    Iterator<String> keys = obj.keys();
    while (keys.hasNext() && out.size() < 64) {
      String key = keys.next(); Object value = obj.opt(key);
      if (key.length() <= 100 && value instanceof String) out.put(key, PlaybackRequest.header((String) value));
    }
  }
  static String t(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\r', ' ').replace('\n', ' '); }
  public static synchronized void loadCache(Context c) {
    if (!channels.isEmpty()) return;
    File cache = new File(c.getFilesDir(), "live_cache.tsv");
    if (cache.length() > MAX_CACHE_BYTES) return;
    List<Channel> loaded = new ArrayList<Channel>();
    Map<String, List<Prog>> programs = new HashMap<String, List<Prog>>();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(cache), "UTF-8"))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (line.length() > 4 * 1024 * 1024) return;
        String[] f = line.split("\t", -1); if (f.length < 7) continue;
        Channel ch = new Channel(); ch.id = f[0]; ch.slot = Integer.parseInt(f[1]);
        ch.name = f[2]; ch.logo = f[3]; ch.group = f[4]; ch.tvgId = f[5]; ch.url = f[6];
        if (f.length >= 10) { ch.number = f[7]; ch.userAgent = PlaybackRequest.header(f[8]); ch.referrer = PlaybackRequest.header(f[9]); }
        if (f.length >= 11) readMetadata(f[10], ch);
        if (f.length >= 12) {
          try { programs.put(ch.id, readPrograms(f[11])); } catch (JSONException ignored) {}
        }
        if (f.length >= 14) { ch.playlistSource = f[12]; ch.guideConfiguration = f[13]; }
        if (ch.slot < 0 || ch.slot >= SLOTS || m3u(c, ch.slot).isEmpty()) { programs.remove(ch.id); continue; }
        if (ch.playlistSource.isEmpty()) {
          if (sp(c).getBoolean("live_legacy_changed_" + ch.slot, false)) { programs.remove(ch.id); continue; }
          if (sp(c).getBoolean("live_legacy_guide_changed_" + ch.slot, false)) programs.remove(ch.id);
        } else {
          if (!sourceKey(m3u(c, ch.slot)).equals(ch.playlistSource)) { programs.remove(ch.id); continue; }
          if (!sourceKey(epg(c, ch.slot)).equals(ch.guideConfiguration)) programs.remove(ch.id);
        }
        loaded.add(ch);
      }
      synchronized (progs) { progs.putAll(programs); }
      assignNumbers(c, loaded);
      channels.addAll(loaded);
    } catch (Exception ignored) {}
  }
  /** Canonical numbers: 1-based position in Satellite order over the whole playlist, independent of guide display sort. Not provider numbers. */
  static void assignNumbers(Context c, List<Channel> all) {
    ChannelOrder o; List<Channel> order;
    try { o = ChannelOrder.bundled(c); order = o.sorted(all, 1); } catch (RuntimeException | LinkageError e) { o = null; order = all; }
    // Majors first within their block, by network priority; everyone else keeps satellite order.
    List<Channel> majors = new ArrayList<Channel>(), rest = new ArrayList<Channel>();
    for (Channel ch : order) { if (o != null && !ChannelOrder.events(ch) && ChannelOrder.major(ch) >= 0) majors.add(ch); else rest.add(ch); }
    final int[] mi = new int[majors.size()]; final Map<Channel, Integer> mrank = new java.util.IdentityHashMap<Channel, Integer>();
    for (Channel ch : majors) mrank.put(ch, ChannelOrder.major(ch));
    java.util.Collections.sort(majors, new java.util.Comparator<Channel>() { public int compare(Channel a, Channel b) { return mrank.get(a) - mrank.get(b); }});
    List<Channel> seq = new ArrayList<Channel>(majors); seq.addAll(rest);
    int n = seq.size(); int[] cats = new int[n]; boolean[] ev = new boolean[n];
    List<String> raw = new ArrayList<String>(), fb = new ArrayList<String>();
    for (int i = 0; i < n; i++) {
      Channel ch = seq.get(i); raw.add(ch.id); fb.add(ch.name + "|" + ch.tvgId);
      ev[i] = o != null && ChannelOrder.events(ch);
      cats[i] = o == null ? 9 : (i < majors.size() ? ChannelNumbers.MAJOR : o.category(ch));
    }
    List<String> ids = ChannelNumbers.keys(raw, fb);
    android.content.SharedPreferences sp = c.getSharedPreferences("k", 0);
    int ver = sp.getInt("chanNumVer", 0);
    Map<String, Integer> stored = ChannelNumbers.storedFor(sp.getString("chanNumbers", null), ver);
    Map<String, Integer> now = ChannelNumbers.assign(ids, cats, ev, stored);
    // Keep numbers of channels temporarily absent so they come back with the same number.
    Map<String, Integer> keep = new HashMap<String, Integer>(stored); keep.putAll(now);
    // Absent channels must not hold numbers a present channel just took.
    // Single atomic commit. If it fails the old registry and version stay untouched and the same deterministic result is retried next load.
    if (ver != ChannelNumbers.VERSION || !keep.equals(stored)) {
      boolean saved = sp.edit().putString("chanNumbers", ChannelNumbers.format(keep)).putInt("chanNumVer", ChannelNumbers.VERSION).commit();
      if (!saved) android.util.Log.w("KitsunebiHome", "channel number registry not saved");
    }
    for (int i = 0; i < n; i++) seq.get(i).number = Integer.toString(now.get(ids.get(i)));
  }
  public static Channel byId(String id) { synchronized (channels) { for (Channel c : channels) if (c.id.equals(id)) return c; } return null; }
}
