package com.android.cts.kitsunebihome;
import android.app.*;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={24,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w240dp-h320dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class RskHoldMouseTest {
  HomeKeyService s;
  @Before public void setup() { RemoteLearning.cancel(); GlobalOsd.dismiss(); s=Robolectric.buildService(HomeKeyService.class).create().get(); HomeKeyService.boundsHook=()->new int[]{1280,720}; }
  @After public void cleanup() { s.exitMouse(); HomeKeyService.boundsHook=null; }
  KeyEvent ev(int action,int key,long down,long now,int rep,int flags){ return new KeyEvent(down,now,action,key,rep,0,1,0,flags,0); }
  KeyEvent rsk(int action,long down,long now,int rep,int flags){ return ev(action,KeyEvent.KEYCODE_SOFT_RIGHT,down,now,rep,flags); }
  @Test public void shortPressAtServiceLevelIsUnhandledAndNothingInjected() {
    KeyEvent d=rsk(0,100,100,0,0),u=rsk(1,100,180,0,0);
    assertFalse(s.onKeyEvent(d)); assertFalse(s.onKeyEvent(u)); assertFalse(s.mouse);
    assertEquals(0,d.getRepeatCount()); assertEquals(KeyEvent.ACTION_UP,u.getAction());
  }
  @Test public void earlyRepeatsBeforeLongPressThresholdStayShort() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0)));
    assertFalse(s.onKeyEvent(rsk(0,100,150,1,0))); assertFalse(s.onKeyEvent(rsk(0,100,200,2,0)));
    assertFalse(s.mouse); assertFalse(s.onKeyEvent(rsk(1,100,250,0,0))); assertFalse(s.mouse);
  }
  @Test public void canceledShortUpPassesThrough() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0))); assertFalse(s.onKeyEvent(rsk(1,100,160,0,KeyEvent.FLAG_CANCELED))); assertFalse(s.mouse);
  }
  @Test public void heldByFlagTogglesOnceThenSwallowsTail() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0)));
    assertTrue(s.onKeyEvent(rsk(0,100,150,1,KeyEvent.FLAG_LONG_PRESS))); assertTrue(s.mouse);
    assertTrue(s.onKeyEvent(rsk(0,100,200,2,0))); assertTrue(s.mouse);
    assertTrue(s.onKeyEvent(rsk(1,100,900,0,0))); assertTrue(s.mouse);
    assertFalse(s.onKeyEvent(rsk(0,1000,1000,0,0))); assertTrue(s.onKeyEvent(rsk(0,1000,1700,1,0))); assertFalse(s.mouse);
    assertTrue(s.onKeyEvent(rsk(1,1000,1800,0,0)));
  }
  @Test public void heldByElapsedTimeToggles() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0)));
    long t=100+android.view.ViewConfiguration.getLongPressTimeout();
    assertTrue(s.onKeyEvent(rsk(0,100,t,1,0))); assertTrue(s.mouse);
  }
  @Test public void otherKeysUntouched() {
    assertFalse(s.onKeyEvent(ev(0,KeyEvent.KEYCODE_SOFT_LEFT,50,50,0,0))); assertFalse(s.onKeyEvent(ev(1,KeyEvent.KEYCODE_SOFT_LEFT,50,90,0,0))); assertFalse(s.mouse);
  }
  @Test public void okTapAndDragStillWorkInMouseModeAfterHold() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0)));
    assertTrue(s.onKeyEvent(rsk(0,100,150,1,KeyEvent.FLAG_LONG_PRESS))); assertTrue(s.mouse); s.onKeyEvent(rsk(1,100,160,0,0));
    assertTrue(s.onKeyEvent(ev(0,KeyEvent.KEYCODE_DPAD_CENTER,300,300,0,0)));
    assertTrue(s.onKeyEvent(ev(0,KeyEvent.KEYCODE_DPAD_RIGHT,310,310,0,0)));
    assertTrue(s.onKeyEvent(ev(1,KeyEvent.KEYCODE_DPAD_RIGHT,310,320,0,0))); assertTrue(s.onKeyEvent(ev(1,KeyEvent.KEYCODE_DPAD_CENTER,300,330,0,0)));
  }
  @Test @Config(sdk=34,qualifiers="w360dp-h640dp-port-mdpi") public void nonFlipNeverToggles() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0))); assertFalse(s.onKeyEvent(rsk(0,100,900,1,KeyEvent.FLAG_LONG_PRESS))); assertFalse(s.mouse);
    assertFalse(s.onKeyEvent(rsk(1,100,950,0,0)));
  }
  @Test @Config(sdk=24) public void mouseModeOffWhenOverlayOwnsKeysStillNoInjection() {
    assertFalse(s.onKeyEvent(rsk(0,100,100,0,0))); assertFalse(s.onKeyEvent(rsk(1,100,130,0,0)));
  }
}
