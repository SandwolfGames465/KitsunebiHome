package com.android.cts.kitsunebihome;

import android.content.Context;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class TvDefaultTabsRobolectricTest {
  Context c;
  @Before public void setup() {
    c=RuntimeEnvironment.getApplication();
    c.getSharedPreferences("k",0).edit().clear().commit();
    for(String f:new String[]{"android.hardware.type.television","android.software.leanback",
        "android.software.leanback_only","android.software.app_widgets"})
      shadowOf(c.getPackageManager()).setSystemFeature(f,false);
  }
  @Test public void televisionOrderAndConfigurationGateAreIndependent() {
    assertEquals(Arrays.asList("home","apps","games","livetv","notifications","files"),
        TabOrder.resolve(null,false,false,false,false,true,true));
    assertEquals(Arrays.asList("home","apps","games","notifications","files"),
        TabOrder.resolve(null,false,false,false,false,false,true));
    assertEquals(Arrays.asList("home","apps","games","livetv","files"),
        TabOrder.resolve(null,false,false,false,false,true,false));
  }
  @Test public void savedOrdersNeverGainNotificationsEvenWithoutMarker() {
    for(boolean custom:new boolean[]{false,true})
      assertEquals(Arrays.asList("home","files","apps"),
          TabOrder.resolve("home,files,apps",custom,false,false,false,true,true));
  }
  @Test public void contextMenuConsumerUsesSharedTvPresentationWithoutWritingTabs() {
    assertFalse(TabState.load(c).tabs.contains("notifications"));
    shadowOf(c.getPackageManager()).setSystemFeature("android.software.leanback_only",true);
    TabState state=TabState.load(c);
    assertTrue(state.tabs.contains("notifications"));
    assertTrue(state.full.indexOf("notifications")<state.full.indexOf("files"));
    assertFalse(state.tabs.contains("livetv"));
    assertFalse(c.getSharedPreferences("k",0).contains("tabs"));
    c.getSharedPreferences("k",0).edit().putString("tabs","home,files,apps").commit();
    assertEquals(Arrays.asList("home","files","apps"),TabState.load(c).tabs);
  }
}
