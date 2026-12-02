package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Opens Android caption preferences without writing any system or app caption toggle. */
final class SystemCaptionSettings {
  private SystemCaptionSettings() {}
  static void open(Context c) {
    Intent caption = new Intent(Settings.ACTION_CAPTIONING_SETTINGS);
    try {
      if (caption.resolveActivity(c.getPackageManager()) != null) {
        c.startActivity(caption.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return;
      }
    } catch (RuntimeException unavailable) {
      // Vendor settings can disappear or refuse access after resolution.
    }
    NativeSettings.launch(c, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
  }
}
