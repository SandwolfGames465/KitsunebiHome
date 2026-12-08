package com.android.cts.kitsunebihome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Touch-only ViewPager-style paging between real page records. Attaches at most the active page and one incoming neighbor. */
final class TabPager extends FrameLayout {
  final MainActivity a;
  private final int slop, fling;
  private float downX, downY, dx;
  private boolean dragging, tracking;
  private int dir, pid;
  private boolean rejected, animCommit, edgeAnim;
  private PageRecord inc;
  private ValueAnimator anim;
  private Runnable iconFlipDone;
  boolean flipForIcon(int direction, Runnable done) {
    if (busy() || a.neighbor(direction) == null || getWidth() <= 0) return false;
    iconFlipDone = done;
    update(-direction * Math.max(slop * 2, 1));
    if (inc == null) { iconFlipDone = null; return false; }
    settle(true); return true;
  }
  private VelocityTracker vt;
  TabPager(MainActivity a) {
    super(a); this.a = a;
    ViewConfiguration vc = ViewConfiguration.get(a);
    slop = vc.getScaledTouchSlop(); fling = vc.getScaledMinimumFlingVelocity() * 4;
    setClipChildren(true);
  }
  boolean busy() { return dragging || anim != null || inc != null; }
  PageRecord incoming() { return inc; }

