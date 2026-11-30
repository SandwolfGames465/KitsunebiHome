package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.Intent;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Production PlayerActivity: no default focus highlight over video, API 28. libVLC not started. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerHighlightRobolectricTest {
  public static class TestPlayer extends PlayerActivity { @Override void initVlc() {} }
  Application app; ActivityController<TestPlayer> ctl; TestPlayer a;
  @Before public void before() {
    app = RuntimeEnvironment.getApplication();
    RemoteControl.proc = new RemoteControl.Proc() {
      public String cmdline(int pid) { return app.getPackageName() + ":player"; }
      public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", true).putExtra("uris", new String[] {"http://example.invalid/a"}).putExtra("titles", new String[] {"A"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
  }
  @After public void after() { PlayerActivity.current = null; ctl.pause().stop().destroy(); }
  @Test public void containersAndSurfacesHaveNoDefaultHighlight() {
    assertFalse(a.root.getDefaultFocusHighlightEnabled()); assertFalse(a.top.getDefaultFocusHighlightEnabled());
    assertFalse(a.cover.getDefaultFocusHighlightEnabled());
    assertFalse(a.surfaces.video.getDefaultFocusHighlightEnabled()); assertFalse(a.surfaces.subtitles.getDefaultFocusHighlightEnabled());
    assertNull(a.root.getForeground()); assertNull(a.top.getForeground());
    a.ensureOverlays(); assertFalse(a.blackout.getDefaultFocusHighlightEnabled());
  }
  @Test public void controllerFocusThenTouchKeepsHighlightOffAndKeysIntact() {
    a.root.requestFocus(); assertFalse(a.root.getDefaultFocusHighlightEnabled());
    View f = a.getCurrentFocus(); if (f != null) assertFalse(f.getDefaultFocusHighlightEnabled());
    assertTrue(a.root.isClickable()); assertFalse(a.surfaces.video.isFocusable()); assertFalse(a.surfaces.subtitles.isFocusable());
    long d = 5000; a.dispatchKeyEvent(new KeyEvent(d, d, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
    a.dispatchKeyEvent(new KeyEvent(d, d + 5, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
    MotionEvent t = MotionEvent.obtain(1, 1, MotionEvent.ACTION_DOWN, 5, 5, 0); t.setSource(InputDevice.SOURCE_TOUCHSCREEN); a.dispatchTouchEvent(t); t.recycle();
    assertFalse(a.root.getDefaultFocusHighlightEnabled()); assertFalse(a.top.getDefaultFocusHighlightEnabled());
  }
  @Test public void surfacesStayAttachedUnderRootInOrder() {
    assertSame(a.root, a.surfaces.video.getParent()); assertSame(a.root, a.surfaces.subtitles.getParent());
    assertEquals(0, a.root.indexOfChild(a.surfaces.video)); assertEquals(1, a.root.indexOfChild(a.surfaces.subtitles));
  }
}
