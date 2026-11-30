package com.android.cts.kitsunebihome;

/** Live banner deadlines use Handler's uptime clock, independent of decoder events and polling. */
final class PlayerBannerTiming {
  static final long TUNE_MS = 1536, MANUAL_MS = 4000;
  private boolean started, manual, blocked;
  private long deadline;

  void reset() { started = manual = blocked = false; deadline = 0; }
  void block() { blocked = true; deadline = 0; }
  /** Called only by the same displayed-frame proof that snaps acquisition to 100 percent. */
  void movingFrames(long now) {
    if (blocked || started) return;
    started = true;
    if (!manual) deadline = now + TUNE_MS;
  }
  /** Manual ownership lasts for this tune, even if playback starts after its deadline. */
  void manualInfo(long now) {
    if (blocked) return;
    manual = true; deadline = now + MANUAL_MS;
  }
  /** Negative means no hide is armed. Zero means hide now. */
  long remaining(long now) { return blocked || deadline == 0 ? -1 : Math.max(0, deadline - now); }
}
