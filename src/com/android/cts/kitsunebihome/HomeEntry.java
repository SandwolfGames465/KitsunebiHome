package com.android.cts.kitsunebihome;

/** Pending-focus gate for entering the Home favorites grid from the dock (no Android types). */
final class HomeEntry {
  interface Env {
    boolean gridHasFocus();
    boolean sourceHasFocus();
    boolean sourceAttached();
    boolean positionAttached(int pos);
    boolean focus(int pos);
    void scrollTo(int pos);
  }
  final FocusPolicy.Pending pending;
  boolean entering;
  HomeEntry(FocusPolicy.Pending p) { pending = p; }

  /** Start entering at pos from a source that must keep focus until the target resolves. */
  boolean enter(Env e, int pos) {
    if (e.positionAttached(pos)) {
      pending.clear(); entering = false;
      return e.focus(pos);
    }
    entering = true; pending.set(pos); e.scrollTo(pos);
    return true;
  }

  void clear() { pending.clear(); entering = false; }

  /** Called after every layout. */
  void onLayout(Env e) {
    if (pending.pos < 0) { entering = false; return; }
    boolean ok = e.gridHasFocus() || (entering && e.sourceAttached() && e.sourceHasFocus());
    if (!ok) { clear(); return; }
    if (pending.resolve(e.positionAttached(pending.pos))) {
      int p = pending.pos; clear(); e.focus(p);
    }
  }
}
