package com.android.cts.kitsunebihome;

/** Central Live TV end/failure policy. Pure state, no Android types. */
final class LiveFailurePolicy {
  static final int IGNORE = 0, SHOW_CARD = 1, AUTO_RETUNE = 2, SHOW_ACQUIRE_ERROR = 3;
  static final int END_REACHED = 0, STOPPED = 1, ERROR_OR_STALL = 2;
  static final int MAX_AUTO_RETUNES = 2;
  static final String ACQUIRE_ERROR = "Could not acquire satellite. Press Play or OK to re-tune.";
  boolean everPlayed;
  int autoRetunes;

  /** Manual new channel or manual retry only. Recovery never resets the budget. */
  void reset() { everPlayed = false; autoRetunes = 0; }
  void played() { everPlayed = true; }

  int decide(int event, boolean live, boolean pendingTune, boolean error, boolean userPaused) {
    if (!live || pendingTune || error) return IGNORE;
    if (event == END_REACHED) return everPlayed ? SHOW_CARD : SHOW_ACQUIRE_ERROR;
    if (event == STOPPED && userPaused) return IGNORE;
    if (!everPlayed) return SHOW_ACQUIRE_ERROR;
    if (autoRetunes < MAX_AUTO_RETUNES) { autoRetunes++; return AUTO_RETUNE; }
    return SHOW_ACQUIRE_ERROR;
  }
}
