package com.android.cts.kitsunebihome;
import org.robolectric.annotation.Config;
import org.junit.Test;
/** Run the same physical bar, picker and real viewport assertions after rotation. */
@Config(sdk=28,manifest=Config.NONE,qualifiers="w320dp-h240dp-land-mdpi",
 shadows=LauncherReturnRobolectricTest.Storage.class)
public class CompactLandscapeRobolectricTest extends CompactBarRobolectricTest {
  @Test public void landscapePathIsActuallyActive(){org.junit.Assert.assertTrue(a.land);org.junit.Assert.assertNotNull(a.shell);}
}
