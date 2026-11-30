package com.android.cts.kitsunebihome;

import android.graphics.*;
import java.io.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Same-descriptor decode. Not run by its author. Robolectric graphics shadows may not honour real PNG dimensions through decodeFileDescriptor; this class alone runs in NATIVE graphics mode so real PNG dimensions are decoded. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AeroDecodePinnedTest {
  File dir(){return RuntimeEnvironment.getApplication().getFilesDir();}
  File png(String name,int w,int h,int color){try{File f=new File(dir(),name);Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);new Canvas(b).drawColor(color);FileOutputStream o=new FileOutputStream(f);b.compress(Bitmap.CompressFormat.PNG,100,o);o.close();return f;}catch(IOException e){throw new AssertionError(e);}}

  @Test public void heldDescriptorStillDecodesOldSmallImageAfterAtomicRenameOfLargerOne() throws Exception {
    File target=png("launcher-wallpaper",64,128,0xff3060c0);File huge=png("incoming",1024,1024,0xffc03060);
    FileInputStream in=new FileInputStream(target);
    try{
      assertTrue("atomic replace, like importImage",huge.renameTo(target));
      Bitmap b=AeroWallpaperCache.decodePinned(in,360,640);
      assertNotNull(b);assertEquals("pixels come from the pinned OLD inode, not the renamed huge one",64,b.getWidth());assertEquals(128,b.getHeight());
    } finally { in.close(); }
  }
  @Test public void boundsAndPixelPassUseTheSameOpenDescriptor() throws Exception {
    File f=png("w",64,128,0xff102030);FileInputStream in=new FileInputStream(f);
    try{Bitmap b=AeroWallpaperCache.decodePinned(in,360,640);assertNotNull(b);assertEquals(64,b.getWidth());
      Bitmap again=AeroWallpaperCache.decodePinned(in,360,640);assertNotNull("rewound, reusable",again);assertEquals(64,again.getWidth());}finally{in.close();}
  }
  @Test public void garbageFileNeverThrowsFromDecodeApp() throws Exception {
    File bad=new File(dir(),"launcher-wallpaper");FileOutputStream o=new FileOutputStream(bad);o.write(new byte[]{1,2,3});o.close();
    Bitmap b=AeroWallpaperCache.decodeApp(RuntimeEnvironment.getApplication(),bad,360,640);
    assertTrue("garbage file: asset fallback or null, never an exception (does not prove descriptor closure)",b==null||b.getWidth()>0);assertTrue(bad.delete());
  }
  @Test public void missingFileUsesAssetPathUnchanged(){
    Bitmap b=AeroWallpaperCache.decodeApp(RuntimeEnvironment.getApplication(),new File(dir(),"none"),360,640);assertTrue(b==null||b.getWidth()>0);
  }
  static BitmapFactory.Options optsBoundsOnly(){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;return o;}
  @Test public void sampleRejectedFileIsFlatNotDefaultAsset() throws Exception {
    android.content.Context app=RuntimeEnvironment.getApplication();
    Bitmap asset=AeroWallpaperCache.decodeApp(app,new File(dir(),"none"),360,640);
    assertNotNull("default asset must be reachable to prove rejection does not fall back",asset); // proves the default asset is reachable, so a null below is the reject and not a missing asset
    File f=png("launcher-wallpaper",1,6000,0xff808080); // 2sw=720,2sh=1280: sample 8 gives width 0, so sample() returns 0
    assertEquals(0,AeroWallpaperCache.sample(1,6000,720,1280));
    FileInputStream in=new FileInputStream(f);
    try{AeroWallpaperCache.decodePinned(in,360,640);fail("helper throws on reject");}catch(IllegalStateException expected){}finally{in.close();}
    assertNull("reject means flat tint, not the default asset",AeroWallpaperCache.decodeApp(app,f,360,640));
  }
  @Implements(android.app.WallpaperManager.class)
  public static class CountingSystemWallpaper extends org.robolectric.shadows.ShadowWallpaperManager {
    static int reads;
    @Implementation protected android.graphics.drawable.Drawable getDrawable(){reads++;return new android.graphics.drawable.ColorDrawable(0xff19b34a);}
  }
  static final AeroWallpaperCache.Cancel NEVER_CANCEL=new AeroWallpaperCache.Cancel(){public boolean now(){return false;}};
  @Test @Config(shadows=CountingSystemWallpaper.class) public void rejectedAppBuildStaysFlatEvenWhenSystemWallpaperIsReadable(){
    android.content.Context app=RuntimeEnvironment.getApplication();
    CountingSystemWallpaper.reads=0;
    Bitmap system=AeroWallpaperCache.build(app,360,640,false,null,NEVER_CANCEL);
    assertNotNull("system wallpaper is readable through the real build",system);assertEquals(1,CountingSystemWallpaper.reads);system.recycle();
    File rejected=png("launcher-wallpaper",1,6000,0xff808080);
    CountingSystemWallpaper.reads=0;
    assertNull("rejected chosen app source means flat dock",AeroWallpaperCache.build(app,360,640,true,rejected,NEVER_CANCEL));
    assertEquals("app rejection must not read system wallpaper",0,CountingSystemWallpaper.reads);
  }
  @Test @Config(shadows=CountingSystemWallpaper.class) public void unreadableAppBuildUsesVisibleDefaultAssetWithoutReadingSystem() throws Exception {
    android.content.Context app=RuntimeEnvironment.getApplication();
    File bad=new File(dir(),"launcher-wallpaper");try(FileOutputStream out=new FileOutputStream(bad)){out.write(new byte[]{1,2,3});}
    Bitmap expected=AeroWallpaperCache.build(app,360,640,true,new File(dir(),"missing-private-wallpaper"),NEVER_CANCEL);
    assertNotNull("bundled visible-wallpaper fallback is readable",expected);
    CountingSystemWallpaper.reads=0;
    Bitmap actual=AeroWallpaperCache.build(app,360,640,true,bad,NEVER_CANCEL);
    assertNotNull("unreadable private image uses bundled asset like LauncherWallpaper",actual);
    assertEquals("app fallback must not read system wallpaper",0,CountingSystemWallpaper.reads);
    assertTrue("actual build uses the same visible default asset",expected.sameAs(actual));expected.recycle();actual.recycle();
  }

}
