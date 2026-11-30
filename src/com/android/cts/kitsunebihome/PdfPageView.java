package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Executors;

/**
 * PDF page view. One single-thread worker owns the PdfRenderer, opens one page at a time and closes it
 * straight after each render. Only a viewport-sized bitmap is ever rendered (bounded, never page-sized).
 * Latest request wins; stale results are dropped.
 */
final class PdfPageView extends View {
  interface Listener { void onPage(int page, int count); void onError(String msg); }

  static final float ZOOM_MIN = 1f, ZOOM_MAX = 8f, ZOOM_STEP = 1.25f;
  static final long MAX_PIXELS = 8L * 1000 * 1000;
  static final int BG = 0xff101010;

  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private PdfRenderer renderer;               // worker thread only
  private ParcelFileDescriptor pfd;           // worker thread only
  private volatile boolean closed;
  private final AtomicReference<Bitmap> pending = new AtomicReference<Bitmap>();
  private volatile int gen;
  private Listener listener;

  private int count, page;
  private float zoom = 1f, panX, panY;        // pan: content centre offset from view centre, px
  private Bitmap shown; private float shownPanX, shownPanY, shownScale = 1f; private int shownGen = -1;
  private float lastPageW = 1, lastPageH = 1;
  private final Paint paint = new Paint();
  private final ScaleGestureDetector scaler;
  private final GestureDetector gestures;

