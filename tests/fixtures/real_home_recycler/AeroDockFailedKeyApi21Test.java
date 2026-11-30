package com.android.cts.kitsunebihome;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=21,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w360dp-h640dp-port-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class AeroDockFailedKeyApi21Test extends AeroDockFailedKeyTest {}
