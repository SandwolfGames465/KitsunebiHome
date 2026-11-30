package com.android.cts.kitsunebihome;

/** Closed caption state. Default Off disables only the SPU selection; enumeration stays alive so late ES can appear. */
final class CaptionController {
  /** libVLC's own per-media switch: stops auto-selection (HLS DEFAULT=YES) but explicit setSpuTrack still works. */
  static final String OFF_MEDIA_OPTION = ":sub-language=none";
  interface Store { boolean get(); void set(boolean on); }
  interface Port { int[] ids(); String[] names(); int current(); boolean select(int id); }
  static final String NONE = "No captions available";
  private final Store store; private Port port;
  private String picked;
  private boolean noTracks;
  CaptionController(Store s) { store = s; }
  void attach(Port p) { port = p; }
  boolean enabled() { return store.get(); }
  /** New channel or media: forget any per-stream pick. The global On/Off stays. */
  void reset() { picked = null; noTracks = false; }
  static int count(int[] ids) { int n = 0; if (ids != null) for (int i : ids) if (i >= 0) n++; return n; }
  int trackCount() { return port == null ? 0 : count(port.ids()); }
  /** Real tracks only: VLC's "Disable" entry (id -1) is not a caption track. */
  String[] trackNames() {
    if (port == null) return new String[0];
    int[] ids = port.ids(); String[] names = port.names(); int n = Math.min(ids == null ? 0 : ids.length, names == null ? 0 : names.length), c = 0;
    String[] out = new String[n];
    for (int i = 0; i < n; i++) if (ids[i] >= 0) out[c++] = names[i] == null || names[i].trim().isEmpty() ? "Track " + ids[i] : names[i].trim();
    return java.util.Arrays.copyOf(out, c);
  }
  private int idAt(int index) {
    int[] ids = port.ids(); int c = 0;
    for (int i = 0; ids != null && i < ids.length; i++) if (ids[i] >= 0 && c++ == index) return ids[i];
    return -1;
  }
  /** Applies the current On/Off state to the player. Call again whenever ES lists change. */
  void apply() {
    if (port == null) return;
    int cur = port.current();
    if (!enabled()) { noTracks = false; if (cur >= 0) port.select(-1); return; }
    String[] names = trackNames();
    if (names.length == 0) { noTracks = true; return; }
    noTracks = false;
    int want = 0;
    if (picked != null) for (int i = 0; i < names.length; i++) if (names[i].equals(picked)) want = i;
    int id = idAt(want);
    if (id >= 0 && id != cur) port.select(id);
  }
  /** Returns true when the press toggled. Only the first DOWN counts, never repeats. */
  boolean toggleKey(boolean down, int repeat) {
    if (!down || repeat != 0) return false;
    toggle(); return true;
  }
  void toggle() { store.set(!enabled()); apply(); }
  void pick(int index) {
    String[] names = trackNames();
    if (index < 0 || index >= names.length) return;
    picked = names[index]; store.set(true); apply();
  }
  boolean multiple() { return trackCount() > 1; }
  /** Row text for the CC mini-menu entry. */
  String statusText() {
    if (!enabled()) return "Off";
    if (trackCount() == 0) return NONE;
    String[] n = trackNames(); int cur = port == null ? -1 : port.current(); int[] ids = port.ids(); int c = 0;
    for (int i = 0; ids != null && i < ids.length; i++) if (ids[i] >= 0) { if (ids[i] == cur) return n[c]; c++; }
    return "On";
  }
  boolean noTracksNow() { return noTracks; }
}
