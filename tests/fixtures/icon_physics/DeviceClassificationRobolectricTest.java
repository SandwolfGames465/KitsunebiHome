package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.view.WindowInsets;
import org.junit.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
public class DeviceClassificationRobolectricTest {
  Context app;
  @Before public void setup() {
    app=RuntimeEnvironment.getApplication();
    for(String f:new String[]{"android.hardware.type.television","android.software.leanback",
        "android.software.leanback_only","android.software.app_widgets"})
      shadowOf(app.getPackageManager()).setSystemFeature(f,false);
  }
  @Test public void strongFeatureAlwaysWins() {
    for(String f:new String[]{"android.hardware.type.television","android.software.leanback","android.software.leanback_only"}) {
      shadowOf(app.getPackageManager()).setSystemFeature(f,true);
      assertEquals(f,DeviceFormFactor.Kind.TV,DeviceClassification.kind(app));
      shadowOf(app.getPackageManager()).setSystemFeature(f,false);
    }
  }
  @Test public void missingProviderIsUnknownNotPhysicalAbsence() {
    DeviceFormFactor.Evidence e=DeviceClassification.read(app);
    assertEquals(DeviceFormFactor.State.UNKNOWN,e.providerPackage);
    assertEquals(DeviceFormFactor.State.UNKNOWN,e.providerAuthority);
    assertNotEquals(DeviceFormFactor.Kind.HYBRID,DeviceFormFactor.classify(e));
  }
  @Test public void barsAreCapabilityEvidenceNotCurrentVisibility() {
    ActivityController<Activity> ctl=Robolectric.buildActivity(Activity.class).setup();
    Activity a=ctl.get();
    WindowInsets zero=new WindowInsets.Builder().build();
    DeviceClassification.observe(a,zero);
    assertEquals(DeviceFormFactor.State.UNKNOWN,DeviceClassification.read(a).navigation);
    WindowInsets hidden=new WindowInsets.Builder()
        .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,48))
        .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(),Insets.of(0,24,0,0))
        .setVisible(WindowInsets.Type.systemBars(),false).build();
    DeviceClassification.observe(a,hidden);
    DeviceFormFactor.Evidence e=DeviceClassification.read(a);
    assertEquals(DeviceFormFactor.State.PRESENT,e.navigation);
    assertEquals(DeviceFormFactor.State.PRESENT,e.status);
    DeviceClassification.observe(a,zero);
    assertEquals(DeviceFormFactor.State.PRESENT,DeviceClassification.read(a).navigation);
    DeviceClassification.observe(a,WindowInsets.CONSUMED);
    assertEquals(DeviceFormFactor.State.PRESENT,DeviceClassification.read(a).navigation);
    ctl.pause().stop().destroy();
  }
}