  @Override public boolean onInterceptTouchEvent(MotionEvent e) {
    int m = e.getActionMasked();
    if (a.iconDrag != null && a.iconDrag.busy()) return false;
    if (m == MotionEvent.ACTION_DOWN) { restart(); start(e); return false; }
    if (m == MotionEvent.ACTION_MOVE && !dragging && tracking) {
      int i = e.findPointerIndex(pid); if (i < 0) return false;
      float x = e.getX(i) - downX, y = e.getY(i) - downY;
      if (vertical(x, y)) { rejected = true; tracking = false; return false; }
      if (horizontal(x, y)) { begin(); return true; }
    }
    if (m == MotionEvent.ACTION_CANCEL || m == MotionEvent.ACTION_UP) tracking = false;
    return dragging;
  }
  @Override public boolean onTouchEvent(MotionEvent e) {
    int m = e.getActionMasked();
    if (m == MotionEvent.ACTION_DOWN) { restart(); start(e); return true; }
    if (vt != null) vt.addMovement(e);
    if (m == MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.getActionIndex()) == pid) {
      boolean was = dragging; tracking = false; rejected = true;
      if (was) finish(true);
      recycle(); return was;
    }
    if (m == MotionEvent.ACTION_MOVE) {
      int i = e.findPointerIndex(pid); if (i < 0) return dragging;
      float x = e.getX(i) - downX, y = e.getY(i) - downY;
      if (!dragging && tracking) {
        if (vertical(x, y)) { rejected = true; tracking = false; }
        else if (horizontal(x, y)) begin();
      }
      if (dragging) { update(x); return true; }
    } else if (m == MotionEvent.ACTION_UP || m == MotionEvent.ACTION_CANCEL) {
      boolean was = dragging; tracking = false;
      if (was) finish(m == MotionEvent.ACTION_CANCEL);
      recycle(); return was;
    }
    return dragging || tracking;
  }
  private boolean vertical(float x, float y) { return Math.abs(y) > slop && Math.abs(y) >= Math.abs(x); }
  private void restart() { if (dragging) abort(); else settleNow(); }
  private boolean horizontal(float x, float y) { return Math.abs(x) > slop && Math.abs(x) > Math.abs(y) * 1.5f; }
  private void start(MotionEvent e) {
    pid = e.getPointerId(0); downX = e.getX(); downY = e.getY(); dx = 0; tracking = true; dragging = false; rejected = false;
    recycle(); vt = VelocityTracker.obtain(); vt.addMovement(e);
  }
  private void recycle() { if (vt != null) { vt.recycle(); vt = null; } }
  private void begin() {
    dragging = true;
    LauncherProbe.get(a).pulse(LauncherProbe.PAGING, this, 220);
    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
  }
  private View activeView() { return a.page == null ? null : a.page.view; }

  private void update(float x) {
    LauncherProbe.get(a).pulse(LauncherProbe.PAGING, this, 220);
    int w = getWidth(); View av = activeView(); if (av == null || w <= 0) return;
    x = Math.max(-w, Math.min(w, x)); dx = x;
    int want = x < 0 ? 1 : -1;
    if (inc != null && want != dir) dropIncoming();
    if (inc == null && x != 0) {
      String id = a.neighbor(want);
      if (id != null) {
        dir = want; PageRecord r = a.obtainRecord(id); inc = r; a.incoming = r; r.view.setTranslationX(dir * w); addView(r.view, new FrameLayout.LayoutParams(-1, -1));
        hide(r.view, true);
      }
    }
    if (inc == null) { av.setTranslationX(x * 0.25f); a.tabProgress(0, 0f); return; }
    av.setTranslationX(x); inc.view.setTranslationX(x + dir * w);
    a.tabProgress(dir, Math.min(1f, Math.abs(x) / w));
  }

  private void dropIncoming() {
    PageRecord r = inc; inc = null; a.incoming = null; dir = 0;
    if (r != null) { removeView(r.view); r.view.setTranslationX(0); a.releaseRecord(r, true); }
    View av = activeView(); if (av != null) av.setTranslationX(0);
  }

  private void finish(boolean cancelled) {
    int w = getWidth(); float vx = 0;
    if (vt != null) { vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); }
    boolean commit = !cancelled && inc != null && w > 0
        && (Math.abs(dx) > w / 2f || (Math.abs(vx) > fling && (vx < 0) == (dir > 0) && Math.abs(dx) > slop));
    settle(commit);
  }

  private void settle(final boolean commit) {
    LauncherProbe.get(a).pulse(LauncherProbe.PAGING, this, 190);
    dragging = false;
    final int w = getWidth(); final View av = activeView();
    if (inc == null && av != null && w > 0 && av.getTranslationX() != 0) {
      ValueAnimator ea = ValueAnimator.ofFloat(av.getTranslationX(), 0); ea.setDuration(160); anim = ea; edgeAnim = true; animCommit = false;
      ea.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator v) { if (anim == v) av.setTranslationX((Float) v.getAnimatedValue()); }});
      ea.addListener(new AnimatorListenerAdapter() {
        boolean cancelled;
        @Override public void onAnimationCancel(Animator x) { cancelled = true; }
        @Override public void onAnimationEnd(Animator x) { if (cancelled || anim != x) return; anim = null; edgeAnim = false; av.setTranslationX(0); }
      });
      ea.start(); return;
    }
    if (inc == null || av == null || w <= 0) { dropIncoming(); a.tabProgress(0, 0f); return; }
    animCommit = commit; edgeAnim = false;
    final float from = dx, to = commit ? -dir * w : 0;
    final PageRecord target = inc; final int d = dir;
    ValueAnimator an = ValueAnimator.ofFloat(from, to); an.setDuration(160); anim = an;
    an.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator v) {
      if (anim != v || inc != target) return;
      float x = (Float) v.getAnimatedValue(); dx = x; av.setTranslationX(x); target.view.setTranslationX(x + d * w);
      a.tabProgress(d, Math.min(1f, Math.abs(x) / w));
    }});
    an.addListener(new AnimatorListenerAdapter() {
      boolean cancelled;
      @Override public void onAnimationCancel(Animator x) { cancelled = true; }
      @Override public void onAnimationEnd(Animator x) { if (cancelled || anim != x) return; anim = null; conclude(commit); }
    });
    an.start();
  }

  private void conclude(boolean commit) {
    PageRecord target = inc; View av = activeView();
    if (target == null) return;
    if (!commit) { dropIncoming(); a.tabProgress(0, 0f); return; }
    PageRecord old = a.page; inc = null; dir = 0;
    a.incoming = old; // old stays alive so duplicate widget checks cover both pages until it is destroyed
    target.view.setTranslationX(0); hide(target.view, false);
    a.promote(target);
    if (av != null) { removeView(av); av.setTranslationX(0); }
    if (old != null) a.releaseRecord(old, true);
    a.incoming = null;
    a.tabProgress(0, 0f);
    Runnable done = iconFlipDone; iconFlipDone = null; if (done != null) done.run();
  }

  /** Completes any running animation toward its final state without leaving two pages. */
  void settleNow() {
    if (anim != null) {
      ValueAnimator an = anim; boolean commit = animCommit, edge = edgeAnim; anim = null; edgeAnim = false; an.cancel();
      if (edge) { View av = activeView(); if (av != null) av.setTranslationX(0); } else conclude(commit);
    }
    else if (inc != null && !dragging) dropIncoming();
  }
  /** Discards any drag or incoming page without committing (tab tap, rotation, destroy). */
  void abort() {
    iconFlipDone = null;
    if (anim != null) { ValueAnimator an = anim; anim = null; edgeAnim = false; an.cancel(); }
    View cv = activeView(); if (cv != null) cv.setTranslationX(0);
    dragging = false; tracking = false; recycle();
    dropIncoming(); a.tabProgress(0, 0f);
  }
  static void hide(View v, boolean off) {
    if (v instanceof ViewGroup) ((ViewGroup) v).setDescendantFocusability(off ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
    v.setImportantForAccessibility(off ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
  }
  boolean isBusy() { return dragging || tracking || anim != null || inc != null; }
  /** Used by MainActivity.select to show a freshly built page. */
  void setPage(View v) {
    abort(); removeAllViews(); hide(v, false); v.setTranslationX(0); addView(v, new FrameLayout.LayoutParams(-1, -1));
  }
}
