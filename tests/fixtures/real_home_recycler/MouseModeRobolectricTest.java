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

/** Real HomeKeyService mouse mode under Robolectric API 34. Not a hardware or Onn GTV test. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome") @LooperMode(LooperMode.Mode.PAUSED)
public class MouseModeRobolectricTest {
  Application app; HomeKeyService s; long t0=1000; int dev=7;
  @Before public void before(){
    app=RuntimeEnvironment.getApplication(); RemoteMap.invalidate(); RemoteLearning.cancel();
    RemoteMap.set(app,"mouse",true,288);
    sent.clear(); HomeKeyService.gestureHook=new HomeKeyService.GestureHook(){ public boolean send(android.accessibilityservice.GestureDescription g, android.accessibilityservice.AccessibilityService.GestureResultCallback cb){ sent.add(g); return true; } };
    s=Robolectric.buildService(HomeKeyService.class).create().get();
  }
  KeyEvent ke(int a,int code,int scan,long down,int rep){ return new KeyEvent(down,down+5,a,code,rep,0,dev,scan,0); }
  boolean press(int code,int scan,long down,int rep){ return s.onKeyEvent(ke(KeyEvent.ACTION_DOWN,code,scan,down,rep)); }
  boolean rel(int code,int scan,long down){ return s.onKeyEvent(ke(KeyEvent.ACTION_UP,code,scan,down,0)); }
  boolean rel(int code,int scan,long down,boolean cancel){ KeyEvent e=new KeyEvent(down,down+5,KeyEvent.ACTION_UP,code,0,0,dev,scan,cancel?KeyEvent.FLAG_CANCELED:0); return s.onKeyEvent(e); }
  void toggle(){ long d=t0+=100; assertTrue(press(288,0,d,0)); assertTrue(press(288,0,d,1)); assertTrue(rel(288,0,d)); }
  java.util.List<Object> sent=new java.util.ArrayList<Object>();
  int gestures(){ return sent.size(); }
  void idle(long ms){ shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)); }

  @After public void after(){ HomeKeyService.gestureHook=null; }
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
    toggle(); long d=t0+=100; press(KeyEvent.KEYCODE_DPAD_UP,0,d,0);
    idle(3000); assertEquals(0f,s.cy,0.5f);
    int g=gestures(); assertTrue("scroll dispatched",g>=1);
    assertTrue("single flight, no pile-up: "+g,g<=3);
    rel(KeyEvent.KEYCODE_DPAD_UP,0,d); int g2=gestures(); idle(3000); assertEquals(g2,gestures());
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
}
