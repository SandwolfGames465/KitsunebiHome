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

/** Production PlayerActivity: touch-only Live TV banner Back and info buttons, API 34. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerTouchButtonsApi34Test {
  // Real production overlay menus deliberately fail closed without one of their actual capabilities.
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}

  public static class TestPlayer extends PlayerActivity { @Override void initVlc() {} }
  Application app; ActivityController<TestPlayer> ctl; TestPlayer a;
  void start(boolean live) {
    app = RuntimeEnvironment.getApplication();
    RemoteControl.proc = new RemoteControl.Proc() {
      public String cmdline(int pid) { return app.getPackageName() + ":player"; }
      public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", live).putExtra("uris", new String[] {"http://example.invalid/a"}).putExtra("titles", new String[] {"A very long channel title that must wrap inside the scaled banner without breaking layout"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
  }
  @After public void after() { PlayerActivity.current = null; app.getSharedPreferences("last_input", 0).edit().clear().commit(); ctl.pause().stop().destroy(); }
  void kind(String k) { app.getSharedPreferences("last_input", 0).edit().putString(LastInput.PREF, k).commit(); a.syncTouchButtons(); }
  void touch() { MotionEvent t = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, 5, 5, 0); t.setSource(InputDevice.SOURCE_TOUCHSCREEN); a.dispatchTouchEvent(t); t.recycle(); }
  @Test public void controllerLayoutUnchangedAndButtonsGone() {
    start(true); kind("gamepad");
    assertEquals(View.GONE, a.banner.backBtn.getVisibility()); assertEquals(View.GONE, a.banner.infoBtn.getVisibility());
    assertEquals(a.banner.dp(a.banner.wide ? 205 : 112), a.banner.stationBox.getLayoutParams().width);
    assertSame(a.banner.stationBox, ((View) a.banner.number.getParent()).getParent());
  }
  @Test public void touchShowsButtonsThenControllerRemovesThem() {
    start(true); int w = a.banner.stationBox.getLayoutParams().width; kind("touch");
    assertEquals(View.VISIBLE, a.banner.backBtn.getVisibility()); assertEquals(View.VISIBLE, a.banner.infoBtn.getVisibility());
    assertTrue(a.banner.stationBox.getLayoutParams().width > w);
    assertTrue(a.banner.backBtn.isClickable()); assertNotNull(a.banner.backBtn.getContentDescription());
    assertTrue(a.banner.backBtn.getWidth() >= 0);
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
    assertEquals(View.GONE, a.banner.backBtn.getVisibility()); assertEquals(w, a.banner.stationBox.getLayoutParams().width);
    touch(); assertEquals(View.VISIBLE, a.banner.infoBtn.getVisibility());
  }
  @Test public void vodNeverShowsButtons() { start(false); kind("touch"); assertEquals(View.GONE, a.banner.backBtn.getVisibility()); assertEquals(View.GONE, a.banner.infoBtn.getVisibility()); }
  @Test public void infoButtonOpensProgramDialog() {
    start(true); kind("touch"); a.banner.infoBtn.performClick();
    assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
    android.app.Dialog info=org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertTrue(info.isShowing());
    assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,info.getWindow().getAttributes().type);
    assertNull(org.robolectric.Shadows.shadowOf(app).getNextStartedActivity());
  }
  @Test public void backButtonUsesHardExitKillRoute() {
    start(true); kind("touch");
    // Test process is not ":player", so PlayerKill refuses to kill and hardExit falls through to finish(), never a graceful VLC path.
    assertFalse(PlayerKill.kill(PlayerKill.sys(a)));
    a.banner.backBtn.performClick();
    assertTrue(a.isFinishing());
  }
}
