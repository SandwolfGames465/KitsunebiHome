package com.android.cts.kitsunebihome;
import android.content.Context;
import android.view.View;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

/** Compact and TV class show the status bar in portrait only; landscape keeps the existing full immersive hide. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w240dp-h320dp-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ImmersiveStatusRobolectricTest {
  public static class Flip extends MainActivity { @Override boolean compact(){return true;} }
  ActivityController<? extends MainActivity> controller; MainActivity a;
  void start(Class<? extends MainActivity> k) throws Exception {
    Context c=RuntimeEnvironment.getApplication(); ShadowSettings.setCanDrawOverlays(true);
    c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true).commit();
    c.getSharedPreferences("last_input",0).edit().clear().putString(LastInput.PREF,"generic").commit();
    new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    controller=Robolectric.buildActivity(k).setup().visible(); a=controller.get();
  }
  @After public void stop() throws Exception {if(controller!=null)controller.pause().stop().destroy();}
  int f(){return a.getWindow().getDecorView().getSystemUiVisibility();}
  void assertStatusVisible(){assertTrue(a.immersive.applied);assertEquals(0,f()&View.SYSTEM_UI_FLAG_FULLSCREEN);assertEquals(0,f()&View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);assertEquals(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION,f()&View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);}
  void assertAllHidden(){assertTrue(a.immersive.applied);assertEquals(ImmersiveBars.FLAGS,f()&ImmersiveBars.FLAGS);}
  void rotate(String q){RuntimeEnvironment.setQualifiers(q);controller.configurationChange();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();a.updateHint();}
  void tv(){Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setSystemFeature("android.software.leanback_only",true);}

  @Test public void ruleTable() throws Exception {
    int p=android.content.res.Configuration.ORIENTATION_PORTRAIT,l=android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    assertTrue(ImmersiveBars.keepStatus(true,p));assertFalse(ImmersiveBars.keepStatus(true,l));
    assertFalse(ImmersiveBars.keepStatus(false,p));assertFalse(ImmersiveBars.keepStatus(false,l));
  }
  @Test public void compactPortraitVisibleLandscapeHiddenAndRotationBothWays() throws Exception {
    start(Flip.class);assertStatusVisible();
    rotate("w320dp-h240dp-land-mdpi");assertAllHidden();
    rotate("w240dp-h320dp-port-mdpi");assertStatusVisible();
    rotate("w320dp-h240dp-land-mdpi");assertAllHidden();
  }
  @Test @Config(qualifiers="w320dp-h240dp-land-mdpi") public void compactLandscapeStartIsFullyHidden() throws Exception {start(Flip.class);assertAllHidden();}
  @Test @Config(qualifiers="w1280dp-h720dp-land-mdpi") public void tvLandscapeUnchangedFullyHidden() throws Exception {tv();start(MainActivity.class);assertTrue(DevicePresentation.television(a));assertAllHidden();}
  @Test @Config(qualifiers="w720dp-h1280dp-port-mdpi") public void tvForcedVerticalShowsStatusThenRotatesBack() throws Exception {
    tv();start(MainActivity.class);assertTrue(DevicePresentation.television(a));assertStatusVisible();
    rotate("w1280dp-h720dp-land-mdpi");assertAllHidden();
    rotate("w720dp-h1280dp-port-mdpi");assertStatusVisible();
  }
  @Test @Config(qualifiers="w960dp-h540dp-land-xhdpi") public void ordinaryDeviceNeverKeepsStatus() throws Exception {
    start(MainActivity.class);assertAllHidden();rotate("w540dp-h960dp-port-xhdpi");assertAllHidden();
  }
}
