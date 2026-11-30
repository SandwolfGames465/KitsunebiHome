package com.android.cts.kitsunebihome;

import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

/** Same launcher scenarios on API 34 using WindowInsetsController. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w960dp-h540dp-land-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ImmersiveBarsApi34Test extends ImmersiveBarsRobolectricTest {}
