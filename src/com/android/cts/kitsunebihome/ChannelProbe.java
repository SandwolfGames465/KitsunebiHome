package com.android.cts.kitsunebihome;

import java.io.*;
import java.net.*;
import java.util.*;

/** One bounded HLS probe: master, one variant, up to two segments. No decoding, keys or logging. */
final class ChannelProbe {
  /** Supplies time, the runtime gate and the (network-bound) connection. */
  interface Host {
    long nanos();
    /** False when any runtime condition (idle, unmetered, landscape or powered) no longer holds. */
    boolean allowed();
    URLConnection open(URL url) throws IOException;
  }
  static final class Result {
    final int kind; final double ratio; final boolean media; // media: first bytes of a fetched segment looked like real media
    Result(int kind, double ratio) { this(kind, ratio, false); }
    Result(int kind, double ratio, boolean media) { this.kind = kind; this.ratio = ratio; this.media = media; }
  }
  /** Shared across the channels of one job. */
  static final class Budget { long bytes; boolean spend(int n) { if (bytes + n > HealthProbePolicy.JOB_BYTES) return false; bytes += n; return true; } }
  private static final class Stop extends Exception {}
  private static final class Bad extends Exception { final int code; Bad(int c) { code = c; } }
  private static final class Skip extends Exception {}
  private static final class Body { byte[] data; int len; boolean complete; long total = -1; long nanos; URI finalUri; }

  private final Host host; private final Budget budget;
  private volatile boolean cancelled; private volatile HttpURLConnection current;
  private long deadline, http, requests;
  private final boolean reach; // tiny on-air reachability mode: first segment, REACH_BYTES only, no throughput
  ChannelProbe(Host host, Budget budget) { this(host, budget, false); }
  ChannelProbe(Host host, Budget budget, boolean reach) { this.host = host; this.budget = budget; this.reach = reach; }

  void cancel() {
    cancelled = true; final HttpURLConnection c = current;
    if (c != null) new Thread(new Runnable() { public void run() { try { c.disconnect(); } catch (RuntimeException ignored) {} } }).start();
  }

  Result run(PlaybackRequest req) {
    try {
      deadline = host.nanos() + HealthProbePolicy.CHANNEL_MS * 1000000L;
      URI start = new URI(req.uri); if (!HealthProbePolicy.httpUrl(req.uri)) return new Result(HealthProbePolicy.SKIP, Double.NaN);
      Body b = fetch(start, start, req.headers, -1, -1, HealthProbePolicy.PLAYLIST_CAP, true);
      if (!b.complete) return new Result(HealthProbePolicy.UNSURE, Double.NaN);
      String text = new String(b.data, 0, b.len, "UTF-8");
      if (!text.startsWith("#EXTM3U")) throw new Skip();
      long declared = 0; URI mediaUri = b.finalUri; String media = text;
      if (HealthProbePolicy.isMaster(text)) {
        HealthProbePolicy.Variant v = HealthProbePolicy.chooseVariant(HealthProbePolicy.variants(text));
        if (v == null) throw new Skip();
        declared = v.bps; URI vu = resolve(b.finalUri, v.uri);
        Body mb = fetch(start, vu, req.headers, -1, -1, HealthProbePolicy.PLAYLIST_CAP, true);
        if (!mb.complete) return new Result(HealthProbePolicy.UNSURE, Double.NaN);
        media = new String(mb.data, 0, mb.len, "UTF-8"); mediaUri = mb.finalUri;
        if (!media.startsWith("#EXTM3U") || HealthProbePolicy.isMaster(media)) throw new Skip();
      }
      List<HealthProbePolicy.Segment> segs = HealthProbePolicy.segments(media, 2);
      if (segs.isEmpty()) return new Result(HealthProbePolicy.UNSURE, Double.NaN);
      List<HealthProbePolicy.Sample> samples = new ArrayList<HealthProbePolicy.Sample>(); boolean sawMedia = false;
      for (HealthProbePolicy.Segment s : segs) {
        if (reach && !samples.isEmpty()) break;
        if (http >= HealthProbePolicy.MAX_HTTP) break;
        long from = s.offset >= 0 ? s.offset : 0;
        int capI = reach ? HealthProbePolicy.REACH_BYTES : HealthProbePolicy.SEGMENT_CAP; long cap = capI;
        long to = from + (s.length > 0 ? Math.min(s.length, cap) : cap) - 1;
        Body sb = fetch(start, resolve(mediaUri, s.uri), req.headers, from, to, capI, false);
        HealthProbePolicy.Sample m = new HealthProbePolicy.Sample();
        m.bytes = sb.len; m.nanos = sb.nanos; m.duration = s.duration;
        m.fullBytes = s.length > 0 ? s.length : sb.total;
        m.complete = m.fullBytes > 0 ? sb.len >= m.fullBytes : sb.complete;
        samples.add(m); if (HealthProbePolicy.validMedia(sb.data, sb.len)) sawMedia = true;
      }
      if (reach) return new Result(sawMedia ? HealthProbePolicy.OK : HealthProbePolicy.UNSURE, Double.NaN, sawMedia);
      double r = HealthProbePolicy.ratio(declared, samples);
      return new Result(Double.isNaN(r) ? HealthProbePolicy.UNSURE : HealthProbePolicy.OK, r, sawMedia);
    } catch (Bad e) {
      return new Result(HealthProbePolicy.highConfidenceFailure(e.code) ? HealthProbePolicy.FAIL : HealthProbePolicy.UNSURE, Double.NaN);
    } catch (Skip e) { return new Result(HealthProbePolicy.SKIP, Double.NaN);
    } catch (Stop e) { return new Result(HealthProbePolicy.ABORT, Double.NaN);
    } catch (IOException e) { return new Result(cancelled ? HealthProbePolicy.ABORT : HealthProbePolicy.UNSURE, Double.NaN);
    } catch (URISyntaxException e) { return new Result(HealthProbePolicy.SKIP, Double.NaN);
    } catch (RuntimeException e) { return new Result(HealthProbePolicy.UNSURE, Double.NaN); }
  }

