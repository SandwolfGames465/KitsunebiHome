package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import java.security.MessageDigest;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Facade. Safe from any process. The :player process never touches SharedPreferences; it uses the provider. */
public final class ChannelHealth {
  private ChannelHealth() {}
  static final Uri URI = Uri.parse("content://" + ChannelHealthProvider.AUTHORITY);
  static final ThreadPoolExecutor EXEC = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
      new ArrayBlockingQueue<Runnable>(32), new ThreadPoolExecutor.DiscardPolicy());

  private static final java.util.Map<String, String> CACHE = new java.util.LinkedHashMap<String, String>(256, 0.75f, true) {
    protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 2048; } };

  public static String identity(LiveData.Channel ch) {
    String raw = ch.slot + "\0" + (ch.id == null ? "" : ch.id) + "\0" + (ch.tvgId == null ? "" : ch.tvgId);
    synchronized (CACHE) { String h = CACHE.get(raw); if (h != null) return h; }
    String h = hash(raw);
    synchronized (CACHE) { CACHE.put(raw, h); }
    return h;
  }
  private static String hash(String raw) {
    try {
      byte[] d = MessageDigest.getInstance("SHA-256").digest(raw.getBytes("UTF-8"));
      StringBuilder sb = new StringBuilder();
      for (byte b : d) { sb.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16)); }
      return sb.toString();
    } catch (Exception e) { throw new IllegalStateException(e); }
  }

  /** Cheap, for UI use in the main process. Unknown channels keep the original blue. */
  public static int color(Context c, LiveData.Channel ch) {
    if (c == null || ch == null) return ChannelHealthPolicy.color(new ChannelHealthPolicy.State(), 0);
    ChannelHealthProvider p = ChannelHealthProvider.local;
    if (p == null) return 0xFF000000 | ChannelHealthPolicy.BASE;
    Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c; String id = identity(ch); long now = System.currentTimeMillis();
    if (OnAirPolicy.hidden(p.onAirFor(app, id, now))) return OnAirPolicy.CRIMSON; // confirmed off air overrides health blue
    return p.colorFor(app, id, now);
  }

  /** Stored health badness 0..1 for a channel, or -1 when the health store cannot be read. Works from any process. */
  public static double badness(Context c, LiveData.Channel ch) {
    if (c == null || ch == null) return -1;
    try {
      Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
      ChannelHealthProvider p = ChannelHealthProvider.local;
      if (p != null) return p.badnessFor(app, identity(ch), System.currentTimeMillis());
      Bundle b = app.getContentResolver().call(URI, ChannelHealthProvider.M_BADNESS, identity(ch), new Bundle());
      return b == null || !b.containsKey("badness") ? -1 : b.getDouble("badness", -1);
    } catch (RuntimeException e) { return -1; }
  }

  /** OnAirPolicy.UNKNOWN/ON/OFF. Unreadable store is UNKNOWN, never hidden. Works from any process. */
  public static int onAir(Context c, LiveData.Channel ch) {
    if (c == null || ch == null) return OnAirPolicy.UNKNOWN;
    try {
      Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
      ChannelHealthProvider p = ChannelHealthProvider.local;
      if (p != null) return p.onAirFor(app, identity(ch), System.currentTimeMillis());
      Bundle b = app.getContentResolver().call(URI, ChannelHealthProvider.M_ONAIR_GET, identity(ch), new Bundle());
      return b == null ? OnAirPolicy.UNKNOWN : b.getInt("onair", OnAirPolicy.UNKNOWN);
    } catch (RuntimeException e) { return OnAirPolicy.UNKNOWN; }
  }
  /** Confirmed untunable (probe) evidence. Two in a row mark the channel off air. */
  public static void noteOnAirFail(Context c, LiveData.Channel ch) { send(c, ChannelHealthProvider.M_ONAIR_FAIL, ch, new Bundle()); }
  /** Reachable media or a successful tune. */
  public static void noteOnAir(Context c, LiveData.Channel ch) { send(c, ChannelHealthProvider.M_ONAIR_ON, ch, new Bundle()); }

  public static void noteViewing(Context c, LiveData.Channel ch, long viewedMs) {
    if (!ChannelHealthPolicy.validViewing(viewedMs)) return;
    Bundle b = new Bundle(); b.putLong("ms", viewedMs); send(c, ChannelHealthProvider.M_VIEW, ch, b);
  }
  public static void noteStall(Context c, LiveData.Channel ch) { send(c, ChannelHealthProvider.M_STALL, ch, new Bundle()); }
  public static void noteProbe(Context c, LiveData.Channel ch, double throughputToBitrate, boolean successful) {
    // Unknown ratio (NaN): success is neutral and skipped; failure counts as a failed probe.
    if (Double.isNaN(throughputToBitrate)) { if (successful) return; throughputToBitrate = 0; }
    if (Double.isInfinite(throughputToBitrate) || throughputToBitrate < 0) return;
    Bundle b = new Bundle(); b.putDouble("ratio", throughputToBitrate); b.putBoolean("ok", successful);
    send(c, ChannelHealthProvider.M_PROBE, ch, b);
  }

  private static void send(Context c, final String method, LiveData.Channel ch, final Bundle b) {
    if (c == null || ch == null) return;
    final Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
    final String id = identity(ch);
    try {
      EXEC.execute(new Runnable() { public void run() {
        try {
          ChannelHealthProvider p = ChannelHealthProvider.local;
          if (p != null) p.apply(app, method, id, b, System.currentTimeMillis());
          else app.getContentResolver().call(URI, method, id, b);
        } catch (RuntimeException ignored) {}
      } });
    } catch (RuntimeException ignored) {}
  }
}
