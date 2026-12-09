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
 * Optional key service: remappable remote buttons (Home, Mouse mode, Settings, Guide). Watches keys and foreground package changes, reads no screen content. */
public class HomeKeyService extends AccessibilityService {
  final RemoteLearning.KeyTail learnedTail = new RemoteLearning.KeyTail();
  WindowManager wm; View cursor; WindowManager.LayoutParams clp;
  boolean mouse; float cx, cy; int sw, sh;
  final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
  /** One physical key stream we consumed the DOWN of, matched by key/scan/device/downTime. */
  static final class Owned { int kind, key, scan, dev; long down, since; boolean live = true; }
  static final int TOGGLE = 0, DIR = 1, OK = 2;
  final java.util.ArrayList<Owned> owned = new java.util.ArrayList<Owned>();
  boolean ticking, busy; long lastTick, edgeSince, backoffUntil, lastBlankCheck; int flightGen, fails;
  final CursorPress touch = new CursorPress(this);
  CursorJoystick joystick; Owned pressOwner;
  Runnable flightTimeout; android.hardware.display.DisplayManager.DisplayListener displayListener;

  static volatile boolean connected;
  static volatile HomeKeyService instance;
  @Override protected void onServiceConnected() { super.onServiceConnected(); connected = true; instance = this; CarrierReapply.attach(this, this); owned.clear(); joystick = new CursorJoystick(this); joystick.attach(); OsdWindow.register(this); AdbLoopback.automatic(this); }
  @Override public void onAccessibilityEvent(AccessibilityEvent e) { LauncherProbe.note(LauncherProbe.ACCESSIBILITY); if (joystick != null) joystick.event(e); }
  @Override public void onMotionEvent(MotionEvent e) { if (Build.VERSION.SDK_INT >= 34 && joystick != null) joystick.motion(e, false); }
  static boolean localJoystick(MotionEvent e) {
    HomeKeyService s = instance;
    return s != null && s.joystick != null && s.joystick.motion(e, true);
  }
  @Override public void onInterrupt() { suspendMouse(); }
  @Override public boolean onUnbind(Intent i) { CarrierReapply.detach(this); if (joystick != null) joystick.detach(); connected = false; instance = null; OsdWindow.unregister(this); GlobalOsd.dismiss(); OsdDialog.dismissAll(); exitMouse(); owned.clear(); return super.onUnbind(i); }
  @Override public void onDestroy() { CarrierReapply.detach(this); if (joystick != null) joystick.detach(); connected = false; instance = null; OsdWindow.unregister(this); GlobalOsd.dismiss(); OsdDialog.dismissAll(); exitMouse(); owned.clear(); super.onDestroy(); }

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
    for (int i = owned.size() - 1; i >= 0; i--) { Owned x = owned.get(i); if (x.key == e.getKeyCode() && x.scan == e.getScanCode() && x.dev == e.getDeviceId()) { if (pressOwner == x) { touch.cancel(); pressOwner = null; } owned.remove(i); } }
    Owned o = new Owned(); o.kind = kind; o.key = e.getKeyCode(); o.scan = e.getScanCode(); o.dev = e.getDeviceId();
    o.down = e.getDownTime(); o.since = SystemClock.uptimeMillis(); owned.add(o);
  }
  boolean ownedEvent(KeyEvent e, Owned o) {
    if (e.getAction() != KeyEvent.ACTION_UP) return true; // repeats and extra downs never act
    owned.remove(o);
    boolean ok = !e.isCanceled();
    if (o.kind == TOGGLE) { if (ok && o.live) { if (mouse) exitMouse(); else enterMouse(); } }
    else if (o.kind == OK && pressOwner == o) { pressOwner = null; touch.up(ok && o.live && mouse); }
    return true;
  }

  /** Mouse input yields to the OSD, key learning, Blank Screen and interrupts: held state dies, tails are still swallowed. */
  /** Flip RSK: DOWN and short UP pass through untouched; a held RSK toggles mouse mode (initial DOWN already delivered). */
  private boolean rskTracking, rskToggled; private long rskDownTime;
  boolean rskHold(KeyEvent e, boolean up) {
    if (Build.VERSION.SDK_INT < 24 || !CompactClass.is(this) || CompactKeyMap.index(this, e) != 1) { rskTracking = false; rskToggled = false; return false; }
    if (e.getAction() == KeyEvent.ACTION_DOWN) {
      if (e.getRepeatCount() == 0) { rskTracking = true; rskToggled = false; rskDownTime = e.getDownTime(); return false; }
      if (!rskTracking || e.getDownTime() != rskDownTime) return false;
      if (rskToggled) return true;
      boolean longHeld = (e.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0
        || e.getEventTime() - rskDownTime >= android.view.ViewConfiguration.getLongPressTimeout();
      if (!longHeld) return false; // early auto-repeats are still a short press
      rskToggled = true; if (mouse) exitMouse(); else enterMouse(); return true;
    }
    if (up && rskTracking && e.getDownTime() == rskDownTime) { boolean t = rskToggled; rskTracking = false; rskToggled = false; return t; } // canceled UP of a short press also passes through
    return false;
  }

  void suspendMouse() {
    for (int i = 0; i < owned.size(); i++) owned.get(i).live = false;
    ticking = false; edgeSince = 0; h.removeCallbacks(tickR);
    touch.cancel(); pressOwner = null; if (joystick != null) { joystick.clear(); joystick.capture(false); }
    if (!touch.active) endFlight(false, false);
  }
  boolean suspended(boolean checkBlank) {
    if (RemoteLearning.active() || GlobalOsd.visible() || OsdDialog.visible()) return true;
    if (checkBlank) { try { return RemoteControl.blankActive(this); } catch (Throwable t) { return false; } }
    return false;
  }

  @Override protected boolean onKeyEvent(KeyEvent e) {
    LastInput.note(this, e);
    if (suspended(true)) suspendMouse();
    if (learnedTail.consume(e)) return true;
    // Blank Screen: any key only restores the picture; it never also runs its mapped action.
    if (e.getAction() == KeyEvent.ACTION_DOWN && RemoteControl.blankActive(this)) {
      suspendMouse();
      learnedTail.remember(e);
      try { RemoteControl.send(this, "unblank"); } catch (RuntimeException t) {}
      return true;
    }
    if (RemoteLearning.active()) {
      if (!RemoteLearning.accepts(e)) return false;
      suspendMouse();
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
    if (rskHold(e, up)) return true;
    String a = RemoteMap.actionFor(this, e);
    OsdDialog.revalidateAll();
    if ((GlobalOsd.visible() && GlobalOsd.revalidate(this)) || OsdDialog.visible()) {
      suspendMouse();
      // Overlay owns navigation keys: pass them on to its focused window, never to mapping.
      if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT ||
          k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER ||
          k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_ESCAPE || k == KeyEvent.KEYCODE_BUTTON_A) return false;
      if ("settings".equals(a) || "options".equals(a)) return true; // no toggle, no reopen on the same key up
    }
    MainActivity launcher = MainActivity.foreground;
    if (launcher != null && launcher.iconDrag != null && launcher.iconDrag.key(e)) return true;
    if ("mouse".equals(a)) {
      if (Build.VERSION.SDK_INT < 24) return false;
      if (!up && e.getRepeatCount() == 0) own(e, TOGGLE);
      return true; // the whole press is ours; only its owned release toggles
    }
    // Cursor navigation wins over learned navigation mappings while in mouse mode.
    boolean dirKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN ||
      k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
    boolean okKey = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
    if (mouse && (dirKey || okKey)) {
      if (!up && e.getRepeatCount() == 0) {
        own(e, dirKey ? DIR : OK);
        if (dirKey) startTick();
        else if (pressOwner == null && !touch.owns()) {
          pressOwner = findOwned(e);
          touch.down(cx, cy);
        }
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
  interface BoundsHook { int[] bounds(); }
  static BoundsHook boundsHook; // test seam only: null in production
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
    boolean cb = now - lastBlankCheck >= 100; if (cb) lastBlankCheck = now;
    if (suspended(cb)) { suspendMouse(); return; }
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
    boolean stick = joystick != null && joystick.moving(now);
    if (!anyDir && !stick) { ticking = false; edgeSince = 0; return; }
    refreshBounds();
    long dt = Math.min(Math.max(now - lastTick, 0), 50); lastTick = now;
    float[] d = CursorMotion.step(dx, dy, now - first, dt, getResources().getDisplayMetrics().density);
    if (stick) {
      float[] j = joystick.step(now, dt, getResources().getDisplayMetrics().density);
      d[0] += j[0]; d[1] += j[1];
    }
    cx = Math.max(0, Math.min(sw - 1, cx + d[0])); cy = Math.max(0, Math.min(sh - 1, cy + d[1]));
    touch.move(cx, cy);
    if (!moveCursor()) { ticking = false; return; }
    // Edge scroll: holding outward at a screen edge scrolls, one gesture in flight at a time.
    int dir = CursorMotion.edge(cx, cy, sw, sh, dx, dy);
    if (dir == 0 || touch.owns()) edgeSince = 0;
    else {
      if (edgeSince == 0) edgeSince = now;
      if (now - edgeSince >= 350 && !busy && now >= backoffUntil) edgeScroll(dir);
    }
    h.postDelayed(tickR, 16);
  }

  /** Re-reads the real display size every time; scales the cursor if it changed (rotation, resolution, insets). */
  void refreshBounds() {
    try {
      int w, hh;
      BoundsHook bk = boundsHook;
      if (bk != null) { int[] b = bk.bounds(); w = b[0]; hh = b[1]; }
      else if (Build.VERSION.SDK_INT >= 30) { Rect b = wm.getMaximumWindowMetrics().getBounds(); w = b.width(); hh = b.height(); }
      else { android.util.DisplayMetrics dm = new android.util.DisplayMetrics(); wm.getDefaultDisplay().getRealMetrics(dm); w = dm.widthPixels; hh = dm.heightPixels; }
      if (w > 0 && hh > 0 && (w != sw || hh != sh)) {
        if (sw > 0 && sh > 0) { touch.cancel(); pressOwner = null; cx = cx * w / sw; cy = cy * hh / sh; }
        sw = w; sh = hh;
      }
      cx = Math.max(0, Math.min(sw - 1, cx)); cy = Math.max(0, Math.min(sh - 1, cy));
    } catch (Throwable t) {}
  }

  boolean enterMouse() {
    if (Build.VERSION.SDK_INT < 24 || mouse || touch.active) return false;
    try {
      wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
      sw = 0; sh = 0; refreshBounds();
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
      wm.addView(cursor, clp); mouse = true; fails = 0; backoffUntil = 0;
      try {
        final android.hardware.display.DisplayManager dmg = (android.hardware.display.DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        displayListener = new android.hardware.display.DisplayManager.DisplayListener() {
          public void onDisplayAdded(int id) {} public void onDisplayRemoved(int id) {}
          public void onDisplayChanged(int id) { if (mouse) { refreshBounds(); moveCursor(); } }
        };
        dmg.registerDisplayListener(displayListener, h);
      } catch (Throwable t) { displayListener = null; }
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
    mouse = false; ticking = false; edgeSince = 0;
    h.removeCallbacks(tickR); touch.cancel(); pressOwner = null; if (joystick != null) { joystick.clear(); joystick.autoMode = false; }
    if (!touch.active) endFlight(false, false); AdbLoopback.cancel(this);
    for (int i = 0; i < owned.size(); i++) owned.get(i).live = false; // releases still get consumed, but never act
    try { if (displayListener != null) ((android.hardware.display.DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).unregisterDisplayListener(displayListener); } catch (Throwable t) {}
    displayListener = null;
    try { if (cursor != null && wm != null) wm.removeView(cursor); } catch (Throwable t) {}
    cursor = null;
    if (was) try { Toast.makeText(this, "Mouse mode off", Toast.LENGTH_SHORT).show(); } catch (Throwable t) {}
  }

  /** Fail-open: if the overlay cannot be updated, mouse mode turns itself off and keys return to normal. */
  boolean moveCursor() {
    try { clp.x = Math.round(cx); clp.y = Math.round(cy); wm.updateViewLayout(cursor, clp); return true; }
    catch (Throwable t) { exitMouse(); return false; }
  }

  /** One gesture in flight at a time (taps and edge scrolls share it). Every outcome restores state; repeated failure turns mouse mode off. */
  boolean fly(GestureDescription g) { return fly(g, null); }
  boolean fly(GestureDescription g, final int[] points) {
    if (busy || touch.owns() || !mouse || suspended(true) || SystemClock.uptimeMillis() < backoffUntil) return false;
    final int gen = ++flightGen; busy = true;
    flightTimeout = new Runnable() { public void run() { if (gen == flightGen) endFlight(false, true); } };
    h.postDelayed(flightTimeout, 1500);
    boolean sent;
    try {
      sent = sendGesture(g, new GestureResultCallback() {
        @Override public void onCompleted(GestureDescription d) { if (gen == flightGen) endFlight(true, true); }
        @Override public void onCancelled(GestureDescription d) { if (gen == flightGen) fallbackFlight(gen, points); }
      });
    } catch (Throwable t) { sent = false; }
    if (!sent && gen == flightGen) return fallbackFlight(gen, points);
    return sent;
  }
  boolean fallbackFlight(final int gen,int[] points) {
    if(gen!=flightGen||!mouse)return false;
    h.removeCallbacks(flightTimeout);
    flightTimeout=new Runnable(){public void run(){if(gen==flightGen){AdbLoopback.cancel(HomeKeyService.this);endFlight(false,true);}}};
    h.postDelayed(flightTimeout,3500);
    boolean accepted=AdbLoopback.input(this,this,points,new AdbLoopback.Result(){public void done(boolean ok){
      if(gen==flightGen&&mouse)endFlight(ok,true);
    }});
    if(!accepted&&gen==flightGen)endFlight(false,true);
    return accepted;
  }
  void endFlight(boolean ok, boolean count) {
    h.removeCallbacks(flightTimeout); flightTimeout = null;
    flightGen++; busy = false; // later callbacks for the old gesture are stale
    if (!count) return;
    if (ok) { fails = 0; return; }
    backoffUntil = SystemClock.uptimeMillis() + 500;
    if (++fails >= 3) {
      exitMouse();
      try { Toast.makeText(this, "Mouse mode unavailable here", Toast.LENGTH_LONG).show(); } catch (Throwable t) {}
    }
  }

  void tap(float x, float y) {
    if (Build.VERSION.SDK_INT < 24 || !mouse) return;
    refreshBounds(); moveCursor();
    if (!mouse) return;
    x = cx; y = cy;
    try {
      Path p = new Path(); p.moveTo(x, y);
      GestureDescription.Builder g = new GestureDescription.Builder();
      g.addStroke(new GestureDescription.StrokeDescription(p, 0, 60));
      fly(g.build(), new int[]{Math.round(x), Math.round(y)});
    } catch (Throwable t) {}
  }

  /** Finger start and end for an edge scroll (dir 1 up, 2 down, 3 left, 4 right): the finger moves the opposite way, from the screen center on that axis. */
  static float[] swipe(int dir, float cx, float cy, int sw, int sh) {
    float mx = sw / 2f, my = sh / 2f;
    if (dir == 1) return new float[] {cx, my, cx, my + sh * 0.25f};
    if (dir == 2) return new float[] {cx, my, cx, my - sh * 0.25f};
    if (dir == 3) return new float[] {mx, cy, mx + sw * 0.25f, cy};
    return new float[] {mx, cy, mx - sw * 0.25f, cy};
  }
  void edgeScroll(int dir) {
    try {
      float[] w = swipe(dir, cx, cy, sw, sh);
      Path p = new Path(); p.moveTo(w[0], w[1]); p.lineTo(w[2], w[3]);
      GestureDescription.Builder g = new GestureDescription.Builder();
      g.addStroke(new GestureDescription.StrokeDescription(p, 0, 350));
      fly(g.build(), new int[]{Math.round(w[0]), Math.round(w[1]), Math.round(w[2]), Math.round(w[3])});
    } catch (Throwable t) { backoffUntil = SystemClock.uptimeMillis() + 500; }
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
