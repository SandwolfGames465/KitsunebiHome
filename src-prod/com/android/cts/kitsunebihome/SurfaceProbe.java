package com.android.cts.kitsunebihome;

import android.view.SurfaceView;

/** Production build: no surface observation. */
final class SurfaceProbe {
  static void watchSubtitles(SurfaceView subtitles) {}
  static void resize(SurfaceView video, SurfaceView subtitles, int width, int height) {}
}
