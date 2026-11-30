package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class OverlayPreferenceRefreshTest {
  @Test public void nonAllowlistedOverlayPreferenceRefreshesActualMainWithoutLaunchingIt() {
    Application app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();
    org.robolectric.android.controller.ActivityController<MainActivity> ctl=
      Robolectric.buildActivity(MainActivity.class).setup().visible();
    MainActivity a=ctl.get();
    try {
      a.reloadFromPrefs();
      PageRecord old=a.page;
      app.getSharedPreferences("k",0).edit().putString("dataPeriod","month").commit();
      LauncherSync.changed(app); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      assertNotSame("data period update rebuilds current page",old,a.page);
      assertNull(org.robolectric.Shadows.shadowOf(app).getNextStartedActivity());
      assertFalse(a.isFinishing());
    } finally {ctl.pause().stop().destroy();MainActivity.foreground=null;}
  }
}
