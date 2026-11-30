package com.android.cts.kitsunebihome;

import android.view.InputDevice;
import android.view.KeyEvent;

/** Identity and visible terminology only. Never changes Android key mappings.
 * Device-reported VID/PID identifies a hint family, not authenticity.
 * Unknown pads stay generic, including names like "Wireless Controller".
 * Research and accepted IDs are documented in docs/controller-hints.md.
 */
final class ControllerHints {
  private ControllerHints() {}
  static boolean known(String family) {
    return "xbox360".equals(family) || "xbox".equals(family) || "ds4".equals(family) || "ds3".equals(family);
  }
  static String family(InputDevice device) {
    if (device == null) return "";
    return family(device.getVendorId(), device.getProductId(), device.getSources(), device.isVirtual());
  }
  static String family(int vendor, int product, int sources, boolean virtual) {
    if (virtual || ((sources & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD
        && (sources & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK)) return "";
    if (vendor == 0x054c && product == 0x0268) return "ds3";
    if (vendor == 0x054c && (product == 0x05c4 || product == 0x09cc || product == 0x0ba0)) return "ds4";
    if (vendor == 0x045e) {
      switch (product) {
        case 0x028e: case 0x028f: case 0x0291: case 0x02a9: case 0x0719:
          return "xbox360";
        case 0x02d1: case 0x02dd: case 0x02e3: case 0x02ea: case 0x0b00:
        case 0x0b12: case 0x02fd: case 0x0b20: case 0x0b13: case 0x0b05: case 0x0b22:
          return "xbox"; // One/Series naming, not a claim to distinguish BLE models.
        default: return "";
      }
    }
    return "";
  }
  static String buttonName(String family, int key) {
    if (!known(family)) return KeyEvent.keyCodeToString(key);
    if ("ds4".equals(family) || "ds3".equals(family)) {
      switch (key) {
        case KeyEvent.KEYCODE_BUTTON_A: return "Cross";
        case KeyEvent.KEYCODE_BUTTON_B: return "Circle";
        case KeyEvent.KEYCODE_BUTTON_X: return "Square";
        case KeyEvent.KEYCODE_BUTTON_Y: return "Triangle";
        case KeyEvent.KEYCODE_BUTTON_L1: return "L1";
        case KeyEvent.KEYCODE_BUTTON_R1: return "R1";
        case KeyEvent.KEYCODE_BUTTON_L2: return "L2";
        case KeyEvent.KEYCODE_BUTTON_R2: return "R2";
        case KeyEvent.KEYCODE_BUTTON_THUMBL: return "L3";
        case KeyEvent.KEYCODE_BUTTON_THUMBR: return "R3";
        case KeyEvent.KEYCODE_BUTTON_SELECT: return "ds3".equals(family) ? "SELECT" : "SHARE";
        case KeyEvent.KEYCODE_BUTTON_START: return "ds3".equals(family) ? "START" : "OPTIONS";
        case KeyEvent.KEYCODE_BUTTON_MODE: return "PS";
        default: return KeyEvent.keyCodeToString(key);
      }
    }
    switch (key) {
      case KeyEvent.KEYCODE_BUTTON_A: return "A";
      case KeyEvent.KEYCODE_BUTTON_B: return "B";
      case KeyEvent.KEYCODE_BUTTON_X: return "X";
      case KeyEvent.KEYCODE_BUTTON_Y: return "Y";
      case KeyEvent.KEYCODE_BUTTON_L1: return "LB";
      case KeyEvent.KEYCODE_BUTTON_R1: return "RB";
      case KeyEvent.KEYCODE_BUTTON_L2: return "LT";
      case KeyEvent.KEYCODE_BUTTON_R2: return "RT";
      case KeyEvent.KEYCODE_BUTTON_THUMBL: return "Left stick";
      case KeyEvent.KEYCODE_BUTTON_THUMBR: return "Right stick";
      case KeyEvent.KEYCODE_BUTTON_SELECT: return "xbox360".equals(family) ? "Back" : "View";
      case KeyEvent.KEYCODE_BUTTON_START: return "xbox360".equals(family) ? "Start" : "Menu";
      case KeyEvent.KEYCODE_BUTTON_MODE: return "xbox360".equals(family) ? "Guide" : "Xbox";
      default: return KeyEvent.keyCodeToString(key);
    }
  }
  static String hints(String family) {
    if (!known(family)) return "";
    if ("ds3".equals(family)) return "(Cross) Select   (Circle) Back   (Square) Libraries   (Triangle) View Options   (START) Options";
    if ("ds4".equals(family)) return "(Cross) Select   (Circle) Back   (Square) Libraries   (Triangle) View Options   (OPTIONS) Options";
    return "(A) Select   (B) Back   (X) Libraries   (Y) View Options   ("
        + buttonName(family, KeyEvent.KEYCODE_BUTTON_START) + ") Options";
  }
  /** Button names, not extra shortcuts. No unsupported action is advertised. */
  static String legend(String family) {
    if (!known(family)) return "";
    if ("ds3".equals(family)) return "DualShock 3 button names\nSELECT / START / PS; L1 / R1; L2 / R2; L3 / R3 (stick presses). Android mappings are unchanged.";
    if ("ds4".equals(family)) return "DualShock 4 button names\nSHARE / OPTIONS / PS; L1 / R1; L2 / R2; L3 / R3 (stick presses). Android mappings are unchanged.";
    return ("xbox360".equals(family) ? "Xbox 360" : "Xbox One / Series")
        + " button names\n"
        + buttonName(family, KeyEvent.KEYCODE_BUTTON_SELECT) + " / "
        + buttonName(family, KeyEvent.KEYCODE_BUTTON_START) + " / "
        + buttonName(family, KeyEvent.KEYCODE_BUTTON_MODE)
        + "; LB / RB; LT / RT; Left stick / Right stick. Android mappings are unchanged.";
  }
}
