package com.android.cts.kitsunebihome;
import android.os.Build;
import android.view.View;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.SurfaceHolder;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicLong;
import android.widget.FrameLayout;
import org.videolan.libvlc.interfaces.IVLCVout;

/** The video surface plus a transparent subtitles surface, wired like VLC's VideoHelper. It allows android-display output and decoded layout callbacks; the GLES fallback remains possible. */
final class PlayerSurfaces {
  // Consent-bounded Java lifecycle observations, not native buffer allocations,
  // cue counts or frame callbacks. No timers, text capture or rendering changes.
  private static volatile long observationDeadline;
  private static long observationSession;
  private static final AtomicLong resizeCalls=new AtomicLong(), sizeChanges=new AtomicLong();
  private static final AtomicLong subtitleLayouts=new AtomicLong(), subtitleCreated=new AtomicLong(),
      subtitleChanged=new AtomicLong(), subtitleDestroyed=new AtomicLong();
  private static boolean observing() { long until=observationDeadline; return until>0&&SystemClock.elapsedRealtime()<until; }
  static synchronized void configureObservations(long session,long remaining) {
    observationDeadline=0;
    if(remaining<=0)return;
    if(session!=observationSession) {
      observationSession=session;resizeCalls.set(0);sizeChanges.set(0);subtitleLayouts.set(0);
      subtitleCreated.set(0);subtitleChanged.set(0);subtitleDestroyed.set(0);
    }
    observationDeadline=SystemClock.elapsedRealtime()+Math.min(remaining,259200000L);
  }
  static String observationSnapshot() {
    return "Java surface lifecycle (not native buffer allocation or caption update totals):\n"
      +"resize-requests="+resizeCalls.get()+" matched-size-changes="+sizeChanges.get()
      +" subtitle-bounds-layouts="+subtitleLayouts.get()+" subtitle-surface-created="+subtitleCreated.get()
      +" subtitle-surface-changed="+subtitleChanged.get()+" subtitle-surface-destroyed="+subtitleDestroyed.get()+"\n";
  }
  final SurfaceView video;
  final SurfaceView subtitles;

  PlayerSurfaces(Context c) {
    video = new SurfaceView(c);
    subtitles = new SurfaceView(c);
    subtitles.setZOrderMediaOverlay(true);
    subtitles.getHolder().setFormat(PixelFormat.TRANSLUCENT);
    subtitles.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(observing())subtitleLayouts.incrementAndGet();});
    subtitles.getHolder().addCallback(new SurfaceHolder.Callback() {
      public void surfaceCreated(SurfaceHolder holder){if(observing())subtitleCreated.incrementAndGet();}
      public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){if(observing())subtitleChanged.incrementAndGet();}
      public void surfaceDestroyed(SurfaceHolder holder){if(observing())subtitleDestroyed.incrementAndGet();}
    });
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
    if(observing()) {
      resizeCalls.incrementAndGet();
      FrameLayout.LayoutParams v=(FrameLayout.LayoutParams)video.getLayoutParams(),s=(FrameLayout.LayoutParams)subtitles.getLayoutParams();
      if(v.width!=width||v.height!=height||s.width!=width||s.height!=height)sizeChanges.incrementAndGet();
    }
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
