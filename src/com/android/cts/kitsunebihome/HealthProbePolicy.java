package com.android.cts.kitsunebihome;

import java.net.URI;
import java.util.*;

/** Pure rules for background HLS health probes. No Android calls, no I/O. */
final class HealthProbePolicy {
  static final int JOB_ID = 0x4B48;
  static final long INTERVAL_MS = 60L * 60 * 1000; // hourly, powered only
  static final int KICK_JOB_ID = 0x4B49; static final long KICK_MIN_GAP_MS = 30L * 60 * 1000; static final int SWEEP_JOB_MS = 8 * 60 * 1000, CHUNK_CHANNELS = 40, REACH_BYTES = 2048;
  static final int CHANNELS_PER_JOB = 12, MAX_HTTP = 4, MAX_REDIRECTS = 3, MAX_REQUESTS = 7;
  static final int PLAYLIST_CAP = 128 * 1024, SEGMENT_CAP = 512 * 1024, JOB_BYTES = 6 * 1024 * 1024;
  static final int CHANNEL_MS = 6000, TIMEOUT_MS = 1500, MIN_SAMPLE_BYTES = 32 * 1024, MIN_SAMPLE_MS = 20;
  static final int IDLE = 0, PLAYING = 1, UNKNOWN = 2;
  static final int POWER_NO = 0, POWER_YES = 1, POWER_UNKNOWN = 2;
  static final int OK = 0, UNSURE = 1, FAIL = 2, SKIP = 3, ABORT = 4;

  /** Everything the runtime gate knows. Unknown values are never favourable. */
  static final class Env {
    boolean landscape, unmetered; int power = POWER_UNKNOWN, play = UNKNOWN;
    Env(boolean landscape, int power, boolean unmetered, int play) {
      this.landscape = landscape; this.power = power; this.unmetered = unmetered; this.play = play; }
  }
  /** Periodic (throughput) work: verifiably powered, unmetered and idle. Orientation never substitutes for power. */
  static boolean allowed(Env e) {
    return e != null && e.play == IDLE && e.unmetered && e.power == POWER_YES;
  }
  /** Own process list must be known and include this process; ':player' present blocks even if paused. */
  static int ownPlayerState(boolean listKnown, boolean selfListed, boolean playerProcess) {
    if (!listKnown || !selfListed) return UNKNOWN;
    return playerProcess ? PLAYING : IDLE;
  }
  /** Combine own player, external audio and external sessions. Session failure falls back to audio alone. */
  static int combine(int own, boolean musicActive, int sessions) {
    if (own != IDLE) return own;
    if (musicActive || sessions == PLAYING) return PLAYING;
    return IDLE;
  }
  static boolean chargingFrom(boolean intentKnown, int plugged, int status, boolean present) {
    if (!intentKnown) return false;
    return plugged > 0 || status == 2; // FULL alone or an absent battery is not proof of power
  }
  static int power(boolean intentKnown, int plugged, int status, boolean present) {
    return intentKnown ? (chargingFrom(true, plugged, status, present) ? POWER_YES : POWER_NO) : POWER_UNKNOWN;
  }

