package com.android.cts.kitsunebihome;

import android.view.KeyEvent;

final class PlayerRetry {
  private PlayerRetry() {}
  static boolean isRetryKey(int key) {
    return key == KeyEvent.KEYCODE_MEDIA_PLAY || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
      || key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
      || key == KeyEvent.KEYCODE_NUMPAD_ENTER || key == KeyEvent.KEYCODE_BUTTON_A;
  }
  static boolean canRetry(boolean error, boolean destroyed, boolean retrying, int uriCount) {
    return error && !destroyed && !retrying && uriCount > 0;
  }
  /** True when this key press must be consumed as a failed-stream retry (first press only). */
  static boolean routes(int key, int repeat, boolean live, boolean error) {
    return repeat == 0 && error && isRetryKey(key) && (live || key == KeyEvent.KEYCODE_MEDIA_PLAY || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
  }
  static final String CARD_MESSAGE = "Your subscription card may be invalid.\nIf it continues to fail: re-insert it and tune again.";
  static final String END_REACHED_MESSAGE = "The server side connection stalled. Press OK or Play to retry.\nYour satellite TV provider may be having technical difficulties.";
  /** Unexpected live stream end/stop only. Not VOD, not while tuning (manual retune), not already failed. */
  static boolean liveStreamEnded(boolean live, boolean endedOrStopped, boolean pendingTune, boolean error) {
    return live && endedOrStopped && !pendingTune && !error;
  }
  static final String LIVE_BUFFER_PREFIX = "Acquiring Satellite: ";
  static final String NAND_BUFFER_PREFIX = "Acquiring NAND data: ";
  static String bufferingText(boolean live, int percent, int cacheMs, boolean software) {
    if (live) return LIVE_BUFFER_PREFIX + percent + "%";
    return NAND_BUFFER_PREFIX + Math.max(0, Math.min(100, percent)) + "%" + (software ? " (software decoder)" : "");
  }
  static boolean isBuffering(String text) {
    return text != null && (text.startsWith("Buffering") || text.startsWith(NAND_BUFFER_PREFIX) || text.startsWith(LIVE_BUFFER_PREFIX));
  }
  static final int BANNER_HOLD = 0, BANNER_START_COUNTDOWN = 1, BANNER_HIDE = 2;
  static boolean pendingPhase(String status) {
    return status != null && (status.startsWith("Tuning") || status.startsWith("Retrying") || isBuffering(status));
  }
  /** One stable banner until a decoded frame and settled playing, then a single normal countdown. */
  static int bannerAction(boolean error, boolean live, boolean hasFrame, boolean pendingTune, String status, boolean countdownStarted) {
    if (error || pendingTune || pendingPhase(status) || (live && !hasFrame)) return BANNER_HOLD;
    if (live && !countdownStarted) return BANNER_START_COUNTDOWN;
    return BANNER_HIDE;
  }
  /** Auto-reveal on buffering: live only before first frame and never for 100%; video unchanged. */
  static boolean autoShowOnBuffer(boolean live, boolean hasFrame, String status) {
    if (!isBuffering(status)) return false;
    return !live || (!hasFrame && !status.endsWith(" 100%"));
  }
}
