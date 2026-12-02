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
    /** True while the same page owner/generation is still the active one. */
    boolean ownerActive();
    /** Bounded escape out of the source; only called while the source still holds focus. */
    void escape();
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

  private void fail(Env e) {
    boolean mine = entering && e.ownerActive() && e.sourceAttached() && e.sourceHasFocus();
    clear();
    if (mine) e.escape();
  }

  /** Called after every layout. Gives up after the bounded tries; escapes only if the user has not moved on. */
  void onLayout(Env e) {
    if (pending.pos < 0) { entering = false; return; }
    boolean ok = e.gridHasFocus() || (entering && e.sourceAttached() && e.sourceHasFocus());
    if (!ok) { clear(); return; }
    if (pending.resolve(e.positionAttached(pending.pos))) {
      int p = pending.pos;
      if (!e.focus(p)) { fail(e); return; }
      clear();
    } else if (pending.pos < 0) { fail(e); }
  }
}
