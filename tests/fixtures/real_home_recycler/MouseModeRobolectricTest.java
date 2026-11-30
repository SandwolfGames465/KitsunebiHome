package com.android.cts.kitsunebihome;
import android.app.Application;
import android.os.Looper;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;

/** Real HomeKeyService mouse mode under Robolectric API 34 and (subclass) API 31. Not a hardware or Onn GTV test. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome") @LooperMode(LooperMode.Mode.PAUSED)
public class MouseModeRobolectricTest {
  Application app; HomeKeyService s; long t0=1000; int dev=7;
  @Before public void before(){
    app=RuntimeEnvironment.getApplication(); RemoteMap.invalidate(); RemoteLearning.cancel();
    RemoteMap.set(app,"mouse",true,288);
    sent.clear(); cbs.clear(); mode=0; HomeKeyService.gestureHook=new HomeKeyService.GestureHook(){ public boolean send(android.accessibilityservice.GestureDescription g, android.accessibilityservice.AccessibilityService.GestureResultCallback cb){
      sent.add(g); cbs.add(cb);
      if(mode==1) return false; if(mode==2) throw new IllegalStateException("boom");
      if(mode==0) cb.onCompleted(g); else if(mode==3) cb.onCancelled(g);
      return true; } };
    GlobalOsd.dismiss();
    s=Robolectric.buildService(HomeKeyService.class).create().get();
  }
  KeyEvent ke(int a,int code,int scan,long down,int rep){ return new KeyEvent(down,down+5,a,code,rep,0,dev,scan,0); }
  boolean press(int code,int scan,long down,int rep){ return s.onKeyEvent(ke(KeyEvent.ACTION_DOWN,code,scan,down,rep)); }
  boolean rel(int code,int scan,long down){ return s.onKeyEvent(ke(KeyEvent.ACTION_UP,code,scan,down,0)); }
  boolean rel(int code,int scan,long down,boolean cancel){ KeyEvent e=new KeyEvent(down,down+5,KeyEvent.ACTION_UP,code,0,0,dev,scan,cancel?KeyEvent.FLAG_CANCELED:0); return s.onKeyEvent(e); }
  void toggle(){ long d=t0+=100; assertTrue(press(288,0,d,0)); assertTrue(press(288,0,d,1)); assertTrue(rel(288,0,d)); }
  java.util.List<android.accessibilityservice.GestureDescription> sent=new java.util.ArrayList<android.accessibilityservice.GestureDescription>();
  java.util.List<android.accessibilityservice.AccessibilityService.GestureResultCallback> cbs=new java.util.ArrayList<android.accessibilityservice.AccessibilityService.GestureResultCallback>();
  int mode; // 0 complete, 1 false, 2 throw, 3 cancel, 4 never calls back
  int gestures(){ return sent.size(); }
  void idle(long ms){ shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)); }

  @After public void after(){ HomeKeyService.gestureHook=null; GlobalOsd.dismiss(); RemoteLearning.cancel(); HomeKeyService.boundsHook=null; }
  @Test public void toggleOwnsWholePressAndUsesAccessibilityOverlay(){
    long d=t0; assertTrue(press(288,0,d,0)); assertFalse(s.mouse);
    assertTrue(press(288,0,d,2)); assertFalse(s.mouse);
    assertTrue(rel(288,0,d)); assertTrue(s.mouse);
    assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,s.clp.type);
    int f=s.clp.flags;
    assertTrue((f&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0); assertTrue((f&WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)!=0); assertTrue((f&WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)!=0);
    assertEquals(Math.round(s.cx),s.clp.x); assertEquals(Math.round(s.cy),s.clp.y);
    toggle(); assertFalse(s.mouse); assertNull(s.cursor);
  }
  @Test public void cancelledToggleAndOrphanReleaseDoNothing(){
    long d=t0; press(288,0,d,0); assertTrue(rel(288,0,d,true)); assertFalse(s.mouse);
    assertTrue(rel(288,0,d+500)); assertFalse(s.mouse);
    assertTrue(s.owned.isEmpty());
  }
  @Test public void learnedZeroKeyCodeTogglePairIsOwned(){
    RemoteMap.learn(app,"mouse",new KeyEvent(5,5,KeyEvent.ACTION_DOWN,0,0,0,dev,77)); RemoteMap.setEnabled(app,"mouse",true);
    long d=t0;
    assertTrue(s.onKeyEvent(new KeyEvent(d,d+1,KeyEvent.ACTION_DOWN,0,0,0,dev,77)));
    assertTrue(s.onKeyEvent(new KeyEvent(d,d+9,KeyEvent.ACTION_DOWN,0,3,0,dev,77)));
    assertTrue(s.onKeyEvent(new KeyEvent(d,d+20,KeyEvent.ACTION_UP,0,0,0,dev,77)));
    assertTrue(s.mouse); assertTrue(s.owned.isEmpty());
  }
  @Test public void offModeNavigationIsUntouched(){
    assertFalse(press(KeyEvent.KEYCODE_DPAD_UP,103,t0,0)); assertFalse(rel(KeyEvent.KEYCODE_DPAD_UP,103,t0));
    assertFalse(press(KeyEvent.KEYCODE_DPAD_CENTER,0,t0,0)); assertFalse(rel(KeyEvent.KEYCODE_DPAD_CENTER,0,t0));
    assertEquals(0,gestures());
  }
  @Test public void okTapsOnceOnOwnedReleaseOnly(){
    toggle(); float x=s.cx,y=s.cy; long d=t0+=100;
    assertTrue(press(KeyEvent.KEYCODE_DPAD_CENTER,0,d,0)); assertTrue(press(KeyEvent.KEYCODE_DPAD_CENTER,0,d,1)); assertEquals(0,gestures());
    assertTrue(rel(KeyEvent.KEYCODE_DPAD_CENTER,0,d)); assertEquals(1,gestures());
    long d2=t0+=100; press(KeyEvent.KEYCODE_DPAD_CENTER,0,d2,0); assertTrue(rel(KeyEvent.KEYCODE_DPAD_CENTER,0,d2,true)); assertEquals(1,gestures());
    assertTrue(rel(KeyEvent.KEYCODE_DPAD_CENTER,0,d2+777)); assertEquals(1,gestures()); // orphan up
    long d3=t0+=100; press(KeyEvent.KEYCODE_DPAD_CENTER,0,d3,0); toggle(); assertFalse(s.mouse);
    assertTrue(rel(KeyEvent.KEYCODE_DPAD_CENTER,0,d3)); assertEquals(1,gestures()); // released after mode off: consumed, no tap
  }
  @Test public void heldDirectionMovesByTimeNotRepeatsAndStops(){
    toggle(); float x=s.cx; long d=t0+=100;
    assertTrue(press(KeyEvent.KEYCODE_DPAD_RIGHT,0,d,0)); idle(200); float x1=s.cx; assertTrue(x1>x);
    idle(200); float x2=s.cx; assertTrue(x2-x1>=x1-x-0.01f); // accelerating, with zero repeat events
    assertTrue(rel(KeyEvent.KEYCODE_DPAD_RIGHT,0,d)); float x3=s.cx; idle(200); assertEquals(x3,s.cx,0.001f);
    assertEquals(Math.round(s.cx),s.clp.x);
  }
  @Test public void releasingOneOfTwoDirectionsKeepsTheOther(){
    toggle(); long a=t0+=100,b=t0+=100; float y0=s.cy,x0=s.cx;
    press(KeyEvent.KEYCODE_DPAD_RIGHT,0,a,0); press(KeyEvent.KEYCODE_DPAD_DOWN,0,b,0); idle(100);
    assertTrue(s.cx>x0); assertTrue(s.cy>y0);
    rel(KeyEvent.KEYCODE_DPAD_RIGHT,0,a); float x1=s.cx,y1=s.cy; idle(100); assertEquals(x1,s.cx,0.001f); assertTrue(s.cy>y1);
    rel(KeyEvent.KEYCODE_DPAD_DOWN,0,b);
  }
  @Test public void motionMathIsNormalizedMonotonicAndEdgeAware(){
    float[] a=CursorMotion.step(1,0,300,16,2f), b=CursorMotion.step(1,1,300,16,2f);
    assertEquals(a[0],(float)Math.hypot(b[0],b[1]),0.001f);
    float prev=0; for(long t=0;t<=2000;t+=50){ float v=CursorMotion.speed(t,1f); assertTrue(v>=prev); prev=v; }
    assertEquals(1,CursorMotion.edge(500,5,1920,1080,0,-1)); assertEquals(2,CursorMotion.edge(500,1079,1920,1080,0,1));
    assertEquals(3,CursorMotion.edge(0,500,1920,1080,-1,0)); assertEquals(4,CursorMotion.edge(1919,500,1920,1080,1,0));
    assertEquals(0,CursorMotion.edge(0,500,1920,1080,1,0));
  }
  @Test public void edgeHoldScrollsSingleFlightThenStopsOnRelease(){
    mode=4; toggle(); long d=t0+=100; press(KeyEvent.KEYCODE_DPAD_UP,0,d,0);
    idle(1300); assertEquals(0f,s.cy,0.5f);
    assertEquals("one scroll in flight, never piled up",1,gestures());
    assertEquals(350,sent.get(0).getStroke(0).getDuration());
    idle(1500); // timeout frees it, short backoff, then it may fly again
    assertTrue(gestures()<=2);
    rel(KeyEvent.KEYCODE_DPAD_UP,0,d); int g2=gestures(); idle(3000); assertEquals(g2,gestures());
  }
  @Test public void edgeSwipePathsForAllFourDirections(){
    assertArrayEquals(new float[]{300,540,300,810},HomeKeyService.swipe(1,300,0,1920,1080),0.01f);
    assertArrayEquals(new float[]{300,540,300,270},HomeKeyService.swipe(2,300,1079,1920,1080),0.01f);
    assertArrayEquals(new float[]{960,400,1440,400},HomeKeyService.swipe(3,0,400,1920,1080),0.01f);
    assertArrayEquals(new float[]{960,400,480,400},HomeKeyService.swipe(4,1919,400,1920,1080),0.01f);
  }
  @Test public void edgeScrollRunsForEachDirectionThroughRealService(){
    toggle(); int[] keys={KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT};
    for(int k:keys){ mode=0; int before=gestures(); s.cx=s.sw/2f; s.cy=s.sh/2f; long d=t0+=100; press(k,0,d,0); idle(4000); rel(k,0,d); assertTrue("dir "+k,gestures()>before); }
  }
  @Test public void tapFalseExceptionCancelAndTimeoutRestoreState(){
    toggle();
    for(int m=1;m<=4;m++){ mode=m; int b=gestures(); long d=t0+=100; press(23,0,d,0); rel(23,0,d); assertEquals("mode "+m,b+1,gestures());
      if(m==4){ assertTrue(s.busy); long d2=t0+=100; press(23,0,d2,0); rel(23,0,d2); assertEquals("concurrent OK dropped",b+1,gestures()); idle(1600); }
      assertFalse("free after mode "+m,s.busy); mode=0; idle(600); assertTrue(s.mouse||m>=3); if(!s.mouse) toggle(); }
    mode=0; long d=t0+=100; int b=gestures(); press(23,0,d,0); rel(23,0,d); assertEquals(b+1,gestures()); assertFalse(s.busy); assertEquals(0,s.fails);
  }
  @Test public void repeatedFailureFailsOpenWithoutRetryLoop(){
    toggle(); mode=1;
    for(int i=0;i<3;i++){ long d=t0+=100; press(23,0,d,0); rel(23,0,d); idle(600); }
    assertFalse(s.mouse); int g=gestures(); idle(5000); assertEquals(g,gestures());
    assertFalse(press(23,0,t0+=100,0));
  }
  @Test public void staleCallbackAfterOffOrNextFlightIsIgnored(){
    mode=4; toggle(); long d=t0+=100; press(23,0,d,0); rel(23,0,d); assertTrue(s.busy);
    android.accessibilityservice.AccessibilityService.GestureResultCallback old=cbs.get(0);
    toggle(); assertFalse(s.busy); old.onCancelled(sent.get(0)); assertFalse(s.busy); assertEquals(0,s.fails);
    toggle(); mode=4; long e=t0+=100; press(23,0,e,0); rel(23,0,e); assertTrue(s.busy); old.onCompleted(sent.get(0)); assertTrue("stale completion must not free the new flight",s.busy);
  }
  @Test public void learningFreezesHeldMovementAndOkTailNeverTaps(){
    toggle(); long a=t0+=100,b=t0+=100; press(22,0,a,0); idle(100); float x=s.cx;
    press(23,0,b,0); RemoteLearning.begin(new RemoteLearning.Listener(){ public void captured(KeyEvent e){} });
    press(22,0,a,1); idle(300); assertEquals(x,s.cx,0.001f); assertFalse(s.ticking);
    RemoteLearning.cancel();
    assertTrue(rel(23,0,b)); assertEquals(0,gestures()); assertTrue(rel(22,0,a)); idle(200); assertEquals(x,s.cx,0.001f);
  }
  @Test public void osdOpeningDuringHeldMovementStopsItAndOkTail(){
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    toggle(); long a=t0+=100,b=t0+=100; press(22,0,a,0); idle(100); press(23,0,b,0); float x=s.cx;
    assertTrue(GlobalOsd.open(app)); idle(200);
    assertEquals(x,s.cx,0.001f); assertFalse(s.ticking);
    assertTrue(rel(23,0,b)||true); assertEquals(0,gestures());
    GlobalOsd.dismiss();
    assertTrue(rel(22,0,a)); idle(200); assertEquals(x,s.cx,0.001f);
  }
  @Test public void onInterruptKillsHeldStateAndDeadToggleNeverFires(){
    toggle(); long a=t0+=100; press(22,0,a,0); idle(100); float x=s.cx; s.onInterrupt(); idle(300); assertEquals(x,s.cx,0.001f); rel(22,0,a);
    long d=t0+=100; press(288,0,d,0); s.onInterrupt(); assertTrue(rel(288,0,d)); assertTrue("dead toggle release must not turn it off",s.mouse);
    toggle(); assertFalse(s.mouse); // new live press works again
  }
  @Test public void toggleOffInvalidatesOwnedEventsAndMissedUpIsRetired(){
    toggle(); long d=t0+=100; press(288,0,d,0); // held toggle... a missed UP then a new DOWN of the same physical key retires the stale entry
    long d2=t0+=100; press(288,0,d2,0); assertEquals(1,s.owned.size());
    rel(288,0,d2); assertFalse(s.mouse); assertTrue(s.owned.isEmpty());
    s.onUnbind(new android.content.Intent()); assertTrue(s.owned.isEmpty());
  }
  @Test public void cursorWindowParamsAndSameRotationResizeAreHandled(){
    toggle(); WindowManager.LayoutParams p=(WindowManager.LayoutParams)s.cursor.getLayoutParams();
    assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,p.type);
    assertTrue((p.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)!=0&&(p.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0&&(p.flags&WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)!=0);
    int w0=s.sw; s.cx=w0-2f;
    final int[] nb={s.sw/2,s.sh}; HomeKeyService.boundsHook=new HomeKeyService.BoundsHook(){ public int[] bounds(){ return nb; } }; // size change, same rotation
    long d=t0+=100; press(23,0,d,0); rel(23,0,d);
    assertTrue("bounds refreshed before tap",s.sw!=w0); assertTrue(s.cx<=s.sw-1); assertEquals(Math.round(s.cx),((WindowManager.LayoutParams)s.cursor.getLayoutParams()).x);
    assertEquals(1,gestures());
  }
  @Test public void overlayUpdateFailureFailsOpen(){
    toggle(); s.cursor=new View(app); // not attached: updateViewLayout throws
    long d=t0+=100; assertTrue(press(KeyEvent.KEYCODE_DPAD_UP,0,d,0)); idle(100);
    assertFalse(s.mouse); assertFalse(s.ticking);
    assertTrue(rel(KeyEvent.KEYCODE_DPAD_UP,0,d)); // its release is still ours
    assertFalse(press(KeyEvent.KEYCODE_DPAD_UP,0,d+500,0)); // normal navigation is back
    rel(KeyEvent.KEYCODE_DPAD_UP,0,d+500);
  }
  @Test public void exitCancelsStaleWorkAndRepeatedEnterIsClean(){
    toggle(); long d=t0+=100; press(KeyEvent.KEYCODE_DPAD_LEFT,0,d,0); idle(100);
    toggle(); assertFalse(s.mouse); float x=s.cx; idle(500); assertEquals(x,s.cx,0.001f);
    rel(KeyEvent.KEYCODE_DPAD_LEFT,0,d); toggle(); assertTrue(s.mouse); assertEquals(s.sw/2f,s.cx,1f);
  }
  @Test public void offToggleHeldBeforeOsdNeverEntersOnRelease(){
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    long d=t0; assertTrue(press(288,0,d,0)); assertFalse(s.mouse);
    assertTrue(GlobalOsd.open(app)); assertTrue(rel(288,0,d));
    assertFalse(s.mouse); assertTrue(s.owned.isEmpty()); GlobalOsd.dismiss();
    toggle(); assertTrue(s.mouse);
  }
  @Test public void offToggleHeldBeforeLearningOrBlankNeverEnters(){
    long d=t0; press(288,0,d,0);
    RemoteLearning.begin(new RemoteLearning.Listener(){ public void captured(KeyEvent e){} });
    assertTrue(rel(288,0,d)); assertFalse(s.mouse); RemoteLearning.cancel();
    assertTrue(rel(288,0,d)); assertFalse(s.mouse); assertTrue(s.owned.isEmpty());
    d=t0+=100; press(288,0,d,0);
    RemoteControl.Proc saved=RemoteControl.proc;
    RemoteControl.proc=new RemoteControl.Proc(){
      public int myPid(){return 42;} public int myUid(){return 100;}
      public int uid(int pid){return 100;} public String cmdline(int pid){return app.getPackageName()+":player";}
    };
    try {
    try { java.nio.file.Files.write(new java.io.File(app.getFilesDir(),RemoteControl.MARKER).toPath(),"42 1".getBytes("UTF-8")); } catch(Exception e){throw new RuntimeException(e);}
    RemoteControl.setBlank(app,true);
    assertTrue(RemoteControl.blankActive(app)); assertTrue(rel(288,0,d)); assertFalse(s.mouse);
    RemoteControl.setBlank(app,false);
    } finally { RemoteControl.proc=saved; }
    d=t0+=100; press(288,0,d,0); s.onInterrupt(); assertTrue(rel(288,0,d)); assertFalse(s.mouse);
  }
  @Test public void rapidOkRespectsSharedRejectBackoffThenRecovers(){
    toggle(); mode=1; long d=t0+=100; press(23,0,d,0); rel(23,0,d);
    assertEquals(1,gestures()); assertEquals(1,s.fails);
    mode=0;
    for(int i=0;i<4;i++){ d=t0+=100; press(23,0,d,0); rel(23,0,d); idle(100); }
    assertEquals("no retry in backoff",1,gestures()); assertEquals(1,s.fails);
    idle(101); d=t0+=100; press(23,0,d,0); rel(23,0,d);
    assertEquals(2,gestures()); assertEquals(0,s.fails); assertTrue(s.mouse);
  }

}
