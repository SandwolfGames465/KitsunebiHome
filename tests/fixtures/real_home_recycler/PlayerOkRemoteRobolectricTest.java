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

/** Real PlayerActivity: remote center keys must reach the OK routing even with the root focused (API 28). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerOkRemoteRobolectricTest {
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
  long t = 9000;
  void press(int key) {
    t += 300;
    a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0));
    a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, key, 0));
  }
  @Test public void everyOkVariantOpensMenuWithRootFocused() {
    int[] keys = {KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A};
    for (int k : keys) {
      a.root.requestFocus();
      a.showInfo();
      assertEquals(View.VISIBLE, a.banner.view.getVisibility());
      assertFalse("menu closed before " + k, a.menu != null && a.menu.open());
      press(k);
      assertTrue("menu opens for " + k + " focus=" + a.getCurrentFocus() + " netDown=" + a.netDown + " error=" + a.error + " live=" + a.live + " active=" + a.active + " blank=" + a.blank + " digits=" + a.digits + " ban=" + a.banner.view.getVisibility(), a.menu != null && a.menu.open());
      a.closeMenu();
    }
  }
  @Test public void hiddenBannerFirstPressInfoSecondPressMenu() {
    int[] keys = {KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A};
    for (int k : keys) {
      a.root.requestFocus();
      a.banner.view.setVisibility(View.GONE);
      press(k);
      assertEquals("first press shows info for " + k, View.VISIBLE, a.banner.view.getVisibility());
      assertFalse(a.menu != null && a.menu.open());
      press(k);
      assertTrue("second press opens menu for " + k, a.menu != null && a.menu.open());
      a.closeMenu();
    }
  }
  @Test public void touchTapStillShowsInfoAndRootStaysClickable() {
    assertTrue(a.root.isClickable());
    a.banner.view.setVisibility(View.GONE);
    assertTrue(a.root.performClick());
    assertEquals(View.VISIBLE, a.banner.view.getVisibility());
  }
}
