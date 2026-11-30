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

/** Optional key service: remappable remote buttons (Home, Mouse mode, Settings, Guide). Watches key events only, reads no screen content. */
public class HomeKeyService extends AccessibilityService {
  final RemoteLearning.KeyTail learnedTail = new RemoteLearning.KeyTail();
  WindowManager wm; View cursor; WindowManager.LayoutParams clp;
  boolean mouse; float cx, cy; int sw, sh; long holdStart; int holdKey;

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
      if (up && !e.isCanceled()) { if (mouse) exitMouse(); else enterMouse(); }
      return true;
    }
    // Cursor navigation wins over learned navigation mappings while in mouse mode.
    boolean cursorKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN ||
      k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT ||
      k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
    if (!(mouse && cursorKey) && RemoteActions.canHandle(this, a)) {
      if (up && !e.isCanceled()) try { RemoteActions.run(this, a); } catch (RuntimeException t) {}
      return true;
    }
    if (!mouse) return false;
    switch (k) {
      case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
        if (up) { holdKey = 0; return true; }
        long now = SystemClock.uptimeMillis();
        if (holdKey != k) { holdKey = k; holdStart = now; }
        float held = Math.min(now - holdStart, 1500) / 1500f;
        float step = dpx(6) + held * dpx(36);
        if (k == KeyEvent.KEYCODE_DPAD_UP) cy -= step; else if (k == KeyEvent.KEYCODE_DPAD_DOWN) cy += step;
        else if (k == KeyEvent.KEYCODE_DPAD_LEFT) cx -= step; else cx += step;
        cx = Math.max(0, Math.min(sw - 1, cx)); cy = Math.max(0, Math.min(sh - 1, cy));
        moveCursor(); return true;
      case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
        if (up) tap(cx, cy);
        return true;
    }
    return false;
  }

  float dpx(int v) { return v * getResources().getDisplayMetrics().density; }

  void enterMouse() {
    if (Build.VERSION.SDK_INT < 24 || mouse) return;
    try {
      wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
      android.util.DisplayMetrics dm = getResources().getDisplayMetrics(); sw = dm.widthPixels; sh = dm.heightPixels;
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
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
      clp.gravity = Gravity.TOP | Gravity.LEFT; clp.x = Math.round(cx); clp.y = Math.round(cy);
      wm.addView(cursor, clp); mouse = true;
    } catch (Throwable t) { mouse = false; cursor = null; }
  }

  void exitMouse() {
    mouse = false; holdKey = 0;
    try { if (cursor != null && wm != null) wm.removeView(cursor); } catch (Throwable t) {}
    cursor = null;
  }

  void moveCursor() {
    try { clp.x = Math.round(cx); clp.y = Math.round(cy); wm.updateViewLayout(cursor, clp); } catch (Throwable t) {}
  }

  void tap(float x, float y) {
    if (Build.VERSION.SDK_INT < 24) return;
    try {
      Path p = new Path(); p.moveTo(x, y);
      GestureDescription.Builder g = new GestureDescription.Builder();
      g.addStroke(new GestureDescription.StrokeDescription(p, 0, 60));
      dispatchGesture(g.build(), null, null);
    } catch (Throwable t) {}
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
