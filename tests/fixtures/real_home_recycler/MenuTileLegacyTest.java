package com.android.cts.kitsunebihome;

import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** API 21 can use existing overlay policy without resolving any QS service class. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=21, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome")
public class MenuTileLegacyTest {
  @Test public void legacyOverlayPolicyLoadsWithoutTileFramework() throws Exception {
    HomeKeyService.instance=null; HomeKeyService.connected=false;
    android.app.Application app=RuntimeEnvironment.getApplication();
    org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);
    assertFalse(OsdWindow.available(app));
    assertNotNull(Class.forName("com.android.cts.kitsunebihome.GlobalOsd"));
    assertEquals(21, android.os.Build.VERSION.SDK_INT);
    // The harness includes compileSdk's android.jar, so Class.forName can find
    // newer framework stubs even inside an API 21 sandbox. The static contract
    // separately checks disabled legacy resources and absence of references to
    // MenuTileService from all other production classes. Exercise real legacy
    // policy here instead of asserting anything about that host classpath.
    GlobalOsd.dismiss();
    OsdWindow.lastFailure="";
    OsdWindow.open(app);
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals("no connected overlay host", OsdWindow.lastFailure);
    assertFalse(GlobalOsd.visible());
    assertNull(org.robolectric.Shadows.shadowOf(app).getNextStartedActivity());
  }
}
