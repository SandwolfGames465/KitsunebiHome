package com.android.cts.kitsunebihome;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One cached, pre-blurred, screen-aligned wallpaper bitmap.
 * Ownership rules: the build thread reads its OWN decode of the wallpaper (never LauncherWallpaper.displayed or any bitmap another class can recycle).
 * A published bitmap is immutable and is NEVER recycled by this class, so any draw holding a reference stays valid; the GC frees it.
 * A bitmap that was not published (cancelled or superseded) was never shared and is recycled immediately.
 * A superseded build is abandoned at every step (after decode, after downscale, between every blur pass), not only at publish.
 */
final class AeroWallpaperCache {
  /** Same asset LauncherWallpaper.refresh opens; exists at assets/launcher-default.png in the live repo. */
  static final String ASSET = "launcher-default.png";
  /** Bumped only by a real system wallpaper change (ACTION_WALLPAPER_CHANGED). Part of the cache key. */
  static final AtomicInteger wallGen = new AtomicInteger();
  private static boolean watching;
  /** Current dock's callback, weak so the static cache never retains an Activity. Runs on the main thread (receiver). */
  private static volatile java.lang.ref.WeakReference<Runnable> sysListener;
  static void onSystemChange(Runnable r) { sysListener = r == null ? null : new java.lang.ref.WeakReference<Runnable>(r); }
  /** Registers once on the application context (no Activity retained). Never per frame. */
  private static Context watchCtx; private static android.content.BroadcastReceiver watchRx;
  @SuppressWarnings("deprecation") static synchronized void watch(Context c) {
    if (watching) return; watching = true;
    watchCtx = c.getApplicationContext();
    watchRx = new android.content.BroadcastReceiver() { public void onReceive(Context x, android.content.Intent i) { wallGen.incrementAndGet(); java.lang.ref.WeakReference<Runnable> w = sysListener; Runnable r = w == null ? null : w.get(); if (r != null) r.run(); }};
    watchCtx.registerReceiver(watchRx, new android.content.IntentFilter(android.content.Intent.ACTION_WALLPAPER_CHANGED));
  }
  /** Unregisters the real receiver so tests never stack duplicate registrations. */
  static synchronized void unwatchForTest() {
    if (watchRx != null && watchCtx != null) { try { watchCtx.unregisterReceiver(watchRx); } catch (RuntimeException e) {} }
    watchRx = null; watchCtx = null; watching = false; sysListener = null;
  }
  interface Listener { void ready(); }
  interface Cancel { boolean now(); }
  /** Test seam, called on the build thread at every cancellation step. Null in production. */
  static volatile Runnable stepHook;
  private static AeroWallpaperCache instance;
  static synchronized AeroWallpaperCache get() { if (instance == null) instance = new AeroWallpaperCache(); return instance; }
  static void resetForTest() { unwatchForTest(); resetCache(); }
  static synchronized void resetCache() { if (instance != null) instance.pool.shutdownNow(); instance = null; stepHook = null; }

  private final ExecutorService pool = Executors.newSingleThreadExecutor();
  private final Handler main = new Handler(Looper.getMainLooper());
  private Bitmap bitmap; private String key = ""; private String building = ""; private String failed = "";
  private int generation, pending;
  /** Number of blur runs started. Tests assert exact deltas. */
  final AtomicInteger blurRuns = new AtomicInteger();
  /** Number of build attempts started (decode included). Tests assert exact deltas. */
  final AtomicInteger attempts = new AtomicInteger();
  private java.lang.ref.WeakReference<Listener> listener; // weak: the static cache must never retain an Activity through its drawable

  /** The published bitmap for this exact key, else null. Safe to draw: it is never recycled while published or after. */
  synchronized Bitmap snapshot(String k) { return bitmap != null && key.equals(k) ? bitmap : null; }
  synchronized boolean has(String k) { return bitmap != null && key.equals(k); }
  /** Test helper: wait until no build is queued or running. */
  synchronized boolean awaitIdle(long ms) throws InterruptedException {
    long end = System.currentTimeMillis() + ms;
    while (pending > 0) { long left = end - System.currentTimeMillis(); if (left <= 0) return false; wait(left); }
    return true;
  }

