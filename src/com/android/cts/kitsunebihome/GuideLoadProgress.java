package com.android.cts.kitsunebihome;

/** Real stage progress for the guide load: playlist and XMLTV per slot, then match, save, sort. Never a timer. */
final class GuideLoadProgress {
  static final int PLAYLIST = 0, XMLTV = 1, MATCH = 2, SAVE = 3, SORT = 4, DONE = 5;
  /** Percent 0..100. Within an XMLTV stage the sources done so far count as a fraction; unknown totals give no partial credit. */
  static int percent(int slots, int slot, int phase, int sub, int subTotal) {
    if (slots <= 0) slots = 1;
    double unit = 100.0 / (slots * 2 + 3), done;
    if (phase >= DONE) return 100;
    if (phase >= MATCH) done = slots * 2 + (phase - MATCH);
    else {
      slot = Math.max(0, Math.min(slots - 1, slot));
      done = slot * 2 + (phase == XMLTV ? 1 : 0);
      if (phase == XMLTV && subTotal > 0) done += Math.max(0, Math.min(subTotal, sub)) / (double) subTotal;
    }
    return (int) Math.max(0, Math.min(99, Math.floor(done * unit)));
  }
}
