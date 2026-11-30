package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import org.videolan.libvlc.interfaces.IVLCVout;

/** The video surface plus the transparent subtitles surface libVLC needs for GLES blending (same wiring as VLC's VideoHelper). */
final class PlayerSurfaces {
  final SurfaceView video;
  final SurfaceView subtitles;

  PlayerSurfaces(Context c) {
    video = new SurfaceView(c);
    subtitles = new SurfaceView(c);
    subtitles.setZOrderMediaOverlay(true);
    subtitles.getHolder().setFormat(PixelFormat.TRANSLUCENT);
    subtitles.setFocusable(false);
    subtitles.setClickable(false);
  }

  /** Adds video, then subtitles above it, at the bottom of root so cover and OSD views stay on top. */
  void addTo(FrameLayout root) {
    root.addView(video, 0, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    root.addView(subtitles, 1, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
  }

  /** Attaches both views in VLC's order. Returns false when views were already attached. */
  boolean attach(IVLCVout out, IVLCVout.OnNewVideoLayoutListener listener) {
    if (out.areViewsAttached()) return false;
    out.setVideoView(video);
    out.setSubtitlesView(subtitles);
    out.attachViews(listener);
    return true;
  }

  /** Gives both surfaces the same size so subtitles line up with the picture. */
  void resize(int width, int height) {
    size(video, width, height);
    size(subtitles, width, height);
  }

  private static void size(SurfaceView v, int width, int height) {
    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
    if (lp.width != width || lp.height != height) { lp.width = width; lp.height = height; v.setLayoutParams(lp); }
  }
}