  /** Main thread only. A hit or an identical build in flight does nothing. A miss supersedes any older build. */
  void request(Context c, final String k, final int sw, final int sh, final boolean useApp, final File appFile, Listener l) {
    final int gen;
    synchronized (this) {
      listener = l == null ? null : new java.lang.ref.WeakReference<Listener>(l);
      if (building.equals(k)) return; // identical build in flight: no-op
      if (has(k) || failed.equals(k)) {
        // Cached or failed key requested again while a DIFFERENT build runs (rapid resize/rotate and back): that build is obsolete. Cancel it so it can neither publish over the cached bitmap nor clear failed. Bitmap and failed are preserved; the worker still decrements pending, so awaitIdle stays correct.
        if (!building.isEmpty()) { generation++; building = ""; }
        return;
      }
      building = k; gen = ++generation; pending++;
    }
    final Context app = c.getApplicationContext();
    final Cancel cancel = new Cancel() { public boolean now() { synchronized (AeroWallpaperCache.this) { return gen != generation; } } };
    pool.execute(new Runnable() { public void run() {
      Bitmap out = null; attempts.incrementAndGet();
      try { out = build(app, sw, sh, useApp, appFile, cancel); } catch (RuntimeException | OutOfMemoryError e) { out = null; }
      boolean publish = false;
      synchronized (AeroWallpaperCache.this) {
        publish = out != null && gen == generation;
        if (publish) { bitmap = out; key = k; failed = ""; }
        else if (out == null && gen == generation) failed = k; // only the current build can fail the key; a superseded one never poisons
        if (gen == generation) building = "";
        pending--; AeroWallpaperCache.this.notifyAll();
      }
      if (out != null && !publish) out.recycle();
      if (publish) main.post(new Runnable() { public void run() {
        Listener x; synchronized (AeroWallpaperCache.this) { java.lang.ref.WeakReference<Listener> w = listener; x = w == null ? null : w.get(); }
        if (x != null) x.ready();
      }});
    }});
  }

  private static boolean stop(Cancel c) { Runnable h = stepHook; if (h != null) h.run(); return c.now(); }

  static Bitmap build(Context c, int sw, int sh, boolean useApp, File appFile, Cancel cancel) {
    if (stop(cancel)) return null; // abandon stale jobs before any decode work
    // Match the visible wallpaper source. A rejected app image stays flat, never system wallpaper.
    Bitmap src = useApp ? decodeApp(c, appFile, sw, sh) : fromSystem(c);
    if (src == null) return null;
    if (stop(cancel)) { src.recycle(); return null; }
    int cw = AeroMath.cacheW(sw), ch = AeroMath.cacheH(sh);
    Bitmap small = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
    int[] q = AeroMath.centerCrop(src.getWidth(), src.getHeight(), sw, sh);
    new Canvas(small).drawBitmap(src, new Rect(q[0], q[1], q[2], q[3]), new Rect(0, 0, cw, ch), new Paint(Paint.FILTER_BITMAP_FLAG));
    src.recycle();
    if (stop(cancel)) { small.recycle(); return null; }
    return blur(small, AeroMath.RADIUS, cancel) ? small : null;
  }

  /** Own decode, bounded to at most about twice the screen size. Never shares a bitmap with LauncherWallpaper. */
  static Bitmap decodeApp(Context c, File f, int sw, int sh) {
    try {
      if (f != null && f.isFile()) {
        // One open descriptor for both passes: a concurrent atomic rename over the path cannot swap images in between.
        try (FileInputStream in = new FileInputStream(f)) {
          Bitmap b = decodePinned(in, sw, sh); if (b != null) return b;
        } catch (IOException ignored) {}
      }
      BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
      try (InputStream in = c.getAssets().open(ASSET)) { BitmapFactory.decodeStream(in, null, o); }
      int sm = sample(o.outWidth, o.outHeight, 2L * sw, 2L * sh); if (sm == 0) return null; o.inSampleSize = sm; o.inJustDecodeBounds = false;
      try (InputStream in = c.getAssets().open(ASSET)) { return BitmapFactory.decodeStream(in, null, o); }
    } catch (Exception | OutOfMemoryError e) { return null; }
  }
  /** Bounds then pixels from the one descriptor of 'in' (rewound between passes). Caller closes. Null when unreadable (decodeApp then tries the asset). Throws IllegalStateException when sample() rejects, so decodeApp returns null (flat) like the old code. */
  static Bitmap decodePinned(FileInputStream in, int sw, int sh) throws IOException {
    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
    BitmapFactory.decodeFileDescriptor(in.getFD(), null, o);
    if (o.outWidth <= 0 || o.outHeight <= 0) return null;
    int sm = sample(o.outWidth, o.outHeight, 2L * sw, 2L * sh); if (sm == 0) throw new IllegalStateException("rejected"); // decodeApp's outer catch turns this into flat, no asset fallback
    o.inSampleSize = sm; o.inJustDecodeBounds = false;
    in.getChannel().position(0);
    return BitmapFactory.decodeFileDescriptor(in.getFD(), null, o);
  }

