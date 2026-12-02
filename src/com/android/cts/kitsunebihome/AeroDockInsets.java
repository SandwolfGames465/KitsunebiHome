package com.android.cts.kitsunebihome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewTreeObserver;

/** Paint only the fitted navigation-bar padding, without changing a single content bound.
 * The normal dock stays clipped by its page. Its glass alone continues in the root overlay.
 * Pre-draw follows paging/row animations; it never posts a frame, blurs, or requests layout. */
final class AeroDockInsets extends Drawable implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
  final MainActivity a;
  final View host;
  final AeroDockBackground glass;
  final Rect bottom = new Rect(), left = new Rect(), right = new Rect();
  private final Rect next = new Rect();
  private final int[] rootLocation = new int[2], hostLocation = new int[2];
  private View root;
  private ViewTreeObserver observer;
  private int screenX, screenY;

  AeroDockInsets(MainActivity activity, View view, AeroDockBackground background) {
    a = activity; host = view; glass = background;
    host.addOnAttachStateChangeListener(this);
    if (host.isAttachedToWindow()) onViewAttachedToWindow(host);
  }
  @Override public void onViewAttachedToWindow(View v) {
    if (root != null || a.insetRoot() == null) return;
    root = a.insetRoot();
    root.getOverlay().add(this);
    observer = host.getViewTreeObserver();
    observer.addOnPreDrawListener(this);
    update();
  }
  @Override public void onViewDetachedFromWindow(View v) {
    if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
    observer = null;
    if (root != null) root.getOverlay().remove(this);
    root = null;
    bottom.setEmpty(); left.setEmpty(); right.setEmpty();
  }
  private boolean region(Rect r, int l, int t, int rr, int b) {
    if (l >= rr || t >= b) next.setEmpty(); else next.set(l, t, rr, b);
    if (r.equals(next)) return false;
    r.set(next); return true;
  }
  void update() {
    if (root == null) return;
    boolean changed = false;
    if (root != a.insetRoot() || !host.isShown() || host.getBackground() != glass || !AeroDockBackground.enabled(a.sp)
        || (root.getPaddingLeft() == 0 && root.getPaddingRight() == 0 && root.getPaddingBottom() == 0)) {
      changed |= region(bottom, 0, 0, 0, 0);
      changed |= region(left, 0, 0, 0, 0);
      changed |= region(right, 0, 0, 0, 0);
    } else {
      root.getLocationOnScreen(rootLocation); host.getLocationOnScreen(hostLocation);
      if (screenX != rootLocation[0] || screenY != rootLocation[1]) {
        screenX = rootLocation[0]; screenY = rootLocation[1]; changed = true;
      }
      int w = root.getWidth(), h = root.getHeight();
      int il = root.getPaddingLeft(), ir = root.getPaddingRight(), ib = root.getPaddingBottom();
      int hl = hostLocation[0] - screenX, hr = hl + host.getWidth();
      // Extend into a safe inset only on the edge the host actually touches.
      int l = hl <= il ? 0 : Math.max(0, hl);
      int r = hr >= w - ir ? w : Math.min(w, hr);
      int t = Math.max(root.getPaddingTop(), hostLocation[1] - screenY);
      // The side strips stop before the bottom strip so translucent tint is never doubled.
      changed |= region(bottom, l, ib == 0 ? h : h - ib, r, h);
      changed |= region(left, l, t, Math.min(il, r), h - ib);
      changed |= region(right, Math.max(w - ir, l), t, r, h - ib);
    }
    if (getBounds().width() != root.getWidth() || getBounds().height() != root.getHeight()) {
      setBounds(0, 0, root.getWidth(), root.getHeight()); changed = true;
    }
    if (changed) invalidateSelf();
  }
  @Override public boolean onPreDraw() { update(); return true; }
  @Override public void draw(Canvas c) {
    draw(c, bottom); draw(c, left); draw(c, right);
  }
  private void draw(Canvas c, Rect r) {
    if (!r.isEmpty()) glass.drawGlass(c, r, screenX + r.left, screenY + r.top, false);
  }
  @Override public void setAlpha(int alpha) {}
  @Override public void setColorFilter(ColorFilter filter) {}
  @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
