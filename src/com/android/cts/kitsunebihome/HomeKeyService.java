package com.android.cts.kitsunebihome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

/** Mouse cursor design after austinauyeung/C9 (Apache License 2.0, Copyright 2025 Austin Au-Yeung); only the ideas (accessibility overlay, dispatchGesture, edge scroll) are used, no source copied.
 * Optional key service: remappable remote buttons (Home, Mouse mode, Settings, Guide). Watches key events only, reads no screen content. */
public class HomeKeyService extends AccessibilityService {
  final RemoteLearning.KeyTail learnedTail = new RemoteLearning.KeyTail();
  WindowManager wm; View cursor; WindowManager.LayoutParams clp;
  boolean mouse; float cx, cy; int sw, sh, rot = -1;
  final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
  /** One physical key stream we consumed the DOWN of, matched by key/scan/device/downTime. */
  static final class Owned { int kind, key, scan, dev; long down, since; boolean live = true; }
  static final int TOGGLE = 0, DIR = 1, OK = 2;
  final java.util.ArrayList<Owned> owned = new java.util.ArrayList<Owned>();
  boolean ticking, scrolling; long lastTick, moveStart, edgeSince, scrollBackoff; int scrollGen;

  static volatile boolean connected;
  @Override protected void onServiceConnected() { super.onServiceConnected(); connected = true; }
  @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
  @Override public void onInterrupt() {}
  @Override public boolean onUnbind(Intent i) { connected = false; GlobalOsd.dismiss(); exitMouse(); return super.onUnbind(i); }
  @Override public void onDestroy() { connected = false; GlobalOsd.dismiss(); exitMouse(); super.onDestroy(); }

  void open(String tab) {
    GlobalOsd.dismiss();
    try {
      Intent i = new Intent(this, MainActivity.class);
      if (tab != null) i.putExtra("openTab", tab); else i.putExtra("goHome", true);
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
      startActivity(i);
      PlayerActivity.stopCurrent(this);
    } catch (Throwable t) {}
  }

  Owned findOwned(KeyEvent e) {
    for (int i = 0; i < owned.size(); i++) {
      Owned o = owned.get(i);
      if (o.key == e.getKeyCode() && o.scan == e.getScanCode() && o.dev == e.getDeviceId() && o.down == e.getDownTime()) return o;
    }
    return null;
  }
  void own(KeyEvent e, int kind) {
    Owned o = new Owned(); o.kind = kind; o.key = e.getKeyCode(); o.scan = e.getScanCode(); o.dev = e.getDeviceId();
    o.down = e.getDownTime(); o.since = SystemClock.uptimeMillis(); owned.add(o);
  }
  boolean ownedEvent(KeyEvent e, Owned o) {
    if (e.getAction() != KeyEvent.ACTION_UP) return true; // repeats and extra downs never act
    owned.remove(o);
    boolean ok = !e.isCanceled();
    if (o.kind == TOGGLE) { if (ok) { if (mouse) exitMouse(); else enterMouse(); } }
    else if (o.kind == OK) { if (ok && o.live && mouse) tap(cx, cy); }
    return true;
  }