  static final long MAX_OUT_PIXELS = 4L * 1024 * 1024; // 16MB ARGB hard cap on any decoded bitmap
  /** Power-of-two sample size that bounds BOTH output dimensions by their limits AND total pixels by MAX_OUT_PIXELS. No aspect cap. Returns 0 (reject, caller falls back to flat tint) when the input is non-positive or no finite sample keeps both dimensions at least 1 pixel. Long math only. */
  static int sample(long w, long h, long limitW, long limitH) {
    if (w <= 0 || h <= 0 || limitW <= 0 || limitH <= 0) return 0;
    long s = 1;
    while ((w / s > limitW || h / s > limitH || (w / s) * (h / s) > MAX_OUT_PIXELS) && s < (1L << 30)) s *= 2;
    if (w / s < 1 || h / s < 1 || w / s > limitW || h / s > limitH || (w / s) * (h / s) > MAX_OUT_PIXELS) return 0;
    return (int) s;
  }

  /** System wallpaper into a bitmap this class owns. May be null or blocked on newer Android; then the dock keeps its flat tint. */
  static Bitmap fromSystem(Context c) {
    try { Drawable d = WallpaperManager.getInstance(c).getDrawable(); return d == null ? null : render(d); }
    catch (RuntimeException | OutOfMemoryError e) { return null; }
  }
  /** Renders into a bitmap this class owns. The Drawable may be shared, so its bounds are restored in finally. */
  static Bitmap render(Drawable d) {
    Rect old = new Rect(d.getBounds());
    try {
      long dw = Math.max(1, d.getIntrinsicWidth()), dh = Math.max(1, d.getIntrinsicHeight());
      int s = sample(dw, dh, 1024, 1024); if (s == 0) return null;
      Bitmap b = Bitmap.createBitmap((int) Math.max(1, dw / s), (int) Math.max(1, dh / s), Bitmap.Config.ARGB_8888);
      d.setBounds(0, 0, b.getWidth(), b.getHeight()); d.draw(new Canvas(b)); return b;
    } finally { d.setBounds(old); }
  }

  /** Three box-blur rounds on a tiny bitmap, background thread only. Returns false (bitmap left unpublished) when cancelled between passes. */
  static boolean blur(Bitmap b, int r, Cancel cancel) {
    AeroWallpaperCache self; synchronized (AeroWallpaperCache.class) { self = instance; }
    if (self != null) self.blurRuns.incrementAndGet();
    int w = b.getWidth(), h = b.getHeight(); int[] p = new int[w * h], t = new int[w * h];
    b.getPixels(p, 0, w, 0, 0, w, h);
    for (int n = 0; n < 3; n++) {
      pass(p, t, w, h, r, true); if (stop(cancel)) { b.recycle(); return false; }
      pass(t, p, w, h, r, false); if (stop(cancel)) { b.recycle(); return false; }
    }
    b.setPixels(p, 0, w, 0, 0, w, h); return true;
  }
  private static void pass(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
    int len = horizontal ? w : h, lines = horizontal ? h : w, step = horizontal ? 1 : w, adv = horizontal ? w : 1, div = 2 * r + 1;
    for (int l = 0; l < lines; l++) {
      int base = l * adv, sr = 0, sg = 0, sb = 0;
      for (int i = -r; i <= r; i++) { int px = in[base + Math.min(len - 1, Math.max(0, i)) * step]; sr += px >> 16 & 255; sg += px >> 8 & 255; sb += px & 255; }
      for (int i = 0; i < len; i++) {
        out[base + i * step] = 0xff000000 | (sr / div) << 16 | (sg / div) << 8 | sb / div;
        int add = in[base + Math.min(len - 1, i + r + 1) * step], rem = in[base + Math.max(0, i - r) * step];
        sr += (add >> 16 & 255) - (rem >> 16 & 255); sg += (add >> 8 & 255) - (rem >> 8 & 255); sb += (add & 255) - (rem & 255);
      }
    }
  }
}
