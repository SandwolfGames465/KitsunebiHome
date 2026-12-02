package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import org.junit.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="sw700dp-w1000dp-h700dp-land-mdpi")
public class DevicePresentationRobolectricTest {
  Context app;
  @Before public void setup() {
    app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().commit();
    for(String f:new String[]{"android.hardware.type.television","android.software.leanback",
        "android.software.leanback_only","android.software.app_widgets"})
      shadowOf(app.getPackageManager()).setSystemFeature(f,false);
  }
  @Test public void orderedPresentationNeverOverridesStrongTvOrUnknown() {
    for(DeviceFormFactor.Kind k:DeviceFormFactor.Kind.values())
      for(String answer:new String[]{null,"tv","tablet","broken"}) {
        assertEquals(k+" "+answer,k==DeviceFormFactor.Kind.TV ||
            k==DeviceFormFactor.Kind.HYBRID && "tv".equals(answer),DevicePresentation.television(k,answer));
      }
  }
  @Test public void allSharedConsumersHonorLeanbackOnlyAndPreservePrefs() {
    app.getSharedPreferences("k",0).edit().putString(DevicePresentation.KEY,"tablet")
        .putString("tabs","home,books,notifications").putBoolean("hideDock",false).commit();
    assertNotNull(TabletLayout.from(app));
    assertFalse(StatusIp.offered(app));
    shadowOf(app.getPackageManager()).setSystemFeature("android.software.leanback_only",true);
    assertTrue(DevicePresentation.television(app));
    assertNull(TabletLayout.from(app));
    assertTrue(StatusIp.offered(app));
    assertEquals("home,books,notifications",app.getSharedPreferences("k",0).getString("tabs",null));
    assertFalse(app.getSharedPreferences("k",0).getBoolean("hideDock",true));
    assertEquals("tablet",app.getSharedPreferences("k",0).getString(DevicePresentation.KEY,null));
  }
  @Test public void actualInsetHookRecordsHiddenCapabilityWithoutReservingHiddenSpace() {
    ActivityController<Activity> ctl=Robolectric.buildActivity(Activity.class).setup();
    Activity a=ctl.get(); FrameLayout root=new FrameLayout(a);
    MainActivity.fitVisibleInsets(root);
    root.dispatchApplyWindowInsets(new WindowInsets.Builder()
        .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,48))
        .setInsets(WindowInsets.Type.navigationBars(),Insets.NONE)
        .setVisible(WindowInsets.Type.navigationBars(),false).build());
    assertEquals(DeviceFormFactor.State.PRESENT,DeviceClassification.read(a).navigation);
    assertEquals(0,root.getPaddingBottom());
    ctl.pause().stop().destroy();
  }
}
