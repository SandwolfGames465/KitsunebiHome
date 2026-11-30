package com.android.cts.kitsunebihome;

/** Pure channel health policy. No Android dependencies. State is a compact string. */
final class ChannelHealthPolicy {
  static final double HALF_LIFE_MS = 3600000.0;
  static final long EVIDENCE_VIEW_MS = 5 * 60000L, EVIDENCE_VIEW_CAP_MS = 24L * 3600000L;
  static final int EVIDENCE_STALLS = 3, EVIDENCE_STALL_CAP = 24;
  static final double STALLS_PER_HOUR_BAD = 6.0, MIN_RATE_HOURS = 5.0 / 60.0;
  static final long PROBE_EXPIRY_MS = 7L * 24 * 3600000L;
  static final double PROBE_MAX_WEIGHT = 0.5, PROBE_ALPHA = 0.3;
  static final int PROBE_MIN_COUNT = 2;
  static final long MAX_HEARTBEAT_MS = 60000L;
  static final int BASE = 0x0B2A5B, BAD = 0x29394F;

  /** viewMs/stalls are decayed by viewing time only. */
  static final class State {
    double viewMs, stalls, probeBad; // probeBad 0..1 EWMA
    long evView; int evStalls, probeN; long probeAt, touched;
    String encode() { return viewMs + "|" + stalls + "|" + probeBad + "|" + evView + "|" + evStalls + "|" + probeN + "|" + probeAt + "|" + touched; }
    static State decode(String s) {
      State st = new State();
      if (s == null) return st;
      try {
        String[] p = s.split("\\|", -1);
        if (p.length != 8) return new State();
        st.viewMs = clampD(Double.parseDouble(p[0]), 0, 1e12); st.stalls = clampD(Double.parseDouble(p[1]), 0, 1e6);
        st.probeBad = clampD(Double.parseDouble(p[2]), 0, 1); st.evView = Math.max(0, Math.min(EVIEW(), Long.parseLong(p[3])));
        st.evStalls = Math.max(0, Math.min(EVIDENCE_STALL_CAP, Integer.parseInt(p[4]))); st.probeN = Math.max(0, Math.min(1000, Integer.parseInt(p[5])));
        st.probeAt = Long.parseLong(p[6]); st.touched = Long.parseLong(p[7]);
      } catch (RuntimeException e) { return new State(); }
      return st;
    }
  }
  private static long EVIEW() { return EVIDENCE_VIEW_CAP_MS; }
  static double clampD(double v, double lo, double hi) { return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v)); }

  static boolean validViewing(long ms) { return ms > 0 && ms <= MAX_HEARTBEAT_MS; }

  static State viewing(State s, long ms, long now) {
    if (!validViewing(ms)) return s;
    double decay = Math.pow(0.5, ms / HALF_LIFE_MS);
    s.viewMs = s.viewMs * decay + ms; s.stalls *= decay;
    s.evView = Math.min(EVIDENCE_VIEW_CAP_MS, s.evView + ms); s.touched = now;
    return s;
  }
  static State stall(State s, long now) {
    s.stalls += 1; s.evStalls = Math.min(EVIDENCE_STALL_CAP, s.evStalls + 1); s.touched = now; return s;
  }
  /** ratio = throughput / bitrate. Failed or ratio < 1 counts as bad; healthy probes only recover probe part. */
  static State probe(State s, double ratio, boolean ok, long now) {
    if (Double.isNaN(ratio) || Double.isInfinite(ratio) || ratio < 0 || ratio > 1000) return s;
    double bad = !ok ? 0.7 : clampD((1.5 - ratio) / 1.0, 0, 1); // temporary failure never full bad
    boolean fresh = s.probeN > 0 && now - s.probeAt <= PROBE_EXPIRY_MS;
    s.probeBad = fresh ? s.probeBad + PROBE_ALPHA * (bad - s.probeBad) : bad;
    s.probeN = fresh ? Math.min(1000, s.probeN + 1) : 1; s.probeAt = now; s.touched = now; return s;
  }
  /** 0 = original blue, 1 = fully desaturated. */
  static double badness(State s, long now) {
    double w = 0;
    if (s.evView >= EVIDENCE_VIEW_MS || s.evStalls >= EVIDENCE_STALLS) {
      double hours = Math.max(s.viewMs / 3600000.0, MIN_RATE_HOURS);
      w = clampD(s.stalls / hours / STALLS_PER_HOUR_BAD, 0, 1);
    }
    double p = 0;
    long age = now - s.probeAt;
    if (s.probeN >= PROBE_MIN_COUNT && age >= 0 && age < PROBE_EXPIRY_MS)
      p = PROBE_MAX_WEIGHT * s.probeBad * (1.0 - (double) age / PROBE_EXPIRY_MS);
    return clampD(w + (1 - w) * p, 0, 1);
  }
  static int color(State s, long now) {
    double b = badness(s, now);
    int r = mix(BASE >> 16 & 255, BAD >> 16 & 255, b), g = mix(BASE >> 8 & 255, BAD >> 8 & 255, b), bl = mix(BASE & 255, BAD & 255, b);
    return 0xFF000000 | r << 16 | g << 8 | bl;
  }
  private static int mix(int a, int b, double t) { return (int) Math.round(a + (b - a) * t); }
  static double contrastWhite(int rgb) {
    double l = lin(rgb >> 16 & 255) * 0.2126 + lin(rgb >> 8 & 255) * 0.7152 + lin(rgb & 255) * 0.0722;
    return 1.05 / (l + 0.05);
  }
  private static double lin(int c) { double v = c / 255.0; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }
}
