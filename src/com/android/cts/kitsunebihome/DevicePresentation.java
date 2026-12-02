package com.android.cts.kitsunebihome;

import android.content.Context;

/** Presentation is separate from detection. Only a detected hybrid consumes its saved answer. */
final class DevicePresentation {
  static final String KEY = "hybridPresentation";
  static boolean television(DeviceFormFactor.Kind kind, String choice) {
    return kind == DeviceFormFactor.Kind.TV || kind == DeviceFormFactor.Kind.HYBRID && "tv".equals(choice);
  }
  static boolean television(Context c) {
    return television(DeviceClassification.kind(c), c.getSharedPreferences("k", 0).getString(KEY, null));
  }
  private DevicePresentation() {}
}
