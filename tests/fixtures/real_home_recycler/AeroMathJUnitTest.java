package com.android.cts.kitsunebihome;

import org.junit.Test;
import static org.junit.Assert.*;

public class AeroMathJUnitTest {
  @Test public void keyChangesOnlyOnWallpaperRotationResize(){
    String k=AeroMath.key(5,1080,2400,0);assertEquals(k,AeroMath.key(5,1080,2400,0));assertNotEquals(k,AeroMath.key(6,1080,2400,0));assertNotEquals(k,AeroMath.key(5,1080,2400,1));assertNotEquals(k,AeroMath.key(5,1000,2400,0));
  }
  @Test public void sourceAlignsAndResizeKeepsBottom(){
    assertArrayEquals(new int[]{0,250,135,275},AeroMath.source(0,2000,1080,2200,1080,2400));assertArrayEquals(new int[]{0,250,135,300},AeroMath.source(0,2000,1080,2400,1080,2400));
    int[] o=AeroMath.source(-50,2300,2000,3000,1080,2400);assertTrue(o[0]>=0&&o[2]<=135&&o[3]<=300&&o[2]>o[0]&&o[3]>o[1]);
  }
  @Test public void centerCropWideAndTall(){assertArrayEquals(new int[]{500,0,1500,1000},AeroMath.centerCrop(2000,1000,1000,1000));assertArrayEquals(new int[]{0,500,1000,1500},AeroMath.centerCrop(1000,2000,1000,1000));}
  @Test public void sampleBoundsBothDimensionsIndependently(){
    int s=AeroWallpaperCache.sample(4000,3000,1440,2560);assertEquals(4,s);
    s=AeroWallpaperCache.sample(100,6000,1440,2560);assertTrue(100/s>=1&&6000/s<=2560||s>=64);assertTrue(6000L/s<=2560||s==64);
    assertEquals("1px high wide strip rejected",0,AeroWallpaperCache.sample(1000000,1,2880,5120));
    assertEquals("intmax x1 rejected",0,AeroWallpaperCache.sample(Integer.MAX_VALUE,1,2880,5120));
    s=AeroWallpaperCache.sample(Integer.MAX_VALUE,Integer.MAX_VALUE,2880,5120);assertTrue("intmax square rejected or independently bounded",s==0||(Integer.MAX_VALUE/(long)s>=1&&Integer.MAX_VALUE/(long)s<=2880&&Integer.MAX_VALUE/(long)s<=5120&&(Integer.MAX_VALUE/(long)s)*(Integer.MAX_VALUE/(long)s)<=AeroWallpaperCache.MAX_OUT_PIXELS));
    s=AeroWallpaperCache.sample(1000000,100,2880,5120);assertTrue(s==0||((1000000L/s)<=2880&&(100L/s)>=1&&(1000000L/s)*(100L/s)<=AeroWallpaperCache.MAX_OUT_PIXELS));
    s=AeroWallpaperCache.sample(40000,2000,2880,5120);assertTrue(s>0&&40000L/s<=2880&&2000L/s>=1);
    assertEquals(0,AeroWallpaperCache.sample(0,5,10,10));assertEquals(0,AeroWallpaperCache.sample(-1,-1,10,10));assertEquals(1,AeroWallpaperCache.sample(500,500,1440,2560));
  }
}
