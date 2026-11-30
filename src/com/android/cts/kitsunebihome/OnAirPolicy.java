package com.android.cts.kitsunebihome;

import java.util.*;

/** Pure on-air state. Only confirmed evidence hides a channel; unknown is never hidden. */
final class OnAirPolicy {
  static final int UNKNOWN = 0, ON = 1, OFF = 2;
  static final int FAILS_TO_OFF = 2;
  static final long OFF_EXPIRY_MS = 24L * 3600000L;

  static final class State {
    int kind = UNKNOWN, fails; long at;
    String encode() { return kind + "|" + fails + "|" + at; }
    static State decode(String s) {
      State st = new State();
      if (s == null) return st;
      try {
        String[] p = s.split("\\|", -1);
        if (p.length != 3) return new State();
        int k = Integer.parseInt(p[0]), f = Integer.parseInt(p[1]);
        if (k < UNKNOWN || k > OFF) return new State();
        st.kind = k; st.fails = Math.max(0, Math.min(1000, f)); st.at = Long.parseLong(p[2]);
      } catch (RuntimeException e) { return new State(); }
      return st;
    }
  }
  /** Reachable media evidence or a successful tune: on air now. */
  static State seenOn(State s, long now) { s.kind = ON; s.fails = 0; s.at = now; return s; }
  /** High-confidence failed probe. Needs consecutive failures before the channel is called off air. */
  static State seenFail(State s, long now) {
    if (s.at != 0 && (now - s.at < 0 || now - s.at >= OFF_EXPIRY_MS)) { s.kind = UNKNOWN; s.fails = 0; } // stale or future history never counts
    s.fails = Math.min(1000, s.fails + 1); s.at = now;
    if (s.fails >= FAILS_TO_OFF) s.kind = OFF;
    return s;
  }
  /** OFF older than the expiry (or from the future) is unknown again, so it gets rechecked and shown. */
  static int effective(State s, long now) {
    if (s.kind == OFF) { long age = now - s.at; return age >= 0 && age < OFF_EXPIRY_MS ? OFF : UNKNOWN; }
    return s.kind;
  }
  static boolean hidden(int kind) { return kind == OFF; }
  static final int CRIMSON = 0xFFB0102A;
  /** Hide-off-air filter. Keeps order and objects, so canonical numbers (stored on the channel) never change. kinds[i] belongs to in.get(i); unknown/short kinds count as unknown (visible). */
  static <T> List<T> shown(List<T> in, int[] kinds, boolean hide) {
    if (!hide) return in;
    List<T> out = new ArrayList<T>(in.size());
    for (int i = 0; i < in.size(); i++) if (kinds == null || i >= kinds.length || !hidden(kinds[i])) out.add(in.get(i));
    return out;
  }
}
