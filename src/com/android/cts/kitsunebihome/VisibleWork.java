package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.PowerManager;

/** Cheap gate at existing visible-work entry points, not a polling loop. */
final class VisibleWork {
  static boolean interactive(Context context) {
    PowerManager power = (PowerManager)context.getSystemService(Context.POWER_SERVICE);
    return power != null && power.isInteractive();
  }
}
