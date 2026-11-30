package com.android.cts.kitsunebihome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.SystemClock;
import android.view.ViewConfiguration;

/** A single owned touch, never mouse-button injection. All methods run on the service looper. */
final class CursorPress {
  final HomeKeyService s;
  boolean held, active, inFlight, ending, abandoned;
  float x, y, sentX, sentY, startX, startY;
  long since;
  int generation;
  Path legacy;
  int legacyPoints;
  GestureDescription.StrokeDescription stroke;
  Runnable timeout;
  CursorPress(HomeKeyService service) { s = service; }
  boolean owns() { return held || active; }
  final Runnable hold = new Runnable() { public void run() {
    if (held && !s.suspended(true) && s.mouse) begin(); else cancel();
  }};
  final Runnable next = new Runnable() { public void run() {
    if (!active || inFlight) return;
    if (!s.mouse || s.suspended(true)) ending = true;
    segment(false);
  }};
  void down(float px, float py) {
    if (owns() || s.busy || !s.mouse || SystemClock.uptimeMillis() < s.backoffUntil) return;
    held = true; ending = abandoned = false; x = startX = px; y = startY = py;
    since = SystemClock.uptimeMillis(); legacy = new Path(); legacy.moveTo(px, py); legacyPoints = 1;
    s.h.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
    // A missing release must not keep an injected finger down forever.
    s.h.postDelayed(limit, 30000);
  }
  final Runnable limit = new Runnable() { public void run() { up(false); }};
  void move(float px, float py) {
    if (!held || abandoned) return;
    x = px; y = py;
    if (Build.VERSION.SDK_INT < 26 && legacyPoints < 2048) { legacy.lineTo(x,y); legacyPoints++; }
    if (!active && Math.hypot(x-startX,y-startY) >= s.dpx(6)) begin();
  }
  void begin() {
    s.h.removeCallbacks(hold);
    if (!held || active || s.busy || !s.mouse || s.suspended(true)) return;
    if (Build.VERSION.SDK_INT < 26) return; // API24/25 replay a single bounded stroke on release.
    active = true; s.busy = true; sentX = startX; sentY = startY; stroke = null;
    segment(true);
  }
  void up(boolean allowed) {
    s.h.removeCallbacks(hold); s.h.removeCallbacks(limit);
    if (!held) return;
    held = false;
    if (!allowed || !s.mouse || s.suspended(true)) { cancel(); return; }
    if (active) { ending = true; if (!inFlight) { s.h.removeCallbacks(next); segment(false); } return; }
    if (abandoned) return;
    long elapsed = SystemClock.uptimeMillis() - since;
    if (Build.VERSION.SDK_INT >= 24 && (elapsed >= ViewConfiguration.getLongPressTimeout() || legacyPoints > 1 && Math.hypot(x-startX,y-startY) >= s.dpx(6))) {
      try {
        // No continued-stroke API exists before 26. This is a real touch path, delivered on release.
        s.fly(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(
          legacy,0,Math.max(ViewConfiguration.getLongPressTimeout()+50,Math.min(30000,elapsed)))).build());
      } catch (RuntimeException ignored) {}
    } else s.tap(s.cx,s.cy); // Preserve the existing short-click and optional ADB fallback path.
    legacy = null;
  }
  void cancel() {
    held = false; abandoned = true; ending = true;
    s.h.removeCallbacks(hold); s.h.removeCallbacks(limit); s.h.removeCallbacks(next); legacy = null;
    // The accepted chunk owns the finger until its callback. End that SAME stroke, not a new tap.
    if (active && !inFlight) segment(false);
  }
  void segment(final boolean first) {
    if (Build.VERSION.SDK_INT < 26 || !active || inFlight) return;
    final boolean terminal = ending;
    Path p = new Path(); p.moveTo(sentX,sentY);
    float tx = abandoned ? sentX : x, ty = abandoned ? sentY : y;
    if (!first && (tx != sentX || ty != sentY)) p.lineTo(tx,ty);
    long duration = first ? ViewConfiguration.getLongPressTimeout()+50 : terminal ? 1 : 32;
    try {
      stroke = first ? new GestureDescription.StrokeDescription(p,0,duration,!terminal)
        : stroke.continueStroke(p,0,duration,!terminal);
      if (!first) { sentX = tx; sentY = ty; }
      final int gen = ++generation;
      inFlight = true;
      final GestureDescription g = new GestureDescription.Builder().addStroke(stroke).build();
      timeout = new Runnable() { public void run() {
        if (gen != generation || !active) return;
        // Try one terminal continuation if a platform callback was lost, then fail closed.
        ending = abandoned = true; held = false; inFlight = false;
        if (!terminal) segment(false); else finish(false);
      }};
      s.h.postDelayed(timeout,duration+1500);
      boolean accepted = s.sendGesture(g,new AccessibilityService.GestureResultCallback() {
        @Override public void onCompleted(GestureDescription ignored) {
          if (gen != generation || !active) return;
          s.h.removeCallbacks(timeout); inFlight = false;
          if (terminal) finish(true);
          else s.h.postDelayed(next, 1); // Also safe for synchronous fixture callbacks.
        }
        @Override public void onCancelled(GestureDescription ignored) {
          if (gen == generation && active) finish(false);
        }
      });
      if (!accepted && gen == generation && active) finish(false);
    } catch (RuntimeException ex) { finish(false); }
  }
  void finish(boolean ok) {
    generation++; active = inFlight = held = false; abandoned = true; stroke = null; legacy = null;
    s.h.removeCallbacks(timeout); s.h.removeCallbacks(next); s.h.removeCallbacks(hold); s.h.removeCallbacks(limit);
    s.endFlight(ok,true);
  }
}
