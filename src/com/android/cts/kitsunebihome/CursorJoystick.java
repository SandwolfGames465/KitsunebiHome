package com.android.cts.kitsunebihome;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashSet;

/** Real API34 source capture; pre-34 can only receive the launcher's own MotionEvents. */
final class CursorJoystick {
  final HomeKeyService s;
  final SharedPreferences prefs;
  final java.util.Set<String> knownGames = new HashSet<String>();
  String foreground;
  boolean allowed, subscribed, running, autoMode, awake;
  long policyAt;
  float ax, ay;
  int device = -1;
  long movedAt, startedAt;
  InputManager input;
  CursorJoystick(HomeKeyService service) {
    s=service; prefs=s.getSharedPreferences("k",Context.MODE_PRIVATE);
    try {
      BufferedReader r=new BufferedReader(new InputStreamReader(s.getAssets().open("games.txt")));
      try { String line; int n=0; while ((line=r.readLine())!=null && n++<20000) knownGames.add(line.trim()); }
      finally { r.close(); }
    } catch (Exception ignored) {}
  }
  boolean enabled() { return prefs.getBoolean("xboxCursor",false); }
  static boolean microsoft(InputDevice d) {
    if (d==null || d.getVendorId()!=0x045e || !d.supportsSource(InputDevice.SOURCE_JOYSTICK)) return false;
    int product=d.getProductId();
    for(int p:new int[]{0x028e,0x028f,0x0291,0x02a9,0x0719,0x02d1,0x02dd,0x02e0,0x02e3,0x02ea,0x0b00,0x0b0a,0x0b12,0x02fd,0x0b20,0x0b13,0x0b05,0x0b22})
      if(product==p)return true;
    return false;
  }
  boolean hasController() {
    int[] ids=InputDevice.getDeviceIds();
    for (int i=0;i<Math.min(ids.length,64);i++) if(microsoft(InputDevice.getDevice(ids[i]))) return true;
    return false;
  }
  final SharedPreferences.OnSharedPreferenceChangeListener settings = (sp, key) -> rearm();
  final BroadcastReceiver screenEvents = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) { rearm(); }
  };
  void rearm() {
    s.h.removeCallbacks(watch);
    if (!running) return;
    refresh();
    // Keep the existing input watchdog only when it can serve an enabled, awake controller.
    if (enabled() && awake && hasController()) s.h.postDelayed(watch,250);
  }
  void attach() {
    if (running) return;
    running=true;
    prefs.registerOnSharedPreferenceChangeListener(settings);
    IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
    f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_USER_PRESENT);
    if (Build.VERSION.SDK_INT >= 33) s.registerReceiver(screenEvents,f,Context.RECEIVER_NOT_EXPORTED);
    else s.registerReceiver(screenEvents,f);
    try { input=(InputManager)s.getSystemService(Context.INPUT_SERVICE); input.registerInputDeviceListener(listener,s.h); }
    catch (RuntimeException ignored) {}
    rearm();
  }
  final InputManager.InputDeviceListener listener=new InputManager.InputDeviceListener() {
    public void onInputDeviceAdded(int id) { rearm(); }
    public void onInputDeviceChanged(int id) { clear(); rearm(); }
    public void onInputDeviceRemoved(int id) { clear(); rearm(); }
  };
  final Runnable watch=new Runnable() { public void run() {
    if (!running) return;
    PerformanceReport.note(PerformanceProcess.JOYSTICK_WATCH);
    rearm();
  }};
  void detach() {
    if (!running) return;
    prefs.unregisterOnSharedPreferenceChangeListener(settings);
    try { s.unregisterReceiver(screenEvents); } catch (RuntimeException ignored) {}
    running=false; s.h.removeCallbacks(watch); clear(); capture(false);
    try { if(input!=null)input.unregisterInputDeviceListener(listener); } catch (RuntimeException ignored) {}
  }
  void event(AccessibilityEvent e) {
    if (e==null || e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
    CharSequence p=e.getPackageName();
    if(p==null || p.length()>255) { foreground=null; allowed=false; clear(); refresh(); return; }
    String pkg=p.toString();
    // Accessibility-overlay windows do not establish an underlying foreground app.
    if(pkg.equals(s.getPackageName()) && MainActivity.foreground==null) { clear(); refresh(); return; }
    if(!pkg.equals(foreground)) {
      s.suspendMouse(); foreground=pkg;
    }
    // An existing foreground package can change its Apps/Games override between windows.
    // A real window-state event must not retain the earlier non-game capture policy.
    allowed=enabled() && nonGame(pkg); policyAt=SystemClock.uptimeMillis();
    clear(); refresh();
  }
  boolean nonGame(String pkg) {
    if(pkg==null || pkg.isEmpty() || pkg.equals("android") || pkg.equals("com.android.systemui")) return false;
    try {
      SharedPreferences p=prefs;
      ApplicationInfo info=s.getPackageManager().getApplicationInfo(pkg,0);
      String override=p.getString("ov_"+pkg,null);
      // Match the launcher's explicit Apps/Games override exactly.
      if(override!=null) return !"games".equals(override);
      return !(Build.VERSION.SDK_INT>=26 && info.category==ApplicationInfo.CATEGORY_GAME)
        && (info.flags&ApplicationInfo.FLAG_IS_GAME)==0 && !knownGames.contains(pkg);
    } catch (Exception ignored) { return false; }
  }
  boolean interactive() {
    try {
      android.os.PowerManager pm=(android.os.PowerManager)s.getSystemService(Context.POWER_SERVICE);
      android.app.KeyguardManager km=(android.app.KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE);
      return pm!=null && pm.isInteractive() && km!=null && !km.isKeyguardLocked();
    } catch(RuntimeException ignored) { return false; }
  }
  void refresh() {
    long now=SystemClock.uptimeMillis();
    if(now-policyAt>=1000) { allowed=enabled() && nonGame(foreground); policyAt=now; }
    awake=interactive();
    boolean on=enabled() && allowed && awake && !s.suspended(true) && hasController();
    capture(Build.VERSION.SDK_INT>=34 && on);
    if (!on) {
      clear();
      if(autoMode) { autoMode=false; s.exitMouse(); }
    }
  }
  void capture(boolean on) {
    if(Build.VERSION.SDK_INT<34 || on==subscribed) return;
    try { Api34.capture(s,on); subscribed=on; } catch(RuntimeException ignored) { /* Preserve prior state so a failed unsubscribe is retried. */ }
  }
  static final class Api34 {
    static void capture(HomeKeyService s,boolean on) {
      AccessibilityServiceInfo i=s.getServiceInfo();
      if(i==null) throw new IllegalStateException("Service not connected");
      // This service owns no other generic-motion source. Rebuild, never mask source class bits.
      i.setMotionEventSources(on ? InputDevice.SOURCE_JOYSTICK : 0);
      s.setServiceInfo(i);
    }
  }
  void clear() {
    ax=ay=0; device=-1; movedAt=startedAt=0;
  }
  static float axis(float raw,float flat) {
    if(Float.isNaN(raw)||Float.isInfinite(raw))return 0;
    flat=Math.max(0.12f,Math.min(0.95f,flat));
    float v=Math.min(1,Math.abs(raw));
    return v<=flat ? 0 : Math.copySign((v-flat)/(1-flat),raw);
  }
  static float read(MotionEvent e,InputDevice d,int axis) {
    InputDevice.MotionRange r=d.getMotionRange(axis,e.getSource());
    return r==null ? 0 : axis(e.getAxisValue(axis),r.getFlat());
  }
  /** Called only from actual service-delivered MotionEvents or MainActivity's own dispatch. */
  boolean motion(MotionEvent e,boolean local) {
    if(!enabled() || e==null || !e.isFromSource(InputDevice.SOURCE_JOYSTICK) || !microsoft(e.getDevice()))return false;
    if(local) {
      if(MainActivity.foreground==null || !interactive() || s.suspended(true)) { clear(); return false; }
    } else if(Build.VERSION.SDK_INT<34 || !subscribed || !allowed || !interactive() || s.suspended(true)) {
      clear(); refresh(); return false;
    }
    if(e.getActionMasked()==MotionEvent.ACTION_CANCEL) { clear(); return true; }
    if(e.getActionMasked()!=MotionEvent.ACTION_MOVE)return false;
    long now=SystemClock.uptimeMillis();
    // Ignore queued historical/stale samples instead of inventing global input from keys.
    if(now-e.getEventTime()>250 || e.getEventTime()>now+50)return false;
    if(device!=-1 && device!=e.getDeviceId()) clear();
    device=e.getDeviceId();
    float x=read(e,e.getDevice(),MotionEvent.AXIS_Z), y=read(e,e.getDevice(),MotionEvent.AXIS_RZ);
    if(ax==0 && ay==0 && (x!=0 || y!=0))startedAt=now;
    ax=x; ay=y; movedAt=now;
    if(x!=0 || y!=0) {
      if(!s.mouse) { if(!s.enterMouse()) { clear(); return false; } autoMode=true; }
      s.startTick();
    }
    // API34 captures the complete joystick source, including left-stick events. Local fallback does not.
    return !local || x!=0 || y!=0;
  }
  boolean moving(long now) {
    if(!enabled() || !awake || (!subscribed && MainActivity.foreground==null) ||
       s.suspended(false) || now-movedAt>30000 || device<0) { clear(); return false; }
    return ax!=0 || ay!=0;
  }
  float[] step(long now,long dt,float density) {
    if(!moving(now))return new float[]{0,0};
    float len=(float)Math.hypot(ax,ay), mag=Math.min(1,len);
    float speed=CursorMotion.speed(now-startedAt,density)*mag*mag;
    return new float[]{ax/len*speed*dt/1000f,ay/len*speed*dt/1000f};
  }
}
