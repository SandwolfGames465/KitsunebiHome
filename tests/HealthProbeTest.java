package com.android.cts.kitsunebihome;
import java.util.*;
public class HealthProbeTest {
  static volatile boolean allow = true;
  static void ok(boolean b, int n) { if (!b) throw new AssertionError("check " + n); }
  static ChannelProbe.Budget budget = new ChannelProbe.Budget();
  static ChannelProbe probe;
  static ChannelProbe.Result go(String url, String... hdr) throws Exception {
    LiveData.Channel ch = new LiveData.Channel(); ch.url = url; ch.id = "x"; ch.name = "x";
    for (int i = 0; i + 1 < hdr.length; i += 2) PlaybackRequest.putHeader(ch.headers, hdr[i], hdr[i + 1]);
    probe = new ChannelProbe(new ChannelProbe.Host() {
      public long nanos() { return System.nanoTime(); }
      public boolean allowed() { return allow; }
      public java.net.URLConnection open(java.net.URL u) throws java.io.IOException { if (!allow) throw new java.io.IOException("x"); return u.openConnection(); }
    }, budget);
    return probe.run(new PlaybackRequest(ch.url, ch));
  }
  static void policy() {
    HealthProbePolicy.Env e;
    int I = HealthProbePolicy.IDLE, P = HealthProbePolicy.PLAYING, U = HealthProbePolicy.UNKNOWN, Y = HealthProbePolicy.POWER_YES, N = HealthProbePolicy.POWER_NO, Q = HealthProbePolicy.POWER_UNKNOWN;
    int n = 0;
    for (int land = 0; land < 2; land++) for (int pw : new int[]{N, Y, Q}) for (int um = 0; um < 2; um++) for (int pl : new int[]{I, P, U}) {
      boolean want = pl == I && um == 1 && (land == 1 || pw == Y);
      ok(HealthProbePolicy.allowed(new HealthProbePolicy.Env(land == 1, pw, um == 1, pl)) == want, 100 + n++);
    }
    ok(!HealthProbePolicy.allowed(null), 150);
    ok(HealthProbePolicy.ownPlayerState(false, true, false) == U, 151);
    ok(HealthProbePolicy.ownPlayerState(true, false, false) == U, 152);
    ok(HealthProbePolicy.ownPlayerState(true, true, true) == P, 153);
    ok(HealthProbePolicy.ownPlayerState(true, true, false) == I, 154);
    ok(HealthProbePolicy.combine(I, true, I) == P && HealthProbePolicy.combine(I, false, P) == P && HealthProbePolicy.combine(U, false, I) == U && HealthProbePolicy.combine(I, false, I) == I, 155);
    ok(HealthProbePolicy.power(false, 0, 0, true) == Q && HealthProbePolicy.power(true, 0, 3, true) == N && HealthProbePolicy.power(true, 2, 3, true) == Y
       && HealthProbePolicy.power(true, 0, 2, true) == Y && HealthProbePolicy.power(true, 0, 5, true) == N && HealthProbePolicy.power(true, 0, 0, false) == N, 156);
    // ratio rules
    List<HealthProbePolicy.Sample> s = new ArrayList<HealthProbePolicy.Sample>();
    HealthProbePolicy.Sample a = new HealthProbePolicy.Sample(); a.bytes = 100000; a.nanos = 1000000000L; a.complete = false; s.add(a);
    ok(HealthProbePolicy.ratio(8000000, s) != HealthProbePolicy.ratio(8000000, s), 160); // partial low ratio is NaN
    ok(Math.abs(HealthProbePolicy.ratio(400000, s) - 2.0) < 1e-9, 161); // partial high ratio kept
    a.complete = true; ok(Math.abs(HealthProbePolicy.ratio(8000000, s) - 0.1) < 1e-9, 162);
    ok(Double.isNaN(HealthProbePolicy.ratio(0, s)), 163); // unknown bitrate and no duration
    a.fullBytes = 100000; a.duration = 2; ok(Math.abs(HealthProbePolicy.ratio(0, s) - 2.0) < 1e-9, 164); // 800kbps read vs 400kbps media
    a.bytes = 1000; ok(Double.isNaN(HealthProbePolicy.ratio(1000, s)), 165); // tiny sample
    ok(HealthProbePolicy.highConfidenceFailure(404) && HealthProbePolicy.highConfidenceFailure(403) && HealthProbePolicy.highConfidenceFailure(502)
       && !HealthProbePolicy.highConfidenceFailure(503) && !HealthProbePolicy.highConfidenceFailure(429) && !HealthProbePolicy.highConfidenceFailure(416) && !HealthProbePolicy.highConfidenceFailure(200), 166);
    // variants
    List<HealthProbePolicy.Variant> v = HealthProbePolicy.variants("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,AVERAGE-BANDWIDTH=1500000,CODECS=\"a,b\"\nhi.m3u8\n#EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=9,URI=\"i.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=500000\nlo.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=900000\nmid.m3u8\n");
    ok(v.size() == 3 && v.get(0).bps == 1500000, 170); ok(HealthProbePolicy.chooseVariant(v).uri.equals("mid.m3u8"), 171);
    List<HealthProbePolicy.Variant> u = HealthProbePolicy.variants("#EXT-X-STREAM-INF:RESOLUTION=1x1\na\n#EXT-X-STREAM-INF:RESOLUTION=2x2\nb\n#EXT-X-STREAM-INF:RESOLUTION=2x2\nc\n");
    ok(HealthProbePolicy.chooseVariant(u).uri.equals("b") && u.get(0).bps == 0, 172);
    // headers
    Map<String, String> h = new LinkedHashMap<String, String>(); h.put("user-agent", "ua"); h.put("referer", "r"); h.put("cookie", "c"); h.put("authorization", "t"); h.put("host", "evil"); h.put("range", "bytes=0-"); h.put("connection", "x"); h.put("origin", "o");
    java.net.URI o = java.net.URI.create("https://a.test/x");
    Map<String, String> same = HealthProbePolicy.headersFor(h, o, java.net.URI.create("https://a.test:443/y"));
    ok(same.size() == 5 && same.containsKey("cookie") && !same.containsKey("host") && !same.containsKey("range") && !same.containsKey("connection"), 180);
    Map<String, String> other = HealthProbePolicy.headersFor(h, o, java.net.URI.create("https://b.test/y"));
    ok(other.size() == 3 && other.containsKey("referer") && !other.containsKey("cookie") && !other.containsKey("authorization"), 181);
    Map<String, String> down = HealthProbePolicy.headersFor(h, o, java.net.URI.create("http://a.test/y"));
    ok(!down.containsKey("cookie") && !down.containsKey("authorization"), 182);
    ok(!HealthProbePolicy.httpUrl("file:///etc/passwd") && !HealthProbePolicy.httpUrl("ftp://a/b") && HealthProbePolicy.httpUrl("http://a/b") && !HealthProbePolicy.httpUrl("http://u:p@a/b"), 183);
    // pick: skips dash, drm, bad scheme; rotates
    List<LiveData.Channel> l = new ArrayList<LiveData.Channel>();
    String[] urls = {"http://a/1.m3u8", "http://a/2.mpd", "ftp://a/3", "http://a/4.m3u8", "http://a/5.m3u8"};
    for (String x : urls) { LiveData.Channel c = new LiveData.Channel(); c.url = x; l.add(c); }
    l.get(4).properties.put("inputstream.adaptive.license_type", "widevine");
    ok(HealthProbePolicy.pick(l, 0, 2).equals(Arrays.asList(0, 3)) && HealthProbePolicy.pick(l, 1, 2).equals(Arrays.asList(3, 0)) && HealthProbePolicy.pick(new ArrayList<LiveData.Channel>(), 0, 2).isEmpty(), 190);
    byte[] ts = new byte[400]; ts[0] = 0x47; ts[188] = 0x47; ts[376] = 0x47;
    byte[] ts2 = new byte[400]; ts2[0] = 0x47;
    byte[] mp4 = new byte[16]; mp4[3] = 16; mp4[4] = 'f'; mp4[5] = 't'; mp4[6] = 'y'; mp4[7] = 'p';
    ok(HealthProbePolicy.validMedia(ts, 400) && !HealthProbePolicy.validMedia(ts2, 400) && !HealthProbePolicy.validMedia(mp4, 16), 200);
    byte[] fm = new byte[48]; fm[3] = 16; fm[4] = 'f'; fm[5] = 't'; fm[6] = 'y'; fm[7] = 'p'; fm[19] = 32; fm[20] = 'm'; fm[21] = 'o'; fm[22] = 'o'; fm[23] = 'f';
    byte[] id3 = new byte[16]; id3[0] = 'I'; id3[1] = 'D'; id3[2] = '3'; id3[9] = 6;
    ok(HealthProbePolicy.validMedia(fm, 48) && !HealthProbePolicy.validMedia(id3, 16), 201);
    ok(!HealthProbePolicy.validMedia(null, 0) && !HealthProbePolicy.validMedia(new byte[0], 0) && !HealthProbePolicy.validMedia("<html><body>nope</body></html>".getBytes(), 29)
       && !HealthProbePolicy.validMedia("{\"error\":\"denied\",\"code\":403}".getBytes(), 30) && !HealthProbePolicy.validMedia(ts, 100), 201);
    System.out.println("policy ok");
  }
  public static void main(String[] a) throws Exception {
    String sc = a[0], A = "http://127.0.0.1:" + a[1], B = "http://127.0.0.1:" + a[2];
    if (sc.equals("policy")) { policy(); return; }
    ChannelProbe.Result r;
    if (sc.equals("ok")) { r = go(A + "/master.m3u8"); ok(r.kind == HealthProbePolicy.OK && r.ratio > 5, 1); System.out.println("ok " + r.ratio); }
    else if (sc.equals("slow")) { r = go(A + "/slow.m3u8"); System.out.println("k" + r.kind + " " + r.ratio); ok(r.kind == HealthProbePolicy.OK && r.ratio > 0.2 && r.ratio < 0.6, 2); System.out.println("slow " + r.ratio); }
    else if (sc.equals("big")) { r = go(A + "/big.m3u8"); System.out.println("b" + budget.bytes); ok(r.kind == HealthProbePolicy.OK, 3); ok(budget.bytes <= 2 * 524288 + 1024 && budget.bytes > 400000, 4); System.out.println("big " + budget.bytes); }
    else if (sc.equals("range")) { r = go(A + "/range.m3u8"); ok(r.kind == HealthProbePolicy.OK, 5); System.out.println("range " + r.ratio + " " + budget.bytes); }
    else if (sc.equals("redir")) { r = go(A + "/redir"); ok(r.kind == HealthProbePolicy.OK, 6); }
    else if (sc.equals("loop")) { r = go(A + "/loop"); ok(r.kind == HealthProbePolicy.UNSURE, 7); }
    else if (sc.equals("chain")) { r = go(A + "/chain0"); ok(r.kind == HealthProbePolicy.UNSURE || r.kind == HealthProbePolicy.ABORT, 21); }
    else if (sc.equals("404")) { r = go(A + "/gone.m3u8"); ok(r.kind == HealthProbePolicy.FAIL, 8); }
    else if (sc.equals("503")) { r = go(A + "/busy.m3u8"); ok(r.kind == HealthProbePolicy.UNSURE, 9); }
    else if (sc.equals("mpd")) { r = go(A + "/x.mpd.txt"); ok(r.kind == HealthProbePolicy.SKIP, 10); }
    else if (sc.equals("ts")) { r = go(A + "/live.bin"); ok(r.kind == HealthProbePolicy.SKIP, 11); ok(budget.bytes < 70000, 12); }
    else if (sc.equals("hdr")) { r = go(A + "/xorigin", "Cookie", "sid=1", "Authorization", "Bearer z", "Referer", "https://ref.test/", "Host", "evil", "Range", "bytes=5-", "X-Odd", "1"); ok(r.kind == HealthProbePolicy.OK, 13); }
    else if (sc.equals("hdrB")) { r = go(A + "/xorigin", "Cookie", "sid=1"); ok(r.kind == HealthProbePolicy.OK, 13); }
    else if (sc.equals("hang")) {
      final long t0 = System.nanoTime();
      new Thread(new Runnable() { public void run() { try { Thread.sleep(300); } catch (Exception e) {} probe.cancel(); } }).start();
      Thread.sleep(0); r = go(A + "/hang.m3u8"); ok(r.kind == HealthProbePolicy.ABORT, 14);
      ok((System.nanoTime() - t0) < 1500000000L, 15); System.out.println("hang aborted ms " + (System.nanoTime() - t0) / 1000000);
    }
    else if (sc.equals("gate")) {
      new Thread(new Runnable() { public void run() { try { Thread.sleep(400); } catch (Exception e) {} allow = false; } }).start();
      long t0 = System.nanoTime(); r = go(A + "/drip.m3u8"); ok(r.kind == HealthProbePolicy.ABORT, 16); ok((System.nanoTime() - t0) < 2000000000L, 17);
      allow = true; budget = new ChannelProbe.Budget(); allow = false; r = go(A + "/master.m3u8"); ok(r.kind == HealthProbePolicy.ABORT && budget.bytes == 0, 18);
    }
    else if (sc.equals("deadline")) { long t0 = System.nanoTime(); r = go(A + "/drip.m3u8"); long ms = (System.nanoTime() - t0) / 1000000; ok(r.kind == HealthProbePolicy.ABORT && ms < 8000 && ms > 5000, 19); System.out.println("deadline ms " + ms); }
    else if (sc.equals("budget")) { budget.bytes = HealthProbePolicy.JOB_BYTES - 1000; r = go(A + "/big.m3u8"); ok(r.kind == HealthProbePolicy.ABORT, 20); }
    else if (sc.equals("html")) { r = go(A + "/html.m3u8"); ok(!r.media, 30); ok(r.kind != HealthProbePolicy.FAIL, 31); System.out.println("html k" + r.kind + " media " + r.media); }
    else if (sc.equals("tsunk")) { r = go(A + "/tsunk.m3u8"); ok(r.media && r.kind == HealthProbePolicy.UNSURE && Double.isNaN(r.ratio), 32); }
    else if (sc.equals("fmp4")) { r = go(A + "/fmp4.m3u8"); ok(!r.media && r.kind != HealthProbePolicy.FAIL, 33); }
    else if (sc.equals("frag")) { r = go(A + "/frag.m3u8"); ok(r.media, 35); }
    else if (sc.equals("empty")) { r = go(A + "/empty.m3u8"); ok(!r.media && r.kind != HealthProbePolicy.FAIL, 34); }
    else if (sc.equals("seg401")) { r = go(A + "/au401.m3u8"); ok(!r.media && r.kind == HealthProbePolicy.FAIL, 35); }
    else if (sc.equals("segtimeout")) { r = go(A + "/au_timeout.m3u8"); ok(!r.media && r.kind != HealthProbePolicy.FAIL && r.kind != HealthProbePolicy.OK, 36); }
    else if (sc.equals("okts")) { r = go(A + "/okts.m3u8"); ok(r.kind == HealthProbePolicy.OK && r.media && r.ratio > 0, 37); }
    else throw new AssertionError(sc);
    System.out.println(sc + " pass");
  }
}
