package com.android.cts.kitsunebihome;

import android.graphics.Color;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Accent policy: orange default, wallpaper-derived only on API31+ with a real reported color. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class AccentRobolectricTest {
  @After public void reset(){Accent.publish(Accent.ORANGE,false);}
  @Test public void belowApi31AlwaysOrangeEvenWithWallpaperColor(){
    assertEquals(Accent.ORANGE,Accent.choose(30,0xff2255cc));assertEquals(Accent.ORANGE,Accent.choose(21,0xff2255cc));
  }
  @Test public void noColorOrGreyWallpaperIsOrange(){
    assertEquals(Accent.ORANGE,Accent.choose(34,0));assertEquals(Accent.ORANGE,Accent.choose(34,0xff808080));
  }
  @Test public void api31PlusDerivesReadableAccentFromActualColor(){
    int c=Accent.choose(31,0xff0b2a6b);assertNotEquals(Accent.ORANGE,c);
    float[] hsv=new float[3];Color.colorToHSV(c,hsv);assertTrue(hsv[2]>=0.84f);assertTrue(hsv[1]>=0.54f);
    float[] src=new float[3];Color.colorToHSV(0xff0b2a6b,src);assertEquals(src[0],hsv[0],2f);
  }
  @Test public void publishUpdatesEverySharedConstantAndFillsKeepHue(){
    assertTrue(Accent.publish(0xff33aa55,true));
    assertEquals(0xff33aa55,Accent.get());assertEquals(0xff33aa55,MainActivity.ORANGE);assertEquals(0xff33aa55,OsdDialog.ORANGE);
    assertEquals(0xff33aa55,PermActivity.ORANGE);assertEquals(0xff33aa55,PermissionMenu.ORANGE);assertEquals(0xff33aa55,RemoteButtonsMenu.ORANGE);
    assertEquals(0x3333aa55,Accent.fill(0x33));assertTrue(Accent.fromWallpaper());
    assertFalse("same value is not a change",Accent.publish(0xff33aa55,true));
  }
  @Test public void refreshWithoutWallpaperColorsStaysOrangeAndNotWallpaper(){
    Accent.refresh(RuntimeEnvironment.getApplication());
    if(Accent.fromWallpaper())assertNotEquals(Accent.ORANGE,Accent.get()); else assertEquals(Accent.ORANGE,Accent.get());
  }
  @Test @Config(sdk=28) public void refreshOnApi28IsOrangeAndNeverWallpaper(){
    Accent.publish(0xff33aa55,true);assertTrue(Accent.refresh(RuntimeEnvironment.getApplication()));
    assertEquals(Accent.ORANGE,Accent.get());assertFalse(Accent.fromWallpaper());
  }
  @Test public void healthColorsAreNotAccent(){
    Accent.publish(0xff33aa55,true);
    assertEquals(0xff33aa55,Accent.get());
    assertNotEquals(Accent.get(),ChannelHealthPolicy.color(new ChannelHealthPolicy.State(),0));
  }
}
