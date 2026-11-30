package com.android.cts.kitsunebihome;

/**
 * Pure scale policy for the Live TV receiver banner. The reference is a nominal 1080p TV box
 * at 540dp window height (1920x1080 at density 2). This is an assumed reference, not a measured device.
 * Landscape: one continuous factor = windowHeightDp / 540, capped at 1 so the 1080p look is unchanged.
 * Portrait: factor 1 with the existing compact layout.
 */
final class BannerScale {
  static final float REFERENCE_HEIGHT_DP = 540f;
  static final float MIN_FACTOR = 0.5f;
  static final float MIN_TEXT_SP = 8f;
  private BannerScale() {}
  static boolean landscape(int widthDp, int heightDp) { return widthDp > heightDp; }
  static float factor(int widthDp, int heightDp) {
    if (!landscape(widthDp, heightDp) || heightDp <= 0) return 1f;
    return Math.max(MIN_FACTOR, Math.min(1f, heightDp / REFERENCE_HEIGHT_DP));
  }
  static float size(float base, float f) { return f >= 1f ? base : Math.max(Math.min(base, MIN_TEXT_SP), base * f); }
  static float dp(float base, float f) { return base * f; }
}
