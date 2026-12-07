package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;

/**
 * Learned per-channel buffer target, stream rate and per-host observed input delivery, in its own
 * SharedPreferences file ("live_buffer") so player writes never touch the main "k" prefs.
 * Keys are SHA-256 of slot, channel id, tvg id (channel) or host only (server). No URL, token
 * or credential is stored or logged. Entries expire after 7 days and are capped at 512.
 */
final class LiveBufferStore {
  static final String FILE = "live_buffer";
  static final long STALE_MS = 7L * 24 * 3600 * 1000;
  static final double MAX_BPS = 1e9; // 1 GB/s sanity cap
  static double clamp(double v) { return Double.isNaN(v) || v < 0 ? 0 : Math.min(v, MAX_BPS); }
  static final int MAX_ENTRIES = 512, PRUNE_TO = 448;

  /** target ms, stream bytes/s, speed bytes/s (EWMA), last update wall-clock ms. */
  static final class Entry {
    int targetMs; double streamBps, speedBps; long ts;
    String encode() { return targetMs + "," + Math.round(clamp(streamBps)) + "," + Math.round(clamp(speedBps)) + "," + ts; }
    static Entry decode(String s, long now) {
      if (s == null) return null;
      try {
        String[] p = s.split(",");
        if (p.length != 4) return null;
        Entry e = new Entry();
        e.targetMs = Integer.parseInt(p[0]); e.streamBps = Double.parseDouble(p[1]);
        e.speedBps = Double.parseDouble(p[2]); e.ts = Long.parseLong(p[3]);
        if (now - e.ts > STALE_MS || e.ts > now + 86400000L) return null;
        if (e.targetMs < 0 || e.targetMs > LiveBufferPolicy.CAP_MS) e.targetMs = 0;
        if (Double.isNaN(e.streamBps) || Double.isNaN(e.speedBps)) return null;
        e.streamBps = clamp(e.streamBps); e.speedBps = clamp(e.speedBps);
        return e;
      } catch (RuntimeException ex) { return null; }
    }
  }
  static double ewma(double old, double sample) {
    if (!(sample > 0) || Double.isInfinite(sample)) return old;
    sample = clamp(sample);
    return old > 0 ? old * 0.7 + sample * 0.3 : sample;
  }
  /** Conservative speed: keep the lower of EWMA and the new sample so one burst can't trust a server. */
  static double conservativeSpeed(double old, double sample) {
    if (!(sample > 0) || Double.isInfinite(sample)) return old;
    return old > 0 ? Math.min(old * 0.7 + sample * 0.3, Math.max(sample, old * 0.5)) : sample;
  }
  static String sha(String s) {
    try {
      byte[] b = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
      StringBuilder h = new StringBuilder();
      for (int i = 0; i < 12; i++) h.append(String.format("%02x", b[i] & 255));
      return h.toString();
    } catch (Exception e) { throw new IllegalStateException(e); }
  }
  static String channelKey(int slot, String id, String tvgId) {
    return "c" + sha(slot + "|" + (id == null ? "" : id) + "|" + (tvgId == null ? "" : tvgId));
  }
  /** Host only, lower-cased, no userinfo/port path/query. Empty when unparsable. */
  static String host(String url) {
    if (url == null) return "";
    int i = url.indexOf("://");
    String r = i >= 0 ? url.substring(i + 3) : url;
    int cut = r.length();
    for (char c : new char[]{'/', '?', '#', '|'}) { int k = r.indexOf(c); if (k >= 0 && k < cut) cut = k; }
    r = r.substring(0, cut);
    int at = r.lastIndexOf('@'); if (at >= 0) r = r.substring(at + 1);
    int colon = r.lastIndexOf(':'); if (colon > 0 && r.indexOf(']') < colon) r = r.substring(0, colon);
    return r.toLowerCase(java.util.Locale.US);
  }
  // v2 discards rates diluted by pre-baseline/main-dispatch time; channel history stays intact.
  static String serverKey(String url) { String h = host(url); return h.length() == 0 ? "" : "s2" + sha(h); }

  private final SharedPreferences prefs;
  LiveBufferStore(Context c) { prefs = c.getApplicationContext().getSharedPreferences(FILE, 0); }

  Entry channel(int slot, String id, String tvgId) {
    return Entry.decode(prefs.getString(channelKey(slot, id, tvgId), null), System.currentTimeMillis());
  }
  Entry server(String url) {
    String k = serverKey(url);
    return k.length() == 0 ? null : Entry.decode(prefs.getString(k, null), System.currentTimeMillis());
  }
  /** Async apply(); never blocks the UI or exit. Pass 0 / NaN for fields not measured. */
  void saveChannel(int slot, String id, String tvgId, int targetMs, double streamBps) {
    String k = channelKey(slot, id, tvgId);
    long now = System.currentTimeMillis();
    Entry e = Entry.decode(prefs.getString(k, null), now);
    boolean fresh = e == null;
    if (fresh) e = new Entry();
    if (targetMs > e.targetMs) e.targetMs = Math.min(LiveBufferPolicy.CAP_MS, targetMs);
    e.streamBps = ewma(e.streamBps, streamBps); e.ts = now;
    put(k, e, fresh);
  }
  void saveServer(String url, double speedBps) {
    if (!(speedBps > 0) || Double.isInfinite(speedBps) || speedBps > MAX_BPS) return;
    String k = serverKey(url);
    if (k.length() == 0) return;
    long now = System.currentTimeMillis();
    Entry e = Entry.decode(prefs.getString(k, null), now);
    boolean fresh = e == null;
    if (fresh) e = new Entry();
    e.speedBps = conservativeSpeed(e.speedBps, speedBps); e.ts = now;
    put(k, e, fresh);
  }
  private synchronized void put(String k, Entry e, boolean fresh) {
    SharedPreferences.Editor ed = prefs.edit();
    ed.putString(k, e.encode());
    if (fresh) {
      int n = prefs.getInt("n", 0) + 1;
      if (n > MAX_ENTRIES) { n = prune(ed, k); }
      ed.putInt("n", n);
    }
    ed.apply();
  }
  private int prune(SharedPreferences.Editor ed, final String keep) {
    final Map<String, ?> all = prefs.getAll();
    ArrayList<String> keys = new ArrayList<String>();
    for (String key : all.keySet()) if (!key.equals("n") && !key.equals(keep)) keys.add(key);
    final long now = System.currentTimeMillis();
    Collections.sort(keys, new Comparator<String>() {
      public int compare(String a, String b) { return Long.compare(ts(all.get(a), now), ts(all.get(b), now)); }
    });
    int remove = Math.max(0, keys.size() + 1 - PRUNE_TO);
    for (int i = 0; i < remove; i++) ed.remove(keys.get(i));
    return keys.size() + 1 - remove;
  }
  private static long ts(Object v, long now) {
    if (!(v instanceof String)) return 0;
    try { String[] p = ((String) v).split(","); return p.length == 4 ? Long.parseLong(p[3]) : 0; }
    catch (RuntimeException e) { return 0; }
  }
}