  /** Pick up to n channels starting at cursor, skipping ones that cannot be probed. */
  static List<Integer> pick(List<LiveData.Channel> list, int cursor, int n) {
    List<Integer> out = new ArrayList<Integer>(); int size = list.size();
    if (size == 0) return out;
    int start = ((cursor % size) + size) % size;
    for (int i = 0; i < size && out.size() < n; i++) {
      int idx = (start + i) % size;
      if (probeable(list.get(idx))) out.add(idx);
    }
    return out;
  }
  static boolean probeable(LiveData.Channel ch) {
    if (ch == null || ch.url == null) return false;
    PlaybackRequest r = new PlaybackRequest(ch.url, ch);
    if (!r.drm.isEmpty() || !httpUrl(r.uri)) return false;
    String p = r.uri.toLowerCase(Locale.US); int q = p.indexOf('?'); if (q >= 0) p = p.substring(0, q);
    return !p.endsWith(".mpd") && !p.endsWith(".ts") && !p.endsWith(".mp4");
  }
  static boolean httpUrl(String s) {
    if (s == null || s.length() > 4096) return false;
    try { URI u = new URI(s); String sc = u.getScheme(); return u.getHost() != null && sc != null && u.getUserInfo() == null
        && (sc.equalsIgnoreCase("http") || sc.equalsIgnoreCase("https")); } catch (Exception e) { return false; }
  }
  static String origin(URI u) {
    String sc = u.getScheme().toLowerCase(Locale.US); int port = u.getPort();
    if (port < 0) port = sc.equals("https") ? 443 : 80;
    return sc + "://" + u.getHost().toLowerCase(Locale.US) + ":" + port;
  }
  /** Referer and Origin are user-chosen and sent as declared (a query secret in them is the user's choice). */
  /** Only these headers are ever sent. Credentials go to the original origin and never over a downgrade. */
  static Map<String, String> headersFor(Map<String, String> declared, URI original, URI target) {
    Map<String, String> out = new LinkedHashMap<String, String>();
    boolean same = origin(original).equals(origin(target));
    boolean downgrade = original.getScheme().equalsIgnoreCase("https") && target.getScheme().equalsIgnoreCase("http");
    for (Map.Entry<String, String> e : declared.entrySet()) {
      String k = e.getKey().toLowerCase(Locale.US), v = e.getValue();
      if (v == null || v.isEmpty()) continue;
      if (k.equals("user-agent") || k.equals("referer") || k.equals("origin")) out.put(k, v);
      else if ((k.equals("cookie") || k.equals("authorization")) && same && !downgrade) out.put(k, v);
    }
    return out;
  }
  /** Conservative media check on a bounded prefix. TS needs three sync bytes. fMP4 needs a media fragment box (moof/mdat), an init segment alone (ftyp/moov) does not count. ADTS needs two chained frames. A bare ID3 tag is never enough. */
  static boolean validMedia(byte[] d, int len) {
    if (d == null || len < 8 || len > d.length) return false;
    if (d[0] == 0x47) return len >= 377 && d[188] == 0x47 && d[376] == 0x47;
    int off = 0;
    if (d[0] == 'I' && d[1] == 'D' && d[2] == '3' && len >= 10) { off = 10 + (((d[6] & 0x7F) << 21) | ((d[7] & 0x7F) << 14) | ((d[8] & 0x7F) << 7) | (d[9] & 0x7F)); if (off >= len - 7) return false; }
    if ((d[off] & 255) == 0xFF && (d[off + 1] & 0xF6) == 0xF0) {
      int fl = ((d[off + 3] & 3) << 11) | ((d[off + 4] & 255) << 3) | ((d[off + 5] & 255) >> 5);
      if (fl < 7) return false;
      int n = off + fl; return n + 1 < len && (d[n] & 255) == 0xFF && (d[n + 1] & 0xF6) == 0xF0;
    }
    int p = 0;
    for (int i = 0; i < 6 && p + 8 <= len; i++) {
      long size = ((d[p] & 255L) << 24) | ((d[p + 1] & 255) << 16) | ((d[p + 2] & 255) << 8) | (d[p + 3] & 255);
      String t = new String(d, p + 4, 4, java.nio.charset.Charset.forName("ISO-8859-1"));
      if (t.equals("moof")) return size >= 16;
      if (!(t.equals("styp") || t.equals("sidx") || t.equals("ftyp") || t.equals("prft") || t.equals("emsg"))) return false;
      if (size < 8) return false; p += (int) Math.min(size, Integer.MAX_VALUE - p);
    }
    return false;
  }
  /** Event sweeps (launch, Live TV, network regain) run on any phone or TV: only idle playback and an unmetered network matter, never orientation or power. */
  static boolean allowedEvent(Env e) { return e != null && e.play == IDLE && e.unmetered; }
  /** A running or interrupted sweep always continues. A new sweep waits KICK_MIN_GAP_MS after the previous one finished. */
  static boolean kickDue(boolean active, long now, long doneAt) { return active || doneAt == 0 || now < doneAt || now - doneAt >= KICK_MIN_GAP_MS; }
  static boolean highConfidenceFailure(int code) {
    return code == 401 || code == 403 || code == 404 || code == 410 || (code >= 500 && code <= 599 && code != 503);
  }

  static final class Variant { String uri; long bps; }
  static final class Segment { String uri; double duration; long length = -1, offset = -1; }

