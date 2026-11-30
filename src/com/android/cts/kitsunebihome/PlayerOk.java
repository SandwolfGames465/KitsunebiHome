package com.android.cts.kitsunebihome;

/** Pure OK-button routing for the player. Failed-state retry keeps its higher priority. */
final class PlayerOk {
  private PlayerOk() {}
  static final int NONE = 0, COMMIT = 1, RETRY = 2, INFO = 3, MENU = 4, TOGGLE = 5, SELECT = 6;
  static final String[] MENU_LABELS = {"CC", "Signal Info", "Blank Screen"};
  /** Only the first DOWN counts. Menu choices win while the menu is open. */
  static int route(boolean retryRoute, boolean live, boolean digits, boolean bannerVisible, boolean menuOpen, int repeat) {
    if (repeat != 0) return NONE;
    if (live && digits) return COMMIT;
    if (live && retryRoute) return RETRY;
    if (menuOpen) return live ? SELECT : NONE;
    if (!live) return TOGGLE;
    return bannerVisible ? MENU : INFO;
  }
  static boolean isOk(int key) {
    return key == android.view.KeyEvent.KEYCODE_DPAD_CENTER || key == android.view.KeyEvent.KEYCODE_ENTER
        || key == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER || key == android.view.KeyEvent.KEYCODE_BUTTON_A;
  }
}
