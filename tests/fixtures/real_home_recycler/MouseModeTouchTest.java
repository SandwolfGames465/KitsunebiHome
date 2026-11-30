package com.android.cts.kitsunebihome;
import android.accessibilityservice.GestureDescription;
import android.graphics.PathMeasure;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Production service, gesture state machine, real StrokeDescription paths and continuation flags. */
@Config(sdk=34)
public class MouseModeTouchTest extends MouseModeRobolectricTest {
  long press(int code) { long t=t0+=100; assertTrue(super.press(code,0,t,0)); return t; }
  void rel(int code,long t) { assertTrue(super.rel(code,0,t)); }
  @Test public void aButtonUsesTheExistingSingleTapPath() {
    toggle(); long t=press(KeyEvent.KEYCODE_BUTTON_A);
    assertTrue(sent.isEmpty()); rel(KeyEvent.KEYCODE_BUTTON_A,t);
    assertEquals(1,sent.size()); assertEquals(60,sent.get(0).getStroke(0).getDuration());
    assertFalse(s.touch.owns()); assertFalse(s.busy);
  }
  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void heldMoveKeepsOneTouchUntilRelease() {
    toggle(); mode=4;
    long t=press(KeyEvent.KEYCODE_DPAD_CENTER), d=press(KeyEvent.KEYCODE_DPAD_RIGHT);
    idle(200);
    assertTrue(s.touch.active); assertTrue(s.busy); assertEquals(1,sent.size());
    assertTrue(sent.get(0).getStroke(0).willContinue());
    rel(KeyEvent.KEYCODE_DPAD_RIGHT,d);
    cbs.get(0).onCompleted(sent.get(0)); idle(2);
    assertEquals(2,sent.size()); assertTrue(sent.get(1).getStroke(0).willContinue());
    float[] end=new float[2];
    // Native geometry, not the legacy PathMeasure shadow's placeholder (1,1).
    PathMeasure measure=new PathMeasure(sent.get(1).getStroke(0).getPath(),false);
    assertTrue("continued touch must contain a real movement path",measure.getLength()>0);
    assertTrue("native endpoint query must succeed",measure.getPosTan(measure.getLength(),end,null));
    assertEquals(s.cx,end[0],1); assertEquals(s.cy,end[1],1);
    rel(KeyEvent.KEYCODE_DPAD_CENTER,t); assertEquals(2,sent.size());
    cbs.get(1).onCompleted(sent.get(1)); idle(2);
    assertEquals(3,sent.size()); assertFalse(sent.get(2).getStroke(0).willContinue());
    assertEquals(1,sent.get(2).getStroke(0).getDuration());
    cbs.get(2).onCompleted(sent.get(2)); assertFalse(s.touch.owns()); assertFalse(s.busy);
  }
  @Test public void stationaryHoldReallyHoldsATouchNotAMouseClick() {
    toggle(); mode=4; long t=press(KeyEvent.KEYCODE_DPAD_CENTER);
    idle(ViewConfiguration.getLongPressTimeout()+10);
    assertEquals(1,sent.size()); assertTrue(sent.get(0).getStroke(0).willContinue());
    assertTrue(sent.get(0).getStroke(0).getDuration()>=ViewConfiguration.getLongPressTimeout());
    rel(KeyEvent.KEYCODE_DPAD_CENTER,t);
    cbs.get(0).onCompleted(sent.get(0)); idle(2);
    assertEquals(2,sent.size()); assertFalse(sent.get(1).getStroke(0).willContinue());
    cbs.get(1).onCompleted(sent.get(1)); assertFalse(s.touch.active);
  }
  @Test public void interruptEndsTheSameStrokeAndSwallowsHeldTails() {
    toggle(); mode=4; long t=press(KeyEvent.KEYCODE_DPAD_CENTER), d=press(KeyEvent.KEYCODE_DPAD_RIGHT);
    idle(200); float x=s.cx; s.onInterrupt();
    cbs.get(0).onCompleted(sent.get(0)); idle(2);
    assertEquals(2,sent.size()); assertFalse(sent.get(1).getStroke(0).willContinue());
    cbs.get(1).onCompleted(sent.get(1));
    rel(KeyEvent.KEYCODE_DPAD_RIGHT,d); rel(KeyEvent.KEYCODE_DPAD_CENTER,t);
    idle(60); assertEquals(x,s.cx,0); assertEquals(2,sent.size()); assertFalse(s.busy);
  }
  @Test public void independentClickStreamsCannotReleaseSomeoneElsesFinger() {
    toggle(); mode=4; long t=press(KeyEvent.KEYCODE_DPAD_CENTER), a=press(KeyEvent.KEYCODE_BUTTON_A);
    rel(KeyEvent.KEYCODE_BUTTON_A,a); assertTrue(s.touch.held); assertTrue(sent.isEmpty());
    rel(KeyEvent.KEYCODE_DPAD_CENTER,t); assertEquals(1,sent.size());
  }
  @Test public void rejectedLongPressDoesNotTurnReleaseIntoATap() {
    toggle(); mode=1; long t=press(KeyEvent.KEYCODE_DPAD_CENTER);
    idle(ViewConfiguration.getLongPressTimeout()+10); rel(KeyEvent.KEYCODE_DPAD_CENTER,t);
    assertEquals(1,sent.size()); assertFalse(s.touch.owns()); assertFalse(s.busy);
  }
  @Test public void lostGestureCallbackAttemptsOnlyOneTerminalRelease() {
    toggle(); mode=4; long t=press(KeyEvent.KEYCODE_DPAD_CENTER);
    idle(ViewConfiguration.getLongPressTimeout()+10);
    idle(ViewConfiguration.getLongPressTimeout()+1600);
    assertEquals(2,sent.size()); assertFalse(sent.get(1).getStroke(0).willContinue());
    idle(1600); assertFalse(s.touch.active); assertFalse(s.busy);
    cbs.get(0).onCompleted(sent.get(0)); rel(KeyEvent.KEYCODE_DPAD_CENTER,t);
    idle(10); assertEquals(2,sent.size());
  }
}