  static boolean isMaster(String text) { return text.contains("#EXT-X-STREAM-INF"); }
  static String attr(String line, String key) {
    int i = 0; String k = key + "=";
    while (true) {
      i = line.indexOf(k, i); if (i < 0) return "";
      if (i == 0 || line.charAt(i - 1) == ':' || line.charAt(i - 1) == ',') break; i += k.length();
    }
    i += k.length(); int j = i;
    if (i < line.length() && line.charAt(i) == '"') { j = line.indexOf('"', i + 1); return j < 0 ? "" : line.substring(i + 1, j); }
    while (j < line.length() && line.charAt(j) != ',') j++;
    return line.substring(i, j);
  }
  static long num(String s) { try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; } }
  static List<Variant> variants(String text) {
    List<Variant> out = new ArrayList<Variant>(); long pending = -1; boolean has = false;
    for (String raw : text.split("\\r?\\n")) {
      String l = raw.trim();
      if (l.startsWith("#EXT-X-STREAM-INF:")) {
        long avg = num(attr(l, "AVERAGE-BANDWIDTH")), bw = num(attr(l, "BANDWIDTH"));
        pending = avg > 0 ? avg : bw; has = true;
      } else if (has && !l.isEmpty() && !l.startsWith("#")) {
        Variant v = new Variant(); v.uri = l; v.bps = pending; out.add(v); has = false;
      }
    }
    return out;
  }
  /** Middle of the variants ordered by declared bitrate; unknown rates keep playlist order. */
  static Variant chooseVariant(List<Variant> vs) {
    if (vs.isEmpty()) return null;
    List<Variant> s = new ArrayList<Variant>(vs);
    boolean known = true; for (Variant v : s) if (v.bps <= 0) known = false;
    if (known) Collections.sort(s, new Comparator<Variant>() { public int compare(Variant a, Variant b) {
      return a.bps < b.bps ? -1 : a.bps > b.bps ? 1 : 0; } });
    return s.get((s.size() - 1) / 2);
  }
  /** Last n segments with durations and optional byte ranges. */
  static List<Segment> segments(String text, int n) {
    List<Segment> all = new ArrayList<Segment>(); double dur = 0; long len = -1, off = -1, nextOff = 0;
    boolean pendingRange = false;
    for (String raw : text.split("\\r?\\n")) {
      String l = raw.trim();
      if (l.startsWith("#EXTINF:")) { String d = l.substring(8); int c = d.indexOf(',');
        try { dur = Double.parseDouble((c < 0 ? d : d.substring(0, c)).trim()); } catch (Exception e) { dur = 0; } }
      else if (l.startsWith("#EXT-X-BYTERANGE:")) {
        String v = l.substring(17).trim(); int at = v.indexOf('@');
        len = num(at < 0 ? v : v.substring(0, at)); off = at < 0 ? nextOff : num(v.substring(at + 1)); nextOff = off + len; pendingRange = len > 0;
      } else if (!l.isEmpty() && !l.startsWith("#")) {
        Segment s = new Segment(); s.uri = l; s.duration = dur;
        if (pendingRange) { s.length = len; s.offset = off; }
        all.add(s); dur = 0; len = -1; off = -1; pendingRange = false;
      }
    }
    return new ArrayList<Segment>(all.subList(Math.max(0, all.size() - n), all.size()));
  }
  static final class Sample { long bytes, fullBytes = -1, nanos; boolean complete; double duration; }
  /**
   * Throughput divided by media bitrate, or NaN when it cannot be trusted. Capped partial reads and
   * tiny samples start slowly, so they can only prove a good ratio, never a bad one.
   */
  static double ratio(long declaredBps, List<Sample> samples) {
    long bytes = 0, nanos = 0, full = 0; double dur = 0; boolean allComplete = true, fullKnown = true;
    for (Sample s : samples) { bytes += s.bytes; nanos += s.nanos; if (!s.complete) allComplete = false;
      if (s.fullBytes > 0 && s.duration > 0) { full += s.fullBytes; dur += s.duration; } else fullKnown = false; }
    if (bytes < MIN_SAMPLE_BYTES) return Double.NaN;
    nanos = Math.max(nanos, MIN_SAMPLE_MS * 1000000L); // never overstate speed from a near-zero clock reading
    long bps = declaredBps > 0 ? declaredBps : (fullKnown && dur > 0 ? (long) (full * 8 / dur) : 0);
    if (bps <= 0) return Double.NaN;
    double r = (bytes * 8.0 / (nanos / 1e9)) / bps;
    if (!allComplete && r < 1.0) return Double.NaN;
    return r;
  }
}