  private static URI resolve(URI base, String ref) throws Skip {
    try { URI u = base.resolve(new URI(ref.trim())); if (!HealthProbePolicy.httpUrl(u.toString())) throw new Skip(); return u; }
    catch (URISyntaxException e) { throw new Skip(); } catch (IllegalArgumentException e) { throw new Skip(); }
  }
  private void check() throws Stop {
    if (cancelled || !host.allowed()) { cancelled = true; throw new Stop(); }
    if (host.nanos() - deadline >= 0) throw new Stop();
  }
  private int remainingMs() { return (int) Math.max(0, (deadline - host.nanos()) / 1000000L); }

  /** GET with manual redirects. rangeTo<0 means no Range header. */
  private Body fetch(URI original, URI target, Map<String, String> declared, long rangeFrom, long rangeTo, int cap, boolean playlist)
      throws IOException, Stop, Bad, Skip {
    if (http >= HealthProbePolicy.MAX_HTTP) throw new Stop();
    http++;
    URI cur = target;
    for (int hop = 0; ; hop++) {
      check();
      if (requests >= HealthProbePolicy.MAX_REQUESTS) throw new Stop();
      int to = Math.min(HealthProbePolicy.TIMEOUT_MS, remainingMs()); if (to < 100) throw new Stop();
      HttpURLConnection c = (HttpURLConnection) host.open(cur.toURL());
      current = c; requests++;
      try {
        c.setInstanceFollowRedirects(false); c.setUseCaches(false); c.setRequestMethod("GET");
        c.setConnectTimeout(to); c.setReadTimeout(to); c.setRequestProperty("Accept-Encoding", "identity");
        for (Map.Entry<String, String> h : HealthProbePolicy.headersFor(declared, original, cur).entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        if (rangeTo >= 0) c.setRequestProperty("Range", "bytes=" + rangeFrom + "-" + rangeTo);
        c.connect(); check();
        int code = c.getResponseCode(); check();
        if (code >= 300 && code < 400 && code != 304) {
          String loc = c.getHeaderField("Location"); c.disconnect(); current = null;
          if (loc == null || hop >= HealthProbePolicy.MAX_REDIRECTS) throw new Bad(0);
          URI next = resolve(cur, loc);
          if (cur.getScheme().equalsIgnoreCase("https") && next.getScheme().equalsIgnoreCase("http")) throw new Bad(0); // no TLS downgrade
          cur = next; continue;
        }
        if (code != 200 && code != 206) throw new Bad(code);
        Body b = new Body(); b.finalUri = cur;
        long len = c.getContentLength() >= 0 ? c.getContentLength() : -1;
        if (code == 206) { String cr = c.getHeaderField("Content-Range"); int sl = cr == null ? -1 : cr.lastIndexOf('/');
          b.total = sl >= 0 ? HealthProbePolicy.num(cr.substring(sl + 1)) : -1; if (b.total <= 0) b.total = -1; }
        else b.total = len;
        read(c, b, cap, playlist);
        return b;
      } finally { try { c.disconnect(); } catch (RuntimeException ignored) {} current = null; }
    }
  }

  private void read(HttpURLConnection c, Body b, int cap, boolean playlist) throws IOException, Stop {
    InputStream in = c.getInputStream(); byte[] buf = new byte[8192]; b.data = new byte[Math.min(cap, 16384)];
    long t0 = host.nanos(), lastCheck = t0; boolean sniffed = false;
    while (true) {
      long now = host.nanos();
      if (now - lastCheck >= 250000000L) { check(); lastCheck = now; } else if (cancelled) throw new Stop();
      int want = Math.min(buf.length, cap - b.len + 1);
      int n = in.read(buf, 0, want);
      if (n < 0) { b.complete = true; break; }
      if (b.len + n > cap) {
        int take = cap - b.len; if (take > 0) { if (!budget.spend(take)) throw new Stop(); append(b, buf, take); }
        break;
      }
      if (!budget.spend(n)) throw new Stop();
      append(b, buf, n);
      if (playlist && !sniffed && b.len >= 7) { sniffed = true;
        if (!new String(b.data, 0, 7, "ISO-8859-1").equals("#EXTM3U")) { b.complete = true; break; } }
    }
    b.nanos = host.nanos() - t0; check();
  }
  private static void append(Body b, byte[] src, int n) {
    if (b.len + n > b.data.length) b.data = Arrays.copyOf(b.data, Math.min(Math.max(b.data.length * 2, b.len + n), Integer.MAX_VALUE));
    System.arraycopy(src, 0, b.data, b.len, n); b.len += n;
  }
}
