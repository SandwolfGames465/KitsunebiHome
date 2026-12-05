package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Real launcher: bars hide only while the control hint strip is shown, baseline restored on touch. API 28 legacy flags. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ImmersiveBarsRobolectricTest {
  MainActivity a; ActivityController<MainActivity> controller;
  void prefs(String kind){
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",true).putBoolean("dataHidden",true).putString("homeApps","").putString("tabs","home,apps").putBoolean("tabsCustomized",true).commit();
    app.getSharedPreferences("last_input",0).edit().clear().putString(LastInput.PREF,kind).commit();
  }
  void storage(){Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setPackagesForCallingUid("com.android.cts.kitsunebihome");Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setPackagesForUid(android.os.Process.myUid(),"com.android.cts.kitsunebihome");Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setPackagesForUid(RuntimeEnvironment.getApplication().getApplicationInfo().uid,"com.android.cts.kitsunebihome");}
  void start(String kind){prefs(kind);if(Build.VERSION.SDK_INT>=30)storage();controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();layout();}
  @After public void after(){if(controller!=null)controller.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  void layout(){a.root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));a.root.layout(0,0,1920,1080);}
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  View decor(){return a.getWindow().getDecorView();}
  int flags(){return decor().getSystemUiVisibility();}
  boolean hidden(){
    if(Build.VERSION.SDK_INT>=30){WindowInsetsController c=a.getWindow().getInsetsController();return a.immersive.applied&&c.getSystemBarsBehavior()==WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE;}
    return (flags()&ImmersiveBars.FLAGS)==ImmersiveBars.FLAGS;
  }
  int requested(){
    try{Object vri=decor().getClass().getMethod("getViewRootImpl").invoke(decor());Object ic=vri.getClass().getMethod("getInsetsController").invoke(vri);return (Integer)ic.getClass().getMethod("getRequestedVisibleTypes").invoke(ic);}catch(Exception e){throw new AssertionError(e);}
  }
  static final int BARS=WindowInsets.Type.statusBars()|WindowInsets.Type.navigationBars();
  void touch(){MotionEvent t=MotionEvent.obtain(100,101,MotionEvent.ACTION_DOWN,2,2,0);t.setSource(InputDevice.SOURCE_TOUCHSCREEN);LastInput.note(a,t);t.recycle();drain();a.updateHint();}

  @Test public void hintShownHidesBarsAndStripKeepsBottomEdge(){
    start("generic");assertEquals(View.VISIBLE,a.hint.getVisibility());assertTrue(hidden());
    ViewGroup strip=(ViewGroup)a.hint.getParent();layout();
    int pb=a.root.getPaddingBottom(),pt=a.root.getPaddingTop();touch();layout();assertEquals(pb,a.root.getPaddingBottom());assertEquals(pt,a.root.getPaddingTop());a.updateHint();RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"generic").commit();a.updateHint();layout();
    assertEquals(a.root.getHeight(),strip.getBottom());
  }
  @Test public void touchHidesHintAndRestoresExactBaseline(){
    prefs("generic");if(Build.VERSION.SDK_INT>=30)storage();controller=Robolectric.buildActivity(MainActivity.class).create();a=controller.get();
    int base=Build.VERSION.SDK_INT<30?flags():0;
    controller.start().resume().visible();layout();assertTrue(hidden());
    touch();assertEquals(View.GONE,a.hint.getVisibility());assertFalse(a.immersive.applied);assertFalse(a.immersive.wanted);
    if(Build.VERSION.SDK_INT<30)assertEquals(0,flags()&ImmersiveBars.FLAGS);
    else assertEquals(WindowInsetsController.BEHAVIOR_DEFAULT,a.getWindow().getInsetsController().getSystemBarsBehavior());
  }
  @Test public void actualInsetsControllerRequestsHideThenRestore(){
    if(Build.VERSION.SDK_INT<30)return;
    start("touch");assertEquals(BARS,requested()&BARS);
    RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"generic").commit();a.updateHint();
    assertEquals(0,requested()&BARS);
    touch();assertEquals(BARS,requested()&BARS);
    for(int i=0;i<3;i++){RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"gamepad").commit();a.updateHint();assertEquals(0,requested()&BARS);touch();assertEquals(BARS,requested()&BARS);}
  }
  @Test public void legacyUnrelatedAndPreexistingBitsRetainedExactlyAcrossCycles(){
    if(Build.VERSION.SDK_INT>=30)return;
    start("touch");int unrelated=View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
    int pre=View.SYSTEM_UI_FLAG_FULLSCREEN;
    decor().setSystemUiVisibility(unrelated|pre);int base=flags();assertTrue((base&pre)!=0);
    for(int i=0;i<3;i++){
      RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"generic").commit();a.updateHint();
      assertEquals(ImmersiveBars.FLAGS,flags()&ImmersiveBars.FLAGS);assertEquals(unrelated,flags()&unrelated);
      touch();assertEquals(base,flags());
    }
  }
  WindowInsets insets(int top,int bottom){
    if(Build.VERSION.SDK_INT>=30)return new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(),android.graphics.Insets.of(0,top,0,0)).setInsets(WindowInsets.Type.navigationBars(),android.graphics.Insets.of(0,0,0,bottom)).build();
    return new WindowInsets(new android.graphics.Rect(0,top,0,bottom));
  }
  void assertFitsPolicy(){
    // Current MainActivity owns visible insets explicitly. Framework fitting would pad twice.
    // Historical dependency-control revisions used framework fitting instead.
    assertEquals(Boolean.getBoolean("home.historical"),a.root.getFitsSystemWindows());
  }
  @Test public void hiddenBarsSendNoInsetAndStripTouchesBottomThenNormalInsetsReturn(){
    for(int i=0;i<3;i++){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start("touch");
      a.root.dispatchApplyWindowInsets(insets(48,96));layout();assertEquals(48,a.root.getPaddingTop());assertEquals(96,a.root.getPaddingBottom());
      RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"generic").commit();a.updateHint();
      assertTrue(hidden());
      if(Build.VERSION.SDK_INT<30)assertEquals(ImmersiveBars.FLAGS,flags()&ImmersiveBars.FLAGS);
      a.root.dispatchApplyWindowInsets(insets(0,0));layout();
      assertEquals(0,a.root.getPaddingTop());assertEquals(0,a.root.getPaddingBottom());
      ViewGroup strip=(ViewGroup)a.hint.getParent();assertEquals(a.root.getHeight(),strip.getBottom());assertEquals(0,a.root.getHeight()-strip.getBottom());
      touch();a.root.dispatchApplyWindowInsets(insets(48,96));layout();
      assertEquals(48,a.root.getPaddingTop());assertEquals(96,a.root.getPaddingBottom());assertFitsPolicy();
    }
  }
  @Test public void touchStartNeverHidesBars(){
    start("touch");assertEquals(View.GONE,a.hint.getVisibility());assertFalse(a.immersive.applied);assertFalse(hidden());
    a.immersive.reapply();a.onWindowFocusChanged(true);controller.pause().resume();assertFalse(a.immersive.applied);
    assertFalse(hidden());
  }
  @Test public void controllerAfterTouchHidesAgainAndKeepsOriginalBaseline(){
    start("touch");int base=flags();
    for(String k:new String[]{"gamepad","generic","touch","googletv","touch"}){
      RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,k).commit();a.updateHint();
      boolean shown=a.hint.getVisibility()==View.VISIBLE;assertEquals(k,shown,a.immersive.applied);if(!shown&&Build.VERSION.SDK_INT<30)assertEquals(base&~ImmersiveBars.FLAGS,flags()&~ImmersiveBars.FLAGS);
    }
  }
  @Test public void persistedInputRestoredOnRecreateResumeAndFocus(){
    start("gamepad");assertTrue(hidden());
    controller.pause().resume();assertTrue(hidden());
    if(Build.VERSION.SDK_INT<30){decor().setSystemUiVisibility(0);}
    a.onWindowFocusChanged(true);assertTrue(hidden());
    controller.pause().stop().destroy();
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();layout();assertTrue(hidden());
    RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"touch").commit();
    controller.pause().stop().destroy();controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();assertFalse(a.immersive.applied);assertFalse(hidden());
  }
  @Test public void touchFocusAndResumeNeverForceBarsBackHidden(){
    start("generic");touch();for(int i=0;i<3;i++){a.onWindowFocusChanged(true);controller.pause().resume();}
    assertFalse(a.immersive.applied);if(Build.VERSION.SDK_INT<30)assertEquals(0,flags()&View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
  }
  @Test public void repeatedUpdateHintIsIdempotentAndKeepsOneBaseline(){
    start("generic");int base=Build.VERSION.SDK_INT<30?flags():0;
    for(int i=0;i<5;i++)a.updateHint();assertTrue(hidden());touch();
    if(Build.VERSION.SDK_INT<30)assertEquals(0,flags()&View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
  }
  @Test public void statusIpLabelIsNotAnImmersiveTrigger(){
    start("touch");a.statusIp.refresh();a.updateHint();assertFalse(a.immersive.applied);
  }
  @Test public void layoutAndTranslucentFlagsUntouched(){
    start("generic");assertFitsPolicy();
    int f=a.getWindow().getAttributes().flags;
    assertTrue((f&WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)!=0);assertTrue((f&WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)!=0);
    touch();f=a.getWindow().getAttributes().flags;assertTrue((f&WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)!=0);assertFitsPolicy();
  }
  static final int[] IGNORED={KeyEvent.KEYCODE_POWER,KeyEvent.KEYCODE_VOLUME_UP,KeyEvent.KEYCODE_VOLUME_DOWN,KeyEvent.KEYCODE_VOLUME_MUTE,KeyEvent.KEYCODE_MUTE,KeyEvent.KEYCODE_CAMERA,
    KeyEvent.KEYCODE_SLEEP,KeyEvent.KEYCODE_WAKEUP,KeyEvent.KEYCODE_SOFT_SLEEP,KeyEvent.KEYCODE_HOME,KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_APP_SWITCH,KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_ASSIST,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_NEXT,KeyEvent.KEYCODE_MEDIA_STOP,KeyEvent.KEYCODE_BRIGHTNESS_UP,KeyEvent.KEYCODE_HEADSETHOOK,KeyEvent.KEYCODE_UNKNOWN};
  static final int[] SOURCES={InputDevice.SOURCE_KEYBOARD,InputDevice.SOURCE_DPAD,InputDevice.SOURCE_GAMEPAD,InputDevice.SOURCE_UNKNOWN};
  static long clk=200000;
  KeyEvent key(int code,int src,int action){long t=clk+=10;return new KeyEvent(t,t,action,code,0,0,7,0,0,src);}
  @Test public void ignoredHardwareKeysKeepTouchHiddenAndBarsNormal(){
    start("generic");assertTrue(hidden());touch();assertEquals(View.GONE,a.hint.getVisibility());assertFalse(hidden());
    for(int s:SOURCES)for(int c:IGNORED)for(int act:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP}){
      a.dispatchKeyEvent(key(c,s,act));drain();a.updateHint();
      String m="code "+c+" src "+s;
      assertEquals(m,"touch",LastInput.kind(RuntimeEnvironment.getApplication()));
      assertEquals(m,View.GONE,a.hint.getVisibility());assertFalse(m,hidden());assertFalse(m,a.immersive.wanted);
      if(Build.VERSION.SDK_INT>=30)assertTrue(m,(requested()&BARS)==BARS);
    }
  }
  @Test public void ignoredKeysLeaveVisibleHintsUnchanged(){
    start("generic");String text=((TextView)a.hint.getChildAt(0)).getText().toString();
    for(int c:IGNORED){a.dispatchKeyEvent(key(c,InputDevice.SOURCE_KEYBOARD,KeyEvent.ACTION_DOWN));drain();a.updateHint();
      assertEquals("generic",LastInput.kind(RuntimeEnvironment.getApplication()));assertEquals(View.VISIBLE,a.hint.getVisibility());assertTrue(hidden());assertEquals(text,((TextView)a.hint.getChildAt(0)).getText().toString());}
  }
  @Test public void validDpadAndGamepadStillActivateAfterIgnoredKeys(){
    int[] valid={KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_START};
    for(int v:valid){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start("touch");assertEquals(View.GONE,a.hint.getVisibility());
      a.dispatchKeyEvent(key(KeyEvent.KEYCODE_VOLUME_UP,InputDevice.SOURCE_KEYBOARD,KeyEvent.ACTION_DOWN));drain();a.updateHint();assertEquals(View.GONE,a.hint.getVisibility());
      a.dispatchKeyEvent(key(v,InputDevice.SOURCE_GAMEPAD,KeyEvent.ACTION_DOWN));drain();a.updateHint();
      assertEquals("code "+v,View.VISIBLE,a.hint.getVisibility());assertTrue(hidden());
    }
  }
}
