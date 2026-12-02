package com.android.cts.kitsunebihome;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import java.io.File;

/** Dock background: aligned crop of the cached blurred wallpaper, light tint, thin top highlight. Draw only blits a source rect. No live blur and no content capture. */
final class AeroDockBackground extends Drawable {
  static final String KEY = "aeroDock";
  static boolean enabled(android.content.SharedPreferences sp) { return sp.getBoolean(KEY, true); }
  static final int EDGE_TOP = 0, EDGE_LEFT = 1, EDGE_RIGHT = 2;
  /** Which edge carries the thin highlight: top for the bottom dock, the content-facing vertical edge for the side dock. */
  int edge = EDGE_TOP;
  static final int TINT = 0x33ffffff, EDGE_LIGHT = 0x88ffffff, FALLBACK = 0x44203040;
  private final MainActivity a; private final View host;
  private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), fill = new Paint(), line = new Paint();
  private final int[] loc = new int[2];
  private volatile String key;
  /** Strongly held here, weakly by the cache. A real system wallpaper change re-keys and rebuilds (a cache hit if nothing changed), then redraws. */
  private final Runnable sysChanged = new Runnable() { public void run() {
    if (a.isFinishing() || a.isDestroyed() || !enabled(a.sp)) return;
    if (a.dockRow1 == null || a.dockRow1.getParent() != host || host.getBackground() != AeroDockBackground.this) return; // stale: toggled off, Hide Dock, or dock rebuilt
    ensure(); redraw();
  }};
  /** Strong ref held here (the cache holds it weakly), so the cache never retains the Activity and the callback lives as long as this drawable. */
  private final AeroWallpaperCache.Listener ready = new AeroWallpaperCache.Listener() { public void ready() { redraw(); }};
  /** Last source rect blitted (cached-bitmap pixels), for tests. Null while the flat fallback was drawn. */
  int[] lastSource, lastInsetSource; int blits;
  final AeroDockInsets insets;
  AeroDockBackground(MainActivity activity, View hostView) { a = activity; host = hostView; line.setColor(EDGE_LIGHT); insets = new AeroDockInsets(a, host, this); }
  private void redraw() { invalidateSelf(); insets.invalidateSelf(); }
  String key() { return key; }
  /** Called from MainActivity.onResume. No dock or Aero off => no-op. */
  static void refreshOn(MainActivity a) {
    if (a.dockRow1 == null || !(a.dockRow1.getParent() instanceof View)) return;
    Drawable bg = ((View) a.dockRow1.getParent()).getBackground();
    if (bg instanceof AeroDockBackground) ((AeroDockBackground) bg).ensure();
  }
  private File appFile() { return new File(a.getFilesDir(), "launcher-wallpaper"); }
  private boolean useApp() { return a.wallpaper != null && a.wallpaper.drawing; }
  /** Main thread. Call on dock build, resume (wallpaper change) and config change ONLY. Never from draw. A cache hit does nothing. */
  void ensure() {
    if (!enabled(a.sp)) return;
    AeroWallpaperCache.watch(a); AeroWallpaperCache.onSystemChange(sysChanged);
    android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
    boolean app = useApp(); File f = appFile();
    long id = a.sp.getLong("wallVersion", 0);
    if (app) id = id * 31 + f.lastModified() * 7 + 1;
    else if (android.os.Build.VERSION.SDK_INT >= 24) try { id = id * 31 + android.app.WallpaperManager.getInstance(a).getWallpaperId(android.app.WallpaperManager.FLAG_SYSTEM); } catch (RuntimeException e) {}
    int rot = a.getWindowManager().getDefaultDisplay().getRotation();
    String k = AeroMath.key(id, m.widthPixels, m.heightPixels, rot) + (app ? "a" : "s") + (app ? "" : "g" + AeroWallpaperCache.wallGen.get());
    key = k;
    AeroWallpaperCache.get().request(a, k, m.widthPixels, m.heightPixels, app, f, ready);
  }
  @Override public void draw(Canvas c) {
    Rect b = getBounds(); if (b.isEmpty()) return;
    host.getLocationOnScreen(loc);
    drawGlass(c, b, loc[0], loc[1], true);
  }
  /** Same cached wallpaper and tint for the dock and its inset-only continuation. */
  void drawGlass(Canvas c, Rect b, int screenLeft, int screenTop, boolean highlight) {
    String k = key; Bitmap bm = k == null ? null : AeroWallpaperCache.get().snapshot(k); // never recycled, safe even if a newer build publishes mid-draw
    if (bm == null) { fill.setColor(FALLBACK); c.drawRect(b, fill); if (highlight) lastSource = null; else lastInsetSource = null; }
    else {
      android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
      int[] q = AeroMath.source(screenLeft, screenTop, screenLeft + b.width(), screenTop + b.height(), m.widthPixels, m.heightPixels);
      if (highlight) lastSource = q; else lastInsetSource = q; c.drawBitmap(bm, new Rect(q[0], q[1], q[2], q[3]), b, paint); if (highlight) blits++;
    }
    fill.setColor(TINT); c.drawRect(b, fill);
    if (highlight) {
      int w = Math.max(1, a.dp(1));
      if (edge == EDGE_LEFT) c.drawRect(b.left, b.top, b.left + w, b.bottom, line);
      else if (edge == EDGE_RIGHT) c.drawRect(b.right - w, b.top, b.right, b.bottom, line);
      else c.drawRect(b.left, b.top, b.right, b.top + w, line);
    }
  }
  @Override public void setAlpha(int x) {} @Override public void setColorFilter(ColorFilter f) {}
  @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
