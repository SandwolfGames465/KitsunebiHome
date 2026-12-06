package com.android.cts.kitsunebihome;
import android.app.*;import android.content.pm.*;import android.content.res.*;import android.graphics.*;import android.graphics.drawable.*;import android.os.*;import android.widget.*;
import java.util.concurrent.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
/** Synthetic recovery controls, not Fortnite assets or physical tablet confirmation. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,application=TabletTestApplication.class,shadows=IconRecoveryRobolectricTest.NoForeignResources.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class IconRecoveryRobolectricTest {
 @Implements(className="android.app.ApplicationPackageManager",isInAndroidSdk=false)
 public static class NoForeignResources extends org.robolectric.shadows.ShadowApplicationPackageManager {
  @Implementation @Override protected Resources getResourcesForApplication(ApplicationInfo app)throws PackageManager.NameNotFoundException{
   if("synthetic.recovery".equals(app.packageName))throw new PackageManager.NameNotFoundException("Synthetic app deliberately has no manifest/resources");
   return super.getResourcesForApplication(app);
  }
 }
 Application c;Resources r;
 @Before public void init(){c=RuntimeEnvironment.getApplication();r=c.getResources();}
 Bitmap raster(int size,int color){Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);b.eraseColor(color);return b;}
 Drawable bitmap(int size,int color){return new BitmapDrawable(null,raster(size,color));}
 Drawable throwing(){return new Drawable(){public void draw(Canvas x){throw new IllegalArgumentException("synthetic");}public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}};}
 class Fake extends ApplicationInfo{
  Drawable fallback;int calls;
  Fake(Drawable d){packageName="synthetic.recovery";fallback=d;}
  @Override public Drawable loadIcon(PackageManager pm){calls++;return fallback;}
 }
 int id(String name){int id=r.getIdentifier(name,"drawable","com.android.cts.kitsunebihome");assertTrue(id!=0);return id;}
 void drain(AppCatalog a)throws Exception{a.worker.submit(()->{}).get(15,TimeUnit.SECONDS);a.iconWorker.submit(()->{}).get(15,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
 @Test public void transparentRasterAndVectorLikeDrawableAreNotSuccessfulRenders(){assertNull(AppIcon.renderVisible(bitmap(24,Color.TRANSPARENT),80));assertNull(AppIcon.renderVisible(new ColorDrawable(Color.TRANSPARENT),80));}
 @Test public void oneNonzeroAlphaPixelIsContentNotAnOpacityThreshold(){Bitmap b=raster(24,0);b.setPixel(23,23,0x01000000);assertNotNull(AppIcon.renderVisible(new BitmapDrawable(null,b),24));}
 @Test public void drawingExceptionIsRecoverableWithoutCatchingErrors(){assertNull(AppIcon.renderVisible(throwing(),80));try{AppIcon.renderVisible(new Drawable(){public void draw(Canvas c){throw new AssertionError("not swallowed");}public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return 0;}},80);fail();}catch(AssertionError expected){assertEquals("not swallowed",expected.getMessage());}}
 @Test public void transparentPrimaryRecoversVisiblePmRaster(){Fake app=new Fake(bitmap(24,Color.BLUE));assertNull(AppIcon.renderVisible(bitmap(80,0),80));Bitmap b=AppIcon.recoverRendered(c,app,80);assertNotNull(b);assertEquals(Color.BLUE,b.getPixel(40,40));assertEquals(1,app.calls);}
 @Test public void throwingPrimaryCanRecoverVisiblePmVector(){Fake app=new Fake(new ColorDrawable(Color.GREEN));assertNull(AppIcon.renderVisible(throwing(),80));assertEquals(Color.GREEN,AppIcon.recoverRendered(c,app,80).getPixel(0,0));}
 @Test public void tinyFallbackStaysIntrinsicAndCenteredAtDifferentTargets(){Fake app=new Fake(bitmap(8,Color.YELLOW));for(int size:new int[]{24,80,144}){Bitmap b=AppIcon.recoverRendered(c,app,size);int n=0;for(int y=0;y<size;y++)for(int x=0;x<size;x++)if(Color.alpha(b.getPixel(x,y))>0)n++;assertEquals(64,n);assertEquals(size,b.getWidth());assertEquals(Bitmap.DENSITY_NONE,b.getDensity());}}
 @Test public void nullThrowingAndInvisibleFallbackRemainMisses(){assertNull(AppIcon.recoverRendered(c,new Fake(null),80));assertNull(AppIcon.recoverRendered(c,new Fake(throwing()),80));assertNull(AppIcon.recoverRendered(c,new Fake(bitmap(24,0)),80));}
 @Test public void nullLayerAdaptiveRemainsEligibleAndVisible(){Drawable a=new AdaptiveIconDrawable(null,bitmap(96,Color.BLUE));assertEquals(96,AppIcon.quality(a));assertSame(a,AppIcon.better(null,a));assertNotNull(AppIcon.renderVisible(a,144));}
 @Test public void emptyAdaptiveStillFailsButBackgroundOnlyCanRender(){assertEquals(-1,AppIcon.quality(new AdaptiveIconDrawable(null,null)));assertNull(AppIcon.renderVisible(new AdaptiveIconDrawable(null,null),144));Drawable bg=new AdaptiveIconDrawable(new ColorDrawable(Color.GREEN),null);assertTrue(AppIcon.quality(bg)>0);assertNotNull(AppIcon.renderVisible(bg,144));}
 @Test public void bitmapXmlWrapperResolvesRawSourceAndNeverUpscales(){ApplicationInfo a=new ApplicationInfo();a.sourceDir="/unreadable/base.apk";a.splitSourceDirs=new String[]{"/unreadable/split.apk"};Drawable d=AppIcon.resource(r,a,id("fixture_icon_wrapper"),192,480);assertTrue(d instanceof BitmapDrawable);assertEquals(24,((BitmapDrawable)d).getBitmap().getWidth());Bitmap b=AppIcon.renderVisible(d,192);assertEquals(0,Color.alpha(b.getPixel(83,96)));assertEquals(255,Color.alpha(b.getPixel(84,96)));assertNull(AppIcon.unscaled(r,id("fixture_icon_wrapper"),9));}
 @Test public void unreadableApkPathsStillAllowNormalPmFallback(){Fake a=new Fake(bitmap(24,Color.BLUE));a.sourceDir="/unreadable/base.apk";a.splitSourceDirs=new String[]{"/unreadable/split.apk"};assertNotNull(AppIcon.loadRendered(c,a,80));}
 @Test public void catalogNeverCachesAnInvisibleSuccessAndCanRetry()throws Exception{Fake app=new Fake(bitmap(24,0));AppCatalog catalog=new AppCatalog(c,()->{});try{ImageView v=new ImageView(c);v.setLayoutParams(new FrameLayout.LayoutParams(80,80));catalog.bind(v,app);drain(catalog);assertNull(v.getDrawable());assertEquals(0,catalog.icons.size());assertTrue(catalog.waiting.isEmpty());int loads=catalog.iconLoads;app.fallback=bitmap(24,Color.BLUE);catalog.bind(v,app);drain(catalog);assertNotNull(v.getDrawable());assertEquals(loads+1,catalog.iconLoads);catalog.bind(v,app);assertEquals(loads+1,catalog.iconLoads);}finally{catalog.close();}}
 @Test public void catalogCanRecoverAfterPrimaryDrawFailureAndWarmRebind()throws Exception{Fake app=new Fake(throwing()){@Override public Drawable loadIcon(PackageManager pm){assertNotSame(Looper.getMainLooper(),Looper.myLooper());return ++calls==1?throwing():bitmap(24,Color.BLUE);}};AppCatalog catalog=new AppCatalog(c,()->{});try{ImageView v=new ImageView(c);v.setLayoutParams(new FrameLayout.LayoutParams(80,80));catalog.bind(v,app);drain(catalog);assertNotNull(v.getDrawable());assertEquals(2,app.calls);int loads=catalog.iconLoads;catalog.bind(v,app);assertEquals(loads,catalog.iconLoads);}finally{catalog.close();}}
 @Test public void catalogRecoversWhenPrimaryIsTransparentNotThrowing()throws Exception{Fake app=new Fake(bitmap(24,0)){@Override public Drawable loadIcon(PackageManager pm){return ++calls==1?bitmap(24,0):bitmap(24,Color.BLUE);}};AppCatalog catalog=new AppCatalog(c,()->{});try{ImageView v=new ImageView(c);v.setLayoutParams(new FrameLayout.LayoutParams(80,80));catalog.bind(v,app);drain(catalog);assertNotNull(v.getDrawable());assertEquals(Color.BLUE,((BitmapDrawable)v.getDrawable()).getBitmap().getPixel(40,40));assertEquals(2,app.calls);}finally{catalog.close();}}
 @Test public void goodPrimaryDoesNotTriggerRecoveryOrExtraPmExtraction(){Fake app=new Fake(bitmap(24,Color.BLUE));assertNotNull(AppIcon.loadRendered(c,app,80));assertEquals(1,app.calls);}
}
