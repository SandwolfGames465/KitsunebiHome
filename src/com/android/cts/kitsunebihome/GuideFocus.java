package com.android.cts.kitsunebihome;

/** Pure policy for keeping the focused guide channel across redraws. Keyed by channel id, never row index. */
final class GuideFocus {
  static final class Snapshot {
    final String[] ids; final String id; final int index; final boolean program; final long progAnchor;
    final int scrollX, scrollY; final boolean hadFocus;
    Snapshot(String[] ids, int index, boolean program, long progAnchor, int scrollX, int scrollY, boolean hadFocus) {
      this.ids = ids; this.index = index; this.id = ids != null && index >= 0 && index < ids.length ? ids[index] : null;
      this.program = program; this.progAnchor = progAnchor; this.scrollX = scrollX; this.scrollY = scrollY; this.hadFocus = hadFocus;
    }
  }
  private static Snapshot last;
  static synchronized Snapshot get() { return last; }
  static synchronized void clear() { last = null; }
  /** Never replaces a real snapshot with null/empty data (loading placeholder). */
  static synchronized void put(Snapshot s) { if (s != null && s.id != null) last = s; }
  /** Called when focus moves inside the guide: remember it, with hadFocus true. */
  static synchronized void noteFocus(String[] ids, int index, boolean program, long anchor, int sx, int sy) {
    Snapshot s = new Snapshot(ids, index, program, anchor, sx, sy, true); if (s.id != null) last = s;
  }
  /** Marks the snapshot as taken while the body held focus (or not) just before removal. */
  static synchronized void markBeforeRemoval(boolean bodyHadFocus, int sx, int sy) {
    if (last == null) return;
    last = new Snapshot(last.ids, last.index, last.program, last.progAnchor, sx, sy, bodyHadFocus);
  }
  /** Row for the remembered channel id, else nearest surviving neighbour in the old order, else 0. -1 when empty. */
  static int rowFor(Snapshot s, String[] now) {
    if (now == null || now.length == 0) return -1;
    if (s == null || s.id == null) return 0;
    int hit = indexOf(now, s.id); if (hit >= 0) return hit;
    for (int d = 1; s.ids != null && d < s.ids.length; d++) {
      int after = s.index + d, before = s.index - d;
      if (after < s.ids.length && after >= 0) { int h = indexOf(now, s.ids[after]); if (h >= 0) return h; }
      if (before >= 0 && before < s.ids.length) { int h = indexOf(now, s.ids[before]); if (h >= 0) return h; }
    }
    return Math.min(Math.max(0, s.index), now.length - 1);
  }
  static int indexOf(String[] a, String id) { for (int i = 0; i < a.length; i++) if (id.equals(a[i])) return i; return -1; }
  /** Restore only if the grid had focus before removal (or host resume leaves focus in grid), never over headers. */
  static boolean mayRestore(Snapshot s, boolean currentGeneration, boolean windowFocus, boolean focusOutsideGrid, boolean focusInGrid, boolean outsideIsAutoFallback) {
    if (s == null || !currentGeneration || !windowFocus) return false;
    if (focusOutsideGrid && !(outsideIsAutoFallback && s.hadFocus)) return false;
    return s.hadFocus || focusInGrid;
  }
  static int clamp(int v, int content, int viewport) { return Math.max(0, Math.min(v, Math.max(0, content - viewport))); }
  /** Index of the programme cell containing anchor, else the first one starting after it, else the last; -1 if none. */
  static int programIndex(long[] starts, long[] stops, long anchor) {
    if (starts == null || starts.length == 0) return -1;
    for (int i = 0; i < starts.length; i++) if (anchor >= starts[i] && anchor < stops[i]) return i;
    for (int i = 0; i < starts.length; i++) if (starts[i] > anchor) return i;
    return starts.length - 1;
  }
  /** Positive-evidence watch: automatic fallback is only claimed for a matching armed watch that saw it. */
  static final class Watch {
    final Object body; final Runnable cleanup; boolean user, sawAuto;
    Watch(Object body, Runnable cleanup) { this.body = body; this.cleanup = cleanup; }
    void onChange(boolean newInBody, boolean oldGone) {
      if (newInBody) return;
      if (!sawAuto && oldGone) { sawAuto = true; return; }
      user = true;
    }
  }
  private static Watch active;
  static synchronized void arm(Object body, Runnable cleanup) { disarmAny(); active = new Watch(body, cleanup); }
  static synchronized Watch watch() { return active; }
  static synchronized boolean autoFallback(Object body) { return active != null && active.body == body && active.sawAuto && !active.user; }
  /** Only the matching body's watch is removed; a stale callback cannot disarm a newer one. */
  static synchronized void disarm(Object body) { if (active != null && active.body == body) disarmAny(); }
  static synchronized void disarmAny() { if (active != null) { Watch w = active; active = null; if (w.cleanup != null) w.cleanup.run(); } }
}
