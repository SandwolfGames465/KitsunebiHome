package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.SharedPreferences;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class PresentationDefaultsRobolectricTest {
  SharedPreferences sp;
  @Before public void setup() {
    sp=RuntimeEnvironment.getApplication().getSharedPreferences("k",0);
    sp.edit().clear().commit();
  }
  @Test public void confirmedFreshRecommendationSupportDefaultsDockAndGlassOff() {
    PresentationDefaults.ensure(sp,DeviceFormFactor.State.PRESENT);
    assertTrue(sp.getBoolean("hideDock",false));
    assertFalse(AeroDockBackground.enabled(sp));
    assertFalse(sp.contains("tabs"));
    assertFalse(sp.contains("tabsCustomized"));
  }
  @Test public void absenceOrUncertaintyKeepsPreviousDefaults() {
    for(DeviceFormFactor.State state:new DeviceFormFactor.State[]{
        DeviceFormFactor.State.ABSENT,DeviceFormFactor.State.UNKNOWN}) {
      sp.edit().clear().commit();
      PresentationDefaults.ensure(sp,state);
      assertFalse(sp.getBoolean("hideDock",false));
      assertTrue(AeroDockBackground.enabled(sp));
      assertFalse(sp.contains("hideDock"));
      assertFalse(sp.contains(AeroDockBackground.KEY));
    }
  }
  @Test public void explicitSettingsAndUncertainLegacyStoresStayUntouched() {
    for(String key:new String[]{"hideDock","aeroDock","permOnboarded","unrelatedLegacyValue"}) {
      sp.edit().clear().putBoolean(key,false).commit();
      PresentationDefaults.ensure(sp,DeviceFormFactor.State.PRESENT);
      assertFalse(sp.getBoolean(key,true));
      if(!key.equals("hideDock")) assertFalse(sp.contains("hideDock"));
      if(!key.equals("aeroDock")) assertFalse(sp.contains("aeroDock"));
    }
  }
  @Test public void subsequentLaunchNeverOverridesUserChangesOrReclassifiesDefaults() {
    PresentationDefaults.ensure(sp,DeviceFormFactor.State.PRESENT);
    sp.edit().putBoolean("hideDock",false).putBoolean("aeroDock",true).commit();
    PresentationDefaults.ensure(sp,DeviceFormFactor.State.PRESENT);
    assertFalse(sp.getBoolean("hideDock",true));
    assertTrue(AeroDockBackground.enabled(sp));
    sp.edit().clear().commit();
    PresentationDefaults.ensure(sp,DeviceFormFactor.State.UNKNOWN);
    PresentationDefaults.ensure(sp,DeviceFormFactor.State.PRESENT);
    assertFalse(sp.contains("hideDock"));
    assertFalse(sp.contains("aeroDock"));
  }
}