  PdfPageView(Context c) {
    super(c);
    setBackgroundColor(BG);
    scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
      @Override public boolean onScale(ScaleGestureDetector d) { zoomAt(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY()); return true; }
    });
    gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
      @Override public boolean onDown(MotionEvent e) { return true; }
      @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { if (!scaler.isInProgress()) pan(-dx, -dy); return true; }
      @Override public boolean onDoubleTap(MotionEvent e) { if (zoom > 1.01f) fit(); else zoomAt(2.5f, e.getX(), e.getY()); return true; }
    });
  }

  void setListener(Listener l) { listener = l; }
  int pageCount() { return count; }
  int page() { return page; }
  float zoom() { return zoom; }
  boolean isZoomed() { return zoom > 1.01f; }

  /** Opens the document on the worker. fd must be seekable. Ownership of fd passes to this view. */
  void open(final ParcelFileDescriptor fd, final int startPage) {
    worker.execute(new Runnable() { public void run() {
      try {
        pfd = fd; renderer = new PdfRenderer(fd);
        final int n = renderer.getPageCount();
        if (n <= 0) throw new java.io.IOException("This PDF has no pages");
        post2(new Runnable() { public void run() { count = n; page = ReaderPosition.clamp(startPage, 0, n - 1); request(); }});
      } catch (final SecurityException e) { fail("This PDF is password protected and cannot be opened");
      } catch (final RuntimeException e) { fail("Could not open this PDF (damaged or unsupported)");
      } catch (final java.io.IOException e) { fail("Could not open this PDF (damaged or unsupported)");
      } catch (final LinkageError e) { fail("Could not open this PDF (damaged or unsupported)"); }
    }});
  }

  private void fail(final String m) {
    try { if (pfd != null && renderer == null) pfd.close(); } catch (Exception ignore) {}
    post2(new Runnable() { public void run() { if (listener != null) listener.onError(m); }});
  }
  private void post2(Runnable r) { if (!closed) ui.post(r); }

  void goTo(int p) {
    if (count == 0) return;
    int np = ReaderPosition.clamp(p, 0, count - 1);
    if (np == page) { return; }
    page = np; panX = panY = 0; request();
  }
  boolean next() { if (page < count - 1) { goTo(page + 1); return true; } return false; }
  boolean prev() { if (page > 0) { goTo(page - 1); return true; } return false; }

  void zoomIn() { zoomAt(zoom * ZOOM_STEP, getWidth() / 2f, getHeight() / 2f); }
  void zoomOut() { zoomAt(zoom / ZOOM_STEP, getWidth() / 2f, getHeight() / 2f); }
  void fit() { zoom = 1f; panX = panY = 0; request(); }

  void zoomAt(float nz, float fx, float fy) {
    nz = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, nz));
    if (nz == zoom) return;
    float r = nz / zoom, cx = getWidth() / 2f, cy = getHeight() / 2f;
    panX = fx - cx - (fx - cx - panX) * r; panY = fy - cy - (fy - cy - panY) * r;
    zoom = nz; clampPan(); request();
  }

  /** Pan by pixels. Returns true if the view actually moved. */
  boolean pan(float dx, float dy) {
    if (zoom <= 1.01f) return false;
    float ox = panX, oy = panY; panX += dx; panY += dy; clampPan(); request();
    return ox != panX || oy != panY;
  }
  void panStep(int dirX, int dirY) { pan(-dirX * getWidth() / 4f, -dirY * getHeight() / 4f); }
  /** dir is the sign of the pan change: true while panning that way still moves the page. */
  /** Ownership helper: publishes only if fb is still the pending bitmap. */
  static boolean claim(AtomicReference<Bitmap> ref, Bitmap fb) { return ref.compareAndSet(fb, null); }
  static boolean canMove(float pan, float max, int dir) { return dir > 0 ? pan < max - 1 : pan > -max + 1; }
  boolean canPanX(int dir) { return canMove(panX, maxPanX(), dir); }
  boolean canPanY(int dir) { return canMove(panY, maxPanY(), dir); }

  private float scale() { return Math.min(getWidth() / lastPageW, getHeight() / lastPageH) * zoom; }
  private float maxPanX() { return Math.max(0, (lastPageW * scale() - getWidth()) / 2f); }
  private float maxPanY() { return Math.max(0, (lastPageH * scale() - getHeight()) / 2f); }
  private void clampPan() { float mx = maxPanX(), my = maxPanY(); panX = Math.max(-mx, Math.min(mx, panX)); panY = Math.max(-my, Math.min(my, panY)); }

  @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); if (count > 0) request(); }

  private void request() {
    if (closed || count == 0 || getWidth() <= 0 || getHeight() <= 0) return;
    final int g = ++gen, pg = page, vw = getWidth(), vh = getHeight(); final float z = zoom, px = panX, py = panY;
    if (listener != null) listener.onPage(page, count);
    invalidate();
    worker.execute(new Runnable() { public void run() { renderOne(g, pg, vw, vh, z, px, py); }});
  }

  private void renderOne(final int g, int pg, int vw, int vh, float z, float px, float py) {
    if (closed || g != gen || renderer == null) return;      // latest wins: skip superseded work
    PdfRenderer.Page p = null; Bitmap bm = null;
    try {
      p = renderer.openPage(pg);
      final float pw = Math.max(1, p.getWidth()), ph = Math.max(1, p.getHeight());
      float s = Math.min(vw / pw, vh / ph) * z;
      float mx = Math.max(0, (pw * s - vw) / 2f), my = Math.max(0, (ph * s - vh) / 2f);
      px = Math.max(-mx, Math.min(mx, px)); py = Math.max(-my, Math.min(my, py));
      float down = 1f; long px2 = (long) vw * vh; if (px2 > MAX_PIXELS) down = (float) Math.sqrt((double) MAX_PIXELS / px2);
      int bw = Math.max(1, (int) (vw * down)), bh = Math.max(1, (int) (vh * down));
      bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
      bm.eraseColor(BG);
      float tx = vw / 2f - pw * s / 2f + px, ty = vh / 2f - ph * s / 2f + py;
      Canvas cv = new Canvas(bm); cv.scale(down, down);
      Paint white = new Paint(); white.setColor(Color.WHITE);
      cv.drawRect(tx, ty, tx + pw * s, ty + ph * s, white);
      Matrix m = new Matrix(); m.setScale(s * down, s * down); m.postTranslate(tx * down, ty * down);
      p.render(bm, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
      p.close(); p = null;
      final Bitmap fb = bm; final float fpx = px, fpy = py, fdown = down; bm = null;
      Bitmap prev = pending.getAndSet(fb); if (prev != null) prev.recycle();
      if (closed) { Bitmap mine = pending.getAndSet(null); if (mine != null) mine.recycle(); return; }
      ui.post(new Runnable() { public void run() {
        if (!pending.compareAndSet(fb, null)) return;
        if (closed || g != gen) { fb.recycle(); return; }
        Bitmap old = shown; shown = fb; shownGen = g; shownPanX = fpx; shownPanY = fpy; shownScale = fdown;
        lastPageW = pw; lastPageH = ph; clampPan();
        if (old != null) old.recycle();
        invalidate();
      }});
    } catch (final RuntimeException e) { renderFail(bm, g);
    } catch (final OutOfMemoryError e) { renderFail(bm, g);
    } finally { if (p != null) try { p.close(); } catch (RuntimeException ignore) {} }
  }

  private void renderFail(Bitmap bm, final int g) {
    {
      if (bm != null) bm.recycle();
      post2(new Runnable() { public void run() { if (g == gen && listener != null) listener.onError("Could not render this page"); }});
    }
  }

  @Override protected void onDraw(Canvas c) {
    c.drawColor(BG);
    if (shown == null || shown.isRecycled()) return;
    c.save(); c.translate(panX - shownPanX, panY - shownPanY);       // shows the stale frame shifted until the new one arrives
    c.scale(1f / shownScale, 1f / shownScale);
    c.drawBitmap(shown, 0, 0, paint);
    c.restore();
  }

  @Override public boolean onTouchEvent(MotionEvent e) { scaler.onTouchEvent(e); gestures.onTouchEvent(e); return true; }

  /** Serialises closing behind any queued render, then releases the renderer and fd. */
  void close() {
    closed = true; gen++;
    worker.execute(new Runnable() { public void run() {
      try { if (renderer != null) renderer.close(); } catch (RuntimeException ignore) {}
      try { if (pfd != null) pfd.close(); } catch (java.io.IOException ignore) {} catch (RuntimeException ignore) {}
      renderer = null; pfd = null;
    }});
    worker.shutdown();
    ui.removeCallbacksAndMessages(null);
    Bitmap pb = pending.getAndSet(null); if (pb != null) pb.recycle();
    if (shown != null) { shown.recycle(); shown = null; }
  }
}
