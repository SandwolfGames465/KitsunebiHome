package com.android.cts.kitsunebihome;
import android.os.Build;
import android.view.View;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.SurfaceHolder;
import android.widget.FrameLayout;
import org.videolan.libvlc.interfaces.IVLCVout;

/** The video surface plus a transparent subtitles surface, wired like VLC's VideoHelper. It allows android-display output and decoded layout callbacks; the GLES fallback remains possible. */
final class PlayerSurfaces {
  final SurfaceView video;
  final SurfaceView subtitles;

  PlayerSurfaces(Context c) {
    video = new SurfaceView(c);
    subtitles = new SurfaceView(c);
    subtitles.setZOrderMediaOverlay(true);
    subtitles.getHolder().setFormat(PixelFormat.TRANSLUCENT);
    SurfaceProbe.watchSubtitles(subtitles);
    for (SurfaceView v : new SurfaceView[] {video, subtitles}) { v.setFocusable(false); v.setClickable(false); v.setFocusableInTouchMode(false); noHighlight(v); }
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
    SurfaceProbe.resize(video,subtitles,width,height);
    size(video, width, height);
    size(subtitles, width, height);
  }

  private static void size(SurfaceView v, int width, int height) {
    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
    if (lp.width != width || lp.height != height) { lp.width = width; lp.height = height; v.setLayoutParams(lp); }
  }
  /** API 26+ draws a translucent default focus highlight over a focused view in non-touch mode. Video containers must never get it. Key handling and focusability are unchanged. */
  static void noHighlight(View... vs) { if (Build.VERSION.SDK_INT >= 26) for (View v : vs) if (v != null) v.setDefaultFocusHighlightEnabled(false); }
}
