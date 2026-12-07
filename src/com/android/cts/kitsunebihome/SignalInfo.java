package com.android.cts.kitsunebihome;

import java.util.ArrayList;
import java.util.Locale;

/** Receiver-style Signal Info text. Only measured or clearly labelled values; unknown is Unavailable. No URLs, headers or secrets. */
final class SignalInfo {
  private SignalInfo() {}
  static final String NA = "Unavailable";
  /** Inputs. A negative number means unknown. */
  static final class In {
    int width, height; String videoCodec = "", audio = "";
    double measuredBps = -1, learnedStreamBps = -1, serverBps = -1;
    String bufferTargetSource = "";
    int bufferReportedPct = -1, bufferTargetMs = -1, stalls = -1;
    /** -1 unknown, else ChannelHealth badness 0..1. */
    double health = -1;
  }
  /** Drops anything that looks like a URL, header or credential. */
  static String safe(String s) {
    if (s == null) return "";
    String t = s.trim();
    String l = t.toLowerCase(Locale.ROOT);
    if (t.isEmpty() || l.contains("://") || l.contains("referer") || l.contains("user-agent") || l.contains("token") || l.contains("password") || t.indexOf('=') >= 0 || t.indexOf('|') >= 0 || t.length() > 24) return "";
    return t;
  }
  static boolean ok(double d) { return !Double.isNaN(d) && !Double.isInfinite(d); }
  static String mbps(double bytesPerSec) { return bytesPerSec > 0 && bytesPerSec < 625 ? "<0.01 Mbps" : String.format(Locale.US, "%.2f Mbps", bytesPerSec * 8 / 1e6); }
  static String[] lines(In i) {
    ArrayList<String> o = new ArrayList<String>();
    o.add("Resolution  " + (i.width > 0 && i.height > 0 ? i.width + "x" + i.height + " (decoded)" : NA));
    String vc = safe(i.videoCodec), au = safe(i.audio);
    o.add("Video  " + (vc.isEmpty() ? NA : vc));
    o.add("Audio  " + (au.isEmpty() ? NA : au));
    String br = ok(i.measuredBps) && i.measuredBps >= 0 ? mbps(i.measuredBps) + " (measured)" : ok(i.learnedStreamBps) && i.learnedStreamBps > 0 ? mbps(i.learnedStreamBps) + " (learned estimate)" : NA;
    o.add("Bitrate  " + br);
    // libVLC's Buffering event is a reported progress value, not a measured queue fill.
    String buf = i.bufferReportedPct >= 0 ? "Buffering " + i.bufferReportedPct + "% (reported)" : "Buffering " + NA;
    if (i.bufferTargetMs > 0) {
      String source = i.bufferTargetSource;
      if (!"setting".equals(source) && !"default".equals(source) && !"learned".equals(source) && !"auto-raised".equals(source)) source = "target";
      buf += ", target " + i.bufferTargetMs + " ms (" + source + ")";
    }
    o.add("Buffer  " + buf);
    o.add("Server speed  " + (ok(i.serverBps) && i.serverBps > 0 ? mbps(i.serverBps) + " (learned input)" : NA));
    o.add("Channel health  " + (i.health >= 0 && i.health <= 1 ? (i.health < 0.34 ? "Good" : i.health < 0.67 ? "Fair" : "Poor") + " (history)" : NA));
    o.add("Stalls  " + (i.stalls >= 0 ? i.stalls + " this tune" : NA));
    return o.toArray(new String[0]);
  }
  /** Measured rate between two byte-counter samples, or -1 when the window is unusable. */
  static double rate(long bytes0, long ms0, long bytes1, long ms1) {
    if (bytes0 < 0 || bytes1 < bytes0 || ms1 - ms0 < 500) return -1;
    double r = (bytes1 - bytes0) * 1000.0 / (ms1 - ms0);
    return ok(r) ? r : -1;
  }
}
