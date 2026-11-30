package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class MouseModePlatformTest {
  HomeKeyService s; Application app;
  @Before public void setup() {
    app=RuntimeEnvironment.getApplication(); RemoteLearning.cancel(); GlobalOsd.dismiss();
    s=Robolectric.buildService(HomeKeyService.class).create().get();
    HomeKeyService.boundsHook=new HomeKeyService.BoundsHook(){public int[] bounds(){return new int[]{1280,720};}};
    HomeKeyService.gestureHook=null;
  }
  @After public void cleanup() { s.exitMouse(); HomeKeyService.boundsHook=null; HomeKeyService.gestureHook=null; }
  @Test public void gestureCapabilityIsHonest() {
    if(Build.VERSION.SDK_INT<24) { assertFalse(s.enterMouse()); assertFalse(s.mouse); }
    else { assertTrue(s.enterMouse()); assertTrue(s.mouse); }
    CursorJoystick j=new CursorJoystick(s);
    j.capture(true);
    assertFalse(j.subscribed); // Unconnected service cannot claim a source was registered, on any API.
    assertFalse(j.allowed); assertFalse(j.nonGame("not.installed.cursor.package"));
  }
  @Test public void axisDeadzoneRejectsInvalidSamples() {
    assertEquals(0,CursorJoystick.axis(Float.NaN,.12f),0);
    assertEquals(0,CursorJoystick.axis(Float.POSITIVE_INFINITY,.12f),0);
    assertEquals(0,CursorJoystick.axis(.12f,.12f),0);
    assertEquals(0,CursorJoystick.axis(.20f,.25f),0);
    assertEquals(1,CursorJoystick.axis(1,.12f),0);
    assertEquals(-1,CursorJoystick.axis(-1,.12f),0);
  }
  @Test @Config(sdk=24) public void api24ReplaysRealSampledTouchOnReleaseNotFakeMouse() {
    assertTrue(s.enterMouse()); final java.util.List<android.accessibilityservice.GestureDescription> sent=new java.util.ArrayList<>();
    HomeKeyService.gestureHook=(g,cb)->{sent.add(g);cb.onCompleted(g);return true;};
    s.touch.down(s.cx,s.cy); s.cx+=40; s.cy+=12; s.touch.move(s.cx,s.cy);
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600));
    assertTrue(sent.isEmpty()); assertFalse(s.touch.active);
    s.touch.up(true);
    assertEquals(1,sent.size()); assertTrue(sent.get(0).getStroke(0).getDuration()>=500);
    assertTrue(new android.graphics.PathMeasure(sent.get(0).getStroke(0).getPath(),false).getLength()>40);
    assertFalse(s.touch.owns()); assertFalse(s.busy);
  }
  @Test @Config(sdk=24) public void api24CancelledDragNeverReplaysOrClicks() {
    s.enterMouse(); final int[] calls={0};
    HomeKeyService.gestureHook=(g,cb)->{calls[0]++;return true;};
    s.touch.down(s.cx,s.cy); s.touch.move(s.cx+40,s.cy); s.touch.up(false);
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(700));
    assertEquals(0,calls[0]); assertFalse(s.touch.owns());
  }
}