  @Override protected boolean onKeyEvent(KeyEvent e) {
    LastInput.note(this, e);
    if (learnedTail.consume(e)) return true;
    // Blank Screen: any key only restores the picture; it never also runs its mapped action.
    if (e.getAction() == KeyEvent.ACTION_DOWN && RemoteControl.blankActive(this)) {
      learnedTail.remember(e);
      try { RemoteControl.send(this, "unblank"); } catch (RuntimeException t) {}
      return true;
    }
    if (RemoteLearning.active()) {
      if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
        GlobalOsd.dismiss();
        learnedTail.remember(e);
        RemoteLearning.capture(e);
      }
      return true;
    }
    int k = e.getKeyCode(); boolean up = e.getAction() == KeyEvent.ACTION_UP;
    Owned own = findOwned(e);
    if (own != null) return ownedEvent(e, own);
    String a = RemoteMap.actionFor(this, e);
    if (GlobalOsd.visible() && GlobalOsd.revalidate(this)) {
      // Overlay owns navigation keys: pass them on to its focused window, never to mapping.
      if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT ||
          k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER ||
          k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_ESCAPE || k == KeyEvent.KEYCODE_BUTTON_A) return false;
      if ("settings".equals(a) || "options".equals(a)) return true; // no toggle, no reopen on the same key up
    }
    if ("mouse".equals(a)) {
      if (Build.VERSION.SDK_INT < 24) return false;
      if (!up && e.getRepeatCount() == 0) own(e, TOGGLE);
      return true; // the whole press is ours; only its owned release toggles
    }
    // Cursor navigation wins over learned navigation mappings while in mouse mode.
    boolean dirKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN ||
      k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
    boolean okKey = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
    if (mouse && (dirKey || okKey)) {
      if (!up && e.getRepeatCount() == 0) {
        own(e, dirKey ? DIR : OK);
        if (dirKey) startTick();
      }
      return true;
    }
    if (RemoteActions.canHandle(this, a)) {
      if (up && !e.isCanceled()) try { RemoteActions.run(this, a); } catch (RuntimeException t) {}
      return true;
    }
    return false;
  }

  /** Test seam only: null in production. */
  interface GestureHook { boolean send(GestureDescription g, GestureResultCallback cb); }
  static GestureHook gestureHook;
  boolean sendGesture(GestureDescription g, GestureResultCallback cb) {
    GestureHook k = gestureHook;
    return k != null ? k.send(g, cb) : dispatchGesture(g, cb, null);
  }

  float dpx(int v) { return v * getResources().getDisplayMetrics().density; }

  void startTick() {
    if (ticking || !mouse) return;
    ticking = true; lastTick = SystemClock.uptimeMillis();
    h.post(tickR);
  }
  final Runnable tickR = new Runnable() { public void run() { tick(); } };

  void tick() {
    if (!mouse) { ticking = false; return; }
    long now = SystemClock.uptimeMillis();
    int dx = 0, dy = 0; long first = now;
    for (int i = 0; i < owned.size(); i++) {
      Owned o = owned.get(i);
      if (o.kind != DIR || !o.live) continue;
      first = Math.min(first, o.since);
      if (o.key == KeyEvent.KEYCODE_DPAD_UP) dy--; else if (o.key == KeyEvent.KEYCODE_DPAD_DOWN) dy++;
      else if (o.key == KeyEvent.KEYCODE_DPAD_LEFT) dx--; else if (o.key == KeyEvent.KEYCODE_DPAD_RIGHT) dx++;
    }
    boolean anyDir = false;
    for (int i = 0; i < owned.size(); i++) if (owned.get(i).kind == DIR && owned.get(i).live) anyDir = true;
    if (!anyDir) { ticking = false; edgeSince = 0; return; }
    refreshBounds();
    long dt = Math.min(Math.max(now - lastTick, 0), 50); lastTick = now;
    float[] d = CursorMotion.step(dx, dy, now - first, dt, getResources().getDisplayMetrics().density);
    cx = Math.max(0, Math.min(sw - 1, cx + d[0])); cy = Math.max(0, Math.min(sh - 1, cy + d[1]));
    if (!moveCursor()) { ticking = false; return; }
    // Edge scroll: holding outward at a screen edge scrolls, one gesture in flight at a time.
    int dir = CursorMotion.edge(cx, cy, sw, sh, dx, dy);
    if (dir == 0) edgeSince = 0;
    else {
      if (edgeSince == 0) edgeSince = now;
      if (now - edgeSince >= 350 && !scrolling && now >= scrollBackoff) edgeScroll(dir);
    }
    h.postDelayed(tickR, 16);
  }

  void refreshBounds() {
    try {
      int r = wm.getDefaultDisplay().getRotation();
      if (r == rot && sw > 0) return;
      rot = r;
      int w, hh;
      if (Build.VERSION.SDK_INT >= 30) { Rect b = wm.getMaximumWindowMetrics().getBounds(); w = b.width(); hh = b.height(); }
      else { android.util.DisplayMetrics dm = new android.util.DisplayMetrics(); wm.getDefaultDisplay().getRealMetrics(dm); w = dm.widthPixels; hh = dm.heightPixels; }
      if (w > 0 && hh > 0) {
        if (sw > 0 && sh > 0) { cx = cx * w / sw; cy = cy * hh / sh; }
        sw = w; sh = hh; cx = Math.max(0, Math.min(sw - 1, cx)); cy = Math.max(0, Math.min(sh - 1, cy));
      }
    } catch (Throwable t) {}
  }

  boolean enterMouse() {
    if (Build.VERSION.SDK_INT < 24 || mouse) return false;
    try {
      wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
      sw = 0; sh = 0; rot = -1; refreshBounds();
      if (sw <= 0) { android.util.DisplayMetrics dm = getResources().getDisplayMetrics(); sw = dm.widthPixels; sh = dm.heightPixels; }
      cx = sw / 2f; cy = sh / 2f;
      cursor = new View(this) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG); Path p = new Path();
        @Override protected void onDraw(Canvas c) {
          float s = dpx(24); p.reset(); p.moveTo(0, 0); p.lineTo(0, s); p.lineTo(s * 0.28f, s * 0.78f); p.lineTo(s * 0.52f, s * 1.1f); p.lineTo(s * 0.68f, s * 1.0f); p.lineTo(s * 0.44f, s * 0.68f); p.lineTo(s * 0.8f, s * 0.64f); p.close();
          fill.setColor(0xffffffff); fill.setStyle(Paint.Style.FILL); c.drawPath(p, fill);
          line.setColor(0xff000000); line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(dpx(2)); c.drawPath(p, line);
        }
      };
      int sz = Math.round(dpx(32));
      clp = new WindowManager.LayoutParams(sz, sz, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
      clp.gravity = Gravity.TOP | Gravity.LEFT; clp.x = Math.round(cx); clp.y = Math.round(cy);
      wm.addView(cursor, clp); mouse = true;
      try { Toast.makeText(this, "Mouse mode on", Toast.LENGTH_SHORT).show(); } catch (Throwable t) {}
      return true;
    } catch (Throwable t) {
      mouse = false; cursor = null;
      try { Toast.makeText(this, "Mouse mode unavailable", Toast.LENGTH_SHORT).show(); } catch (Throwable t2) {}
      return false;
    }
  }

  void exitMouse() {
    boolean was = mouse;
    mouse = false; ticking = false; scrolling = false; scrollGen++; edgeSince = 0;
    h.removeCallbacks(tickR);
    for (int i = 0; i < owned.size(); i++) owned.get(i).live = false; // releases still get consumed, but never act
    try { if (cursor != null && wm != null) wm.removeView(cursor); } catch (Throwable t) {}
    cursor = null;
    if (was) try { Toast.makeText(this, "Mouse mode off", Toast.LENGTH_SHORT).show(); } catch (Throwable t) {}
  }

  /** Fail-open: if the overlay cannot be updated, mouse mode turns itself off and keys return to normal. */
  boolean moveCursor() {
    try { clp.x = Math.round(cx); clp.y = Math.round(cy); wm.updateViewLayout(cursor, clp); return true; }
    catch (Throwable t) { exitMouse(); return false; }
  }

  void tap(float x, float y) {
    if (Build.VERSION.SDK_INT < 24) return;
    try {
      Path p = new Path(); p.moveTo(x, y);
      GestureDescription.Builder g = new GestureDescription.Builder();
      g.addStroke(new GestureDescription.StrokeDescription(p, 0, 60));
      sendGesture(g.build(), null);
    } catch (Throwable t) {}
  }

  void edgeScroll(int dir) {
    final int gen = ++scrollGen; scrolling = true;
    try {
      float x = cx, y = cy, x2 = cx, y2 = cy, mx = sw / 2f, my = sh / 2f;
      // dir 1 up, 2 down, 3 left, 4 right: the finger moves the opposite way.
      if (dir == 1) { x = x2 = cx; y = my; y2 = my + sh * 0.25f; }
      else if (dir == 2) { x = x2 = cx; y = my; y2 = my - sh * 0.25f; }
      else if (dir == 3) { y = y2 = cy; x = mx; x2 = mx + sw * 0.25f; }
      else { y = y2 = cy; x = mx; x2 = mx - sw * 0.25f; }
      Path p = new Path(); p.moveTo(x, y); p.lineTo(x2, y2);
      GestureDescription.Builder g = new GestureDescription.Builder();
      g.addStroke(new GestureDescription.StrokeDescription(p, 0, 350));
      boolean ok = sendGesture(g.build(), new GestureResultCallback() {
        @Override public void onCompleted(GestureDescription d) { if (gen == scrollGen) scrolling = false; }
        @Override public void onCancelled(GestureDescription d) { if (gen == scrollGen) { scrolling = false; scrollBackoff = SystemClock.uptimeMillis() + 500; } }
      });
      if (!ok) { scrolling = false; scrollBackoff = SystemClock.uptimeMillis() + 500; return; }
      h.postDelayed(new Runnable() { public void run() { if (gen == scrollGen && scrolling) { scrolling = false; scrollBackoff = SystemClock.uptimeMillis() + 500; } } }, 1500);
    } catch (Throwable t) { scrolling = false; scrollBackoff = SystemClock.uptimeMillis() + 500; }
  }

  /** Parses each colon-separated entry as a component, so short and long forms compare equal. */
  static boolean listed(String setting, ComponentName me) {
    if (setting == null || me == null) return false;
    for (String entry : setting.split(":")) {
      ComponentName cn = ComponentName.unflattenFromString(entry.trim());
      if (me.equals(cn)) return true;
    }
    return false;
  }
  static boolean enabled(Context c) {
    if (connected) return true;
    try {
      return listed(Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), new ComponentName(c, HomeKeyService.class));
    } catch (Throwable t) { return false; }
  }
}
