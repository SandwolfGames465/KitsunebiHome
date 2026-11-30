package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.*;
import android.os.SystemClock;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real KeyEvent/MotionEvent objects through production LastInput.note under Robolectric API 28. Not hardware tests. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class LastInputEventTest {
  Application app; static long clock=100000;
  @Before public void before(){ app=RuntimeEnvironment.getApplication(); LastInput.device=null; LastInput.deviceId=-1; set("gamepad"); }
  void set(String k){ app.getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,k).commit(); }
  String kind(){ return LastInput.kind(app); }
  static KeyEvent key(int code,int source){ long t=clock+=10; return new KeyEvent(t,t,KeyEvent.ACTION_DOWN,code,0,0,7,0,0,source); }
  static MotionEvent motion(int source,int action){ long t=clock+=10; MotionEvent m=MotionEvent.obtain(t,t,action,1f,1f,0); m.setSource(source); return m; }
  @Test public void systemAndShortcutKeysNeverChangeKindAcrossSources(){
    int[] codes={KeyEvent.KEYCODE_HOME,KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_APP_SWITCH,KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_VOLUME_UP,KeyEvent.KEYCODE_VOLUME_DOWN,
      KeyEvent.KEYCODE_VOLUME_MUTE,KeyEvent.KEYCODE_POWER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER,KeyEvent.KEYCODE_CAPTIONS,KeyEvent.KEYCODE_SETTINGS,
      KeyEvent.KEYCODE_TV_INPUT,KeyEvent.KEYCODE_GUIDE,KeyEvent.KEYCODE_1,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_CHANNEL_UP,KeyEvent.KEYCODE_STAR,KeyEvent.KEYCODE_UNKNOWN};
    int[] sources={InputDevice.SOURCE_KEYBOARD,InputDevice.SOURCE_DPAD,InputDevice.SOURCE_GAMEPAD,InputDevice.SOURCE_KEYBOARD|InputDevice.SOURCE_GAMEPAD,InputDevice.SOURCE_UNKNOWN};
    for(int s:sources) for(int c:codes){ set("generic"); LastInput.note(app,key(c,s)); assertEquals("code "+c+" src "+s,"generic",kind()); }
    set("none"); LastInput.note(app,key(KeyEvent.KEYCODE_HOME,InputDevice.SOURCE_GAMEPAD)); assertEquals("none",kind());
  }
  @Test public void navigationAndGamepadKeysQualify(){
    int[] codes={KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_CENTER,
      KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_BUTTON_X,KeyEvent.KEYCODE_BUTTON_Y,KeyEvent.KEYCODE_BUTTON_THUMBL,KeyEvent.KEYCODE_BUTTON_START};
    for(int c:codes) assertTrue("code "+c,LastInput.qualifies(key(c,InputDevice.SOURCE_DPAD)));
    assertFalse(LastInput.qualifies(key(KeyEvent.KEYCODE_ENTER,InputDevice.SOURCE_DPAD)));
    assertFalse(LastInput.qualifies(key(KeyEvent.KEYCODE_HOME,InputDevice.SOURCE_GAMEPAD)));
  }
  @Test public void virtualNullDeviceDpadKeyClassifiesNoneByDocumentedReason(){
    // Robolectric has no InputDevice for id 7, so a non-gamepad key is a null/virtual device and classify returns none.
    set("generic"); LastInput.note(app,key(KeyEvent.KEYCODE_DPAD_DOWN,InputDevice.SOURCE_DPAD|InputDevice.SOURCE_KEYBOARD)); assertEquals("none",kind());
    set("none"); LastInput.note(app,key(KeyEvent.KEYCODE_MENU,InputDevice.SOURCE_KEYBOARD)); assertEquals("none",kind());
  }
  @Test public void noteSavesGamepadFromTouchAndNoneThenHomePreservesIt(){
    set("touch"); LastInput.note(app,key(KeyEvent.KEYCODE_BUTTON_A,InputDevice.SOURCE_GAMEPAD)); assertEquals("gamepad",kind());
    set("none"); LastInput.note(app,key(KeyEvent.KEYCODE_BUTTON_A,InputDevice.SOURCE_GAMEPAD)); assertEquals("gamepad",kind());
    LastInput.note(app,key(KeyEvent.KEYCODE_HOME,InputDevice.SOURCE_GAMEPAD)); assertEquals("gamepad",kind());
    LastInput.note(app,key(KeyEvent.KEYCODE_BACK,InputDevice.SOURCE_GAMEPAD|InputDevice.SOURCE_KEYBOARD)); assertEquals("gamepad",kind());
  }
  @Test public void touchThenGamepadDpadReenablesGamepad(){
    set("gamepad"); MotionEvent m=motion(InputDevice.SOURCE_TOUCHSCREEN,MotionEvent.ACTION_DOWN);
    try { LastInput.note(app,m); } finally { m.recycle(); }
    assertEquals("touch",kind());
    LastInput.note(app,key(KeyEvent.KEYCODE_DPAD_DOWN,InputDevice.SOURCE_GAMEPAD|InputDevice.SOURCE_DPAD)); assertEquals("gamepad",kind());
  }
  @Test public void joystickMoveFromTouchSavesGamepad(){
    set("touch"); MotionEvent m=motion(InputDevice.SOURCE_JOYSTICK,MotionEvent.ACTION_MOVE);
    try { LastInput.note(app,m); } finally { m.recycle(); }
    assertEquals("gamepad",kind());
  }
  @Test public void gamepadClassificationUnchangedForQualifyingEvent(){
    assertEquals("gamepad",LastInput.classify(null,InputDevice.SOURCE_GAMEPAD,false,false,true));
    assertEquals("generic",LastInput.classify(null,InputDevice.SOURCE_DPAD,false,false,true));
    assertEquals("firetv",LastInput.classify("firetv",InputDevice.SOURCE_GAMEPAD,false,false,true));
    assertEquals("touch",LastInput.classify(null,0,true,false,false));
  }
  @Test public void touchHidesHints(){
    set("gamepad"); LastInput.note(app,motion(InputDevice.SOURCE_TOUCHSCREEN,MotionEvent.ACTION_DOWN)); assertEquals("touch",kind());
  }
  @Test public void joystickMoveQualifiesButOtherMotionDoesNot(){
    assertTrue(LastInput.qualifies(motion(InputDevice.SOURCE_JOYSTICK,MotionEvent.ACTION_MOVE)));
    assertFalse(LastInput.qualifies(motion(InputDevice.SOURCE_MOUSE,MotionEvent.ACTION_HOVER_MOVE)));
    assertFalse(LastInput.qualifies(motion(InputDevice.SOURCE_MOUSE,MotionEvent.ACTION_MOVE)));
    assertFalse(LastInput.qualifies(motion(InputDevice.SOURCE_TRACKBALL,MotionEvent.ACTION_MOVE)));
    assertFalse(LastInput.qualifies(motion(InputDevice.SOURCE_JOYSTICK,MotionEvent.ACTION_HOVER_MOVE)));
    set("generic"); LastInput.note(app,motion(InputDevice.SOURCE_MOUSE,MotionEvent.ACTION_HOVER_MOVE)); assertEquals("generic",kind());
  }
  static long lastTime() throws Exception { java.lang.reflect.Field f=LastInput.class.getDeclaredField("lastTime"); f.setAccessible(true); return f.getLong(null); }
  @Test public void ignoredEventsDoNotAdvanceLastTimeOrDeviceOrWritePrefs() throws Exception {
    set("generic"); LastInput.deviceId=-5; long before=lastTime();
    final int[] writes={0};
    SharedPreferences sp=app.getSharedPreferences("last_input",0);
    SharedPreferences.OnSharedPreferenceChangeListener l=new SharedPreferences.OnSharedPreferenceChangeListener(){ public void onSharedPreferenceChanged(SharedPreferences p,String k){ writes[0]++; }};
    sp.registerOnSharedPreferenceChangeListener(l);
    try {
      LastInput.note(app,key(KeyEvent.KEYCODE_HOME,InputDevice.SOURCE_GAMEPAD));
      LastInput.note(app,key(KeyEvent.KEYCODE_VOLUME_UP,InputDevice.SOURCE_KEYBOARD));
      MotionEvent h=motion(InputDevice.SOURCE_MOUSE,MotionEvent.ACTION_HOVER_MOVE);
      try { LastInput.note(app,h); } finally { h.recycle(); }
      LastInput.note(app,null);
    } finally { sp.unregisterOnSharedPreferenceChangeListener(l); }
    assertEquals(-5,LastInput.deviceId); assertEquals(before,lastTime()); assertEquals(0,writes[0]); assertEquals("generic",kind());
  }
  @Test public void homeServiceStyleKeyDoesNotChangeHint(){
    set("gamepad"); HomeKeyService s=Robolectric.buildService(HomeKeyService.class).create().get();
    s.onKeyEvent(key(KeyEvent.KEYCODE_HOME,InputDevice.SOURCE_KEYBOARD)); assertEquals("gamepad",kind());
    s.onKeyEvent(key(KeyEvent.KEYCODE_BACK,InputDevice.SOURCE_KEYBOARD)); assertEquals("gamepad",kind());
  }
}
