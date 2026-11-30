package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadow.api.Shadow;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class MediaBatchNandTest {
 @Test public void realNativePercentageAndDiagnostics() {
  assertEquals("Acquiring NAND data: 45%",PlayerRetry.bufferingText(false,45,0,false));
  assertEquals("Acquiring NAND data: 0%",PlayerRetry.bufferingText(false,-1,0,false));
  assertEquals("Acquiring NAND data: 100%",PlayerRetry.bufferingText(false,101,0,false));
  String s=PlayerRetry.bufferingText(false,63,0,true);
  assertTrue(s.startsWith("Acquiring NAND data: 63%"));
  assertEquals("Acquiring NAND data: 63%",DebugOverlay.status(false,false,s,""));
  assertTrue(PlayerRetry.isBuffering(s)); assertTrue(PlayerRetry.pendingPhase(s));
 }
 @Test public void legacySatelliteAndBannerLifetime() {
  assertEquals("Acquiring Satellite: 45%",PlayerRetry.bufferingText(true,45,3000,true));
  assertTrue(PlayerRetry.isBuffering("Buffering 34%"));
  assertEquals(PlayerRetry.BANNER_HOLD,PlayerRetry.bannerAction(false,false,false,true,"Acquiring NAND data: 7%",false));
  assertEquals(PlayerRetry.BANNER_HIDE,PlayerRetry.bannerAction(false,false,false,false,"Playing",false));
  assertTrue(PlayerRetry.autoShowOnBuffer(false,false,"Acquiring NAND data: 17%"));
 }
}
