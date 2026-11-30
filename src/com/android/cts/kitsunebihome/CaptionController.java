package com.android.cts.kitsunebihome;

import java.util.ArrayList;
import java.util.List;

/** Closed caption state. Default Off disables only the SPU selection; enumeration stays alive so late ES can appear.
 *  Every operation reads ONE immutable track snapshot, so a native list changing between reads cannot pick a wrong or out-of-range id. */
final class CaptionController {
  /** libVLC's own per-media switch: stops auto-selection (HLS DEFAULT=YES) but explicit setSpuTrack still works. */
  static final String OFF_MEDIA_OPTION = ":sub-language=none";
  interface Store { boolean get(); void set(boolean on); }
  /** One caption track: native id and display name taken together. */
  static final class Track {
    final int id; final String name;
    Track(int id, String name) { this.id = id; this.name = name == null ? "" : name.trim(); }
    String label() { return name.isEmpty() ? "Track " + id : name; }
  }
  interface Port { Track[] tracks(); int current(); boolean select(int id); }
  static final String NONE = "No captions available";
  private final Store store; private Port port;
  private int pickedId = -1; private int generation;
  private long selectCalls;
  private int lastRequested = -1;
  String diagnostics() { return "SPU enabled=" + enabled() + ", generation=" + generation + ", select calls=" + selectCalls + ", last requested=" + lastRequested; }
  private void select(int id) { selectCalls++; lastRequested = id; port.select(id); }
  private Track[] shown = new Track[0];
  CaptionController(Store s) { store = s; }
  void attach(Port p) { port = p; }
  boolean enabled() { return store.get(); }
  /** New channel or media: forget any per-stream pick, so an id is never reused across channels. The global On/Off stays. */
  void reset() { pickedId = -1; shown = new Track[0]; generation++; }
  int generation() { return generation; }
  /** Real tracks only (VLC's Disable entry has id -1), copied once, immutable to callers. */
  Track[] snapshot() {
    Track[] raw = port == null ? null : port.tracks();
    List<Track> out = new ArrayList<Track>();
    if (raw != null) for (Track t : raw) if (t != null && t.id >= 0) out.add(t);
    return out.toArray(new Track[0]);
  }
  int trackCount() { return snapshot().length; }
  String[] trackNames() { Track[] s = snapshot(); String[] n = new String[s.length]; for (int i = 0; i < n.length; i++) n[i] = s[i].label(); return n; }
  private static Track find(Track[] s, int id) { for (Track t : s) if (t.id == id) return t; return null; }
  /** Applies the current On/Off state to the player. Call again whenever ES lists or the global setting change. */
  void apply() {
    if (port == null) return;
    int cur = port.current();
    if (!enabled()) { if (cur >= 0) select(-1); return; }
    Track[] s = snapshot();
    if (s.length == 0) return;
    Track want = find(s, pickedId);
    if (want == null) { pickedId = -1; want = s[0]; }
    if (want.id != cur) select(want.id);
  }
  /** Returns true when the press toggled. Only the first DOWN counts, never repeats. */
  boolean toggleKey(boolean down, int repeat) {
    if (!down || repeat != 0) return false;
    toggle(); return true;
  }
  void toggle() { store.set(!enabled()); apply(); }
  /** Starts a picker: remembers exactly what is displayed. */
  String[] beginPick() {
    shown = snapshot(); String[] n = new String[shown.length];
    for (int i = 0; i < n.length; i++) n[i] = shown[i].label();
    return n;
  }
  /** Selects the displayed row's actual id after revalidating against the current list. False when it vanished or changed. */
  boolean pickDisplayed(int index) {
    if (index < 0 || index >= shown.length) return false;
    Track want = shown[index], now = find(snapshot(), want.id);
    if (now == null || !now.name.equals(want.name)) return false;
    pickedId = now.id; store.set(true); apply(); return true;
  }
  boolean multiple() { return trackCount() > 1; }
  /** Row text for the CC mini-menu entry. */
  String statusText() {
    if (!enabled()) return "Off";
    Track[] s = snapshot();
    if (s.length == 0) return NONE;
    Track t = find(s, port == null ? -1 : port.current());
    return t == null ? "On" : t.label();
  }
}
