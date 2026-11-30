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
  }
  public static class Prog { public long start, stop; public String title = "", desc = ""; }

  public static final List<Channel> channels = Collections.synchronizedList(new ArrayList<Channel>());
  public static final Map<String, List<Prog>> progs = Collections.synchronizedMap(new HashMap<String, List<Prog>>());
  public static volatile String status = "";

  static SharedPreferences sp(Context c) { return c.getSharedPreferences("k", 0); }
  public static String m3u(Context c, int i) { return sp(c).getString("live_m3u_" + i, ""); }
  public static String epg(Context c, int i) { return sp(c).getString("live_epg_" + i, ""); }
  public static void setSlot(Context c, int i, String m, String e) { sp(c).edit().putString("live_m3u_" + i, m.trim()).putString("live_epg_" + i, e.trim()).apply(); }

  public static Set<String> favs(Context c) { return new HashSet<String>(sp(c).getStringSet("live_favs", new HashSet<String>())); }
  public static boolean toggleFav(Context c, String id) {
    Set<String> f = favs(c); boolean on = f.add(id); if (!on) f.remove(id);
    sp(c).edit().putStringSet("live_favs", f).apply(); return on;
  }

  static InputStream open(String u) throws IOException {
    HttpURLConnection cn = (HttpURLConnection) new URL(u).openConnection();
    cn.setConnectTimeout(15000); cn.setReadTimeout(30000); cn.setInstanceFollowRedirects(true);
    cn.setRequestProperty("User-Agent", "KitsunebiHome/0.1");
    BufferedInputStream in = new BufferedInputStream(cn.getInputStream(), 65536);
    in.mark(2); int a = in.read(), b = in.read(); in.reset();
    if (a == 0x1f && b == 0x8b) return new GZIPInputStream(in, 65536);
    return in;
  }

  /** Parse M3U text. Returns channels; epgUrls gets url-tvg values. */
  static List<Channel> parseM3u(Reader rd, int slot, List<String> epgUrls) throws IOException {
    BufferedReader r = new BufferedReader(rd); List<Channel> out = new ArrayList<Channel>(); String l; Channel cur = null;
    while ((l = r.readLine()) != null) {
      l = l.trim(); if (l.length() == 0) continue;
      if (l.startsWith("#EXTM3U")) { String t = attr(l, "url-tvg"); if (t.length() == 0) t = attr(l, "x-tvg-url"); for (String s : t.split(",")) if (s.trim().length() > 0) epgUrls.add(s.trim()); }
      else if (l.startsWith("#EXTINF")) {
        cur = new Channel(); cur.slot = slot; cur.tvgId = attr(l, "tvg-id"); cur.logo = attr(l, "tvg-logo"); cur.group = attr(l, "group-title"); cur.number = attr(l, "tvg-chno");
        int c = l.lastIndexOf(','); cur.name = c >= 0 ? l.substring(c + 1).trim() : attr(l, "tvg-name");
        if (cur.name.length() == 0) cur.name = attr(l, "tvg-name");
      } else if (l.startsWith("#EXTVLCOPT:") && cur != null) {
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
      }
    }
    return out;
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
    String curCh = null; Prog cp = null; String tag = null;
    for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
      if (ev == XmlPullParser.START_TAG) {
        tag = p.getName();
        if (tag.equals("channel")) curCh = p.getAttributeValue(null, "id");
        else if (tag.equals("programme")) {
          cp = new Prog(); cp.start = ptime(p.getAttributeValue(null, "start")); cp.stop = ptime(p.getAttributeValue(null, "stop")); curCh = p.getAttributeValue(null, "channel");
          if (cp.stop < lo || cp.start > hi || cp.stop <= cp.start) cp = null;
        } else if (tag.equals("display-name") && curCh != null && cp == null) { String n = p.nextText(); nameMap.put(n.trim().toLowerCase(Locale.US), curCh); tag = null; }
        else if (cp != null && (tag.equals("title") || tag.equals("desc"))) { String t = p.nextText(); if (tag.equals("title") && cp.title.length() == 0) cp.title = t; else if (tag.equals("desc")) cp.desc = t; tag = null; }
      } else if (ev == XmlPullParser.END_TAG) {
        if (p.getName().equals("programme") && cp != null && curCh != null) { List<Prog> l = out.get(curCh); if (l == null) { l = new ArrayList<Prog>(); out.put(curCh, l); } l.add(cp); cp = null; }
        if (p.getName().equals("channel")) curCh = null;
      }
    }
  }

  public interface Done { void done(); }

  /** Loads all slots on a background thread; calls back on that thread. */
  public static void load(final Context ctx, final Done cb) {
    new Thread(new Runnable() { public void run() {
      List<Channel> all = new ArrayList<Channel>(); Map<String, List<Prog>> pr = new HashMap<String, List<Prog>>(); Map<String, String> names = new HashMap<String, String>();
      StringBuilder st = new StringBuilder();
      for (int i = 0; i < SLOTS; i++) {
        String m = m3u(ctx, i); if (m.length() == 0) continue;
        List<String> epgs = new ArrayList<String>();
        try { InputStream in = open(m); List<Channel> l = parseM3u(new InputStreamReader(in, "UTF-8"), i, epgs); in.close(); all.addAll(l); st.append("Slot " + (i + 1) + ": " + l.size() + " channels. "); }
        catch (Throwable e) { st.append("Slot " + (i + 1) + " playlist failed: " + e.getClass().getSimpleName() + ". "); }
        String e = epg(ctx, i); if (e.length() > 0) { epgs.clear(); epgs.add(e); }
        for (String u : epgs) { try { InputStream in = open(u); parseXmltv(in, pr, names); in.close(); } catch (Throwable x) { st.append("Slot " + (i + 1) + " guide failed: " + x.getClass().getSimpleName() + ". "); } }
      }
      Map<String, List<Prog>> merged = new HashMap<String, List<Prog>>();
      for (Channel c : all) {
        String key = c.tvgId.length() > 0 && pr.containsKey(c.tvgId) ? c.tvgId : names.get(c.name.toLowerCase(Locale.US));
        if (key != null && pr.containsKey(key)) { List<Prog> l = new ArrayList<Prog>(pr.get(key)); Collections.sort(l, new Comparator<Prog>() { public int compare(Prog a, Prog b) { return a.start < b.start ? -1 : a.start > b.start ? 1 : 0; }}); merged.put(c.id, l); }
      }
      synchronized (channels) { channels.clear(); channels.addAll(all); }
      synchronized (progs) { progs.clear(); progs.putAll(merged); }
      status = st.toString(); saveCache(ctx); if (cb != null) cb.done();
    }}).start();
  }

  public static Prog[] nowNext(String chId, long t) {
    List<Prog> l = progs.get(chId); Prog n = null, x = null; if (l == null) return new Prog[]{null, null};
    synchronized (progs) { for (Prog p : l) { if (p.start <= t && p.stop > t) n = p; else if (p.start > t && (x == null || p.start < x.start)) x = p; } }
    return new Prog[]{n, x};
  }
  public static String nowNextText(String chId) {
    Prog[] nn = nowNext(chId, System.currentTimeMillis()); SimpleDateFormat f = new SimpleDateFormat("h:mm a", Locale.US);
    String s = nn[0] != null ? "Now: " + nn[0].title : "Now: no info"; if (nn[1] != null) s += "  |  Next " + f.format(new Date(nn[1].start)) + ": " + nn[1].title; return s;
  }

  // channel list cache so deep links (preview channel) can resolve a channel id without a network round trip
  static void saveCache(Context c) {
    try { PrintWriter w = new PrintWriter(new OutputStreamWriter(new FileOutputStream(new File(c.getFilesDir(), "live_cache.tsv")), "UTF-8"));
      synchronized (channels) { for (Channel ch : channels) w.println(ch.id + "\t" + ch.slot + "\t" + t(ch.name) + "\t" + t(ch.logo) + "\t" + t(ch.group) + "\t" + t(ch.tvgId) + "\t" + t(ch.url) + "\t" + t(ch.number) + "\t" + t(ch.userAgent) + "\t" + t(ch.referrer) + "\t" + metadata(ch)); }
      w.close(); } catch (Exception e) {}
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
  static String t(String s) { return s.replace('\t', ' ').replace('\r', ' ').replace('\n', ' '); }
  public static void loadCache(Context c) {
    if (!channels.isEmpty()) return;
    try { BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(new File(c.getFilesDir(), "live_cache.tsv")), "UTF-8")); String l; List<Channel> o = new ArrayList<Channel>();
      while ((l = r.readLine()) != null) { String[] f = l.split("\t", -1); if (f.length < 7) continue; Channel ch = new Channel(); ch.id = f[0]; ch.slot = Integer.parseInt(f[1]); ch.name = f[2]; ch.logo = f[3]; ch.group = f[4]; ch.tvgId = f[5]; ch.url = f[6]; if (f.length >= 10) { ch.number = f[7]; ch.userAgent = PlaybackRequest.header(f[8]); ch.referrer = PlaybackRequest.header(f[9]); } if (f.length >= 11) readMetadata(f[10], ch); o.add(ch); }
      r.close(); channels.addAll(o); } catch (Exception e) {}
  }
  public static Channel byId(String id) { synchronized (channels) { for (Channel c : channels) if (c.id.equals(id)) return c; } return null; }
}
