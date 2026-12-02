package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.SharedPreferences;

/** One-time defaults for positively identified fresh preference stores, never a migration. */
final class PresentationDefaults {
  static final String KEY = "presentationDefaultsInitialized";
  static void ensure(Context c) {
    SharedPreferences sp = c.getSharedPreferences("k", 0);
    if (sp.contains(KEY)) return;
    ensure(sp, DeviceClassification.read(c).recommendations());
  }
  static void ensure(SharedPreferences sp, DeviceFormFactor.State recommendations) {
    synchronized (PresentationDefaults.class) {
      if (sp.contains(KEY)) return;
      // Existing values have uncertain provenance, even without an onboarding or customization flag.
      boolean fresh = sp.getAll().isEmpty();
      SharedPreferences.Editor edit = sp.edit().putBoolean(KEY, true);
      if (fresh && recommendations == DeviceFormFactor.State.PRESENT) {
        edit.putBoolean("hideDock", true).putBoolean(AeroDockBackground.KEY, false);
      }
      edit.apply();
    }
  }
  private PresentationDefaults() {}
}
