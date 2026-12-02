package com.android.cts.kitsunebihome;

import android.os.SystemClock;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import java.util.concurrent.atomic.AtomicLong;

/** TEMP test builds only. Consent-bounded Java lifecycle observations, not native buffer allocations,
 * cue counts or frame callbacks. No timers, text capture or rendering changes. */
final class SurfaceProbe {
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
  static void watchSubtitles(SurfaceView subtitles) {
    subtitles.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(observing())subtitleLayouts.incrementAndGet();});
    subtitles.getHolder().addCallback(new SurfaceHolder.Callback() {
      public void surfaceCreated(SurfaceHolder holder){if(observing())subtitleCreated.incrementAndGet();}
      public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){if(observing())subtitleChanged.incrementAndGet();}
      public void surfaceDestroyed(SurfaceHolder holder){if(observing())subtitleDestroyed.incrementAndGet();}
    });
  }
  static void resize(SurfaceView video, SurfaceView subtitles, int width, int height) {
    if(!observing())return;
    resizeCalls.incrementAndGet();
    FrameLayout.LayoutParams v=(FrameLayout.LayoutParams)video.getLayoutParams(),s=(FrameLayout.LayoutParams)subtitles.getLayoutParams();
    if(v.width!=width||v.height!=height||s.width!=width||s.height!=height)sizeChanges.incrementAndGet();
  }
}
