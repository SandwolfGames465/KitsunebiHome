package com.android.cts.kitsunebihome;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

/** Same mouse-mode suite on Android 12 (API 31) under Robolectric. Not an Onn GTV hardware test. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=31,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome") @LooperMode(LooperMode.Mode.PAUSED)
public class MouseModeApi31Test extends MouseModeRobolectricTest {}
