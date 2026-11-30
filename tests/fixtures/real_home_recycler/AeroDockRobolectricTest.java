package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Real MainActivity, real dock, real AeroDockBackground and cache. Runs on API 21, 28, 31, 34 through subclasses. Never executed by its author; parent compiles. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w360dp-h640dp-port-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AeroDockRobolectricTest {
  MainActivity a; ActivityController<MainActivity> c;
  AeroWallpaperCache cache(){return AeroWallpaperCache.get();}
  @Before public void reset(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);AeroWallpaperCache.resetForTest();}
  @After public void after(){AeroWallpaperCache.stepHook=null;if(c!=null)c.pause().stop().destroy();if(a!=null&&a.wallpaper!=null&&a.wallpaper.displayed!=null&&a.wallpaper.displayed.isRecycled())a.wallpaper.displayed=null;if(a!=null)a.h.removeCallbacksAndMessages(null);Dialog d=ShadowDialog.getLatestDialog();if(d!=null)d.dismiss();AeroWallpaperCache.resetForTest();}
  void png(int color){
    try{Bitmap b=Bitmap.createBitmap(64,128,Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(b);Paint p=new Paint();p.setColor(color);cv.drawRect(0,0,64,128,p);p.setColor(Color.WHITE);cv.drawRect(0,100,64,128,p);
      File f=new File(RuntimeEnvironment.getApplication().getFilesDir(),"launcher-wallpaper");FileOutputStream o=new FileOutputStream(f);b.compress(Bitmap.CompressFormat.PNG,100,o);o.close();f.setLastModified(System.currentTimeMillis()+color%997);}
    catch(IOException e){throw new AssertionError(e);}
  }
  void start(boolean hide,Boolean aero,String dock){
    Context app=RuntimeEnvironment.getApplication();png(0xff3060c0);
    android.content.SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",hide).putString("homeApps","").putBoolean("wallForce",true).putLong("wallVersion",1);
    if(aero!=null)e.putBoolean(AeroDockBackground.KEY,aero);if(dock!=null)e.putString("dock",dock);e.commit();boot();
  }
  void boot(){c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();settle();}
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void settle(){try{for(int i=0;i<3;i++){assertTrue("cache idle",cache().awaitIdle(10000));drain();}}catch(InterruptedException x){throw new AssertionError(x);}}
  View dockBox(){return (View)a.dockRow1.getParent();}
  Drawable bg(){return dockBox().getBackground();}
  void layout(){DisplayMetricsHolder.apply(a);}
  static final class DisplayMetricsHolder{static void apply(MainActivity a){android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();View r=a.getWindow().getDecorView();
    r.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(m.heightPixels,View.MeasureSpec.EXACTLY));r.layout(0,0,m.widthPixels,m.heightPixels);}}
  void drawDock(){Bitmap b=Bitmap.createBitmap(Math.max(1,dockBox().getWidth()),Math.max(1,dockBox().getHeight()),Bitmap.Config.ARGB_8888);dockBox().draw(new Canvas(b));}
  int runs(){return cache().blurRuns.get();}
  String own(){return "com.android.cts.kitsunebihome";}

  @Test public void defaultOnWhenNeverSet(){
    start(false,null,null);assertFalse(a.sp.contains(AeroDockBackground.KEY));assertTrue(AeroDockBackground.enabled(a.sp));
    assertTrue(bg() instanceof AeroDockBackground);assertNotNull("blurred cache published",cache().snapshot(((AeroDockBackground)bg()).key()));assertTrue(runs()>=1);
  }
  @Test public void persistedOffRestoresExactOriginalBackgroundAndNeverBlurs(){
    start(false,false,null);Drawable d=bg();assertTrue(d instanceof ColorDrawable);assertEquals(0x11000000,((ColorDrawable)d).getColor());assertEquals(0,runs());
    c.pause().stop().destroy();boot();assertEquals(0x11000000,((ColorDrawable)bg()).getColor());assertEquals(0,runs());assertFalse(a.sp.getBoolean(AeroDockBackground.KEY,true));
  }
  @Test public void toggleBackOnAfterOffUsesAeroAgain(){
    start(false,false,null);a.sp.edit().putBoolean(AeroDockBackground.KEY,true).commit();c.pause().stop().destroy();boot();assertTrue(bg() instanceof AeroDockBackground);assertTrue(runs()>=1);
  }
  @Test public void hitsNeverReblurAcrossScrollDragToggleReopenRedraw(){
    start(false,null,null);layout();int base=runs();assertTrue(base>=1);String key=((AeroDockBackground)bg()).key();
    a.select("apps");drain();a.select("home");drain();settle();
    a.setDock(true);drain();layout();drawDock();a.setDock(false);drain();layout();drawDock();bg().invalidateSelf();
    for(int i=0;i<10;i++)drawDock();
    a.sp.edit().putBoolean("hideDock",true).commit();a.select("home");drain();settle();a.sp.edit().putBoolean("hideDock",false).commit();a.select("home");drain();settle();
    assertEquals("no blur from any non-invalidating event",base,runs());assertEquals(key,((AeroDockBackground)bg()).key());
  }
  @Test public void exactlyThreeInvalidationEventsEachRebuildOnce(){
    start(false,null,null);int base=runs();
    png(0xffc03060);a.sp.edit().putLong("wallVersion",2).commit();c.pause().resume();settle();assertEquals("wallpaper change",base+1,runs());
    RuntimeEnvironment.setQualifiers("+land");a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));settle();assertEquals("rotation",base+2,runs());
    RuntimeEnvironment.setQualifiers("+w420dp-h800dp");a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));settle();assertEquals("window resize",base+3,runs());
    layout();drawDock();a.select("apps");a.select("home");settle();assertEquals("nothing else",base+3,runs());
  }
  @Test public void cropAlignsToActualDockPositionAndRowResizeReusesCache(){
    start(false,null,null);layout();AeroDockBackground ab=(AeroDockBackground)bg();int base=runs();
    android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();int[] l=new int[2];
    drawDock();dockBox().getLocationOnScreen(l);int[] want=AeroMath.source(l[0],l[1],l[0]+dockBox().getWidth(),l[1]+dockBox().getHeight(),m.widthPixels,m.heightPixels);assertArrayEquals(want,ab.lastSource);
    int[] one=ab.lastSource.clone();
    a.setDock(true);drain();layout();drawDock();dockBox().getLocationOnScreen(l);
    want=AeroMath.source(l[0],l[1],l[0]+dockBox().getWidth(),l[1]+dockBox().getHeight(),m.widthPixels,m.heightPixels);assertArrayEquals("two rows aligned",want,ab.lastSource);
    assertEquals("dock grows upward, bottom stays",one[3],ab.lastSource[3]);assertTrue("top moved up",ab.lastSource[1]<one[1]);assertEquals("resize does not reblur",base,runs());
  }
  @Test public void noLiveBlurOrCaptureAnywhereOnAnyApi() throws Exception {
    String[] banned={"RenderEffect","RenderNode","PixelCopy","MediaProjection","createScreenCaptureBitmap","captureLayers","BlurMaskFilter","RenderScript"};
    for(Class<?> k:new Class<?>[]{AeroDockBackground.class,AeroWallpaperCache.class,AeroMath.class,MainActivity.class,IconDock.class,IconGrid.class,IconDrag.class,IconSurface.class}){
      InputStream in=k.getResourceAsStream(k.getSimpleName()+".class");assertNotNull(k.getName(),in);ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))>0)o.write(buf,0,n);in.close();
      String s=new String(o.toByteArray(),"ISO-8859-1");for(String b:banned)assertFalse(k.getSimpleName()+" references "+b,s.contains(b));
    }
    start(false,null,null);assertTrue("wallpaper drawable is the real dock background",bg() instanceof AeroDockBackground);
  }
  @Test public void iconsAndLabelsAreNeverBlurredAndStayWhiteShadowedInBothRows(){
    installDockApp("test.aero.first");installDockApp("test.aero.second");
    start(false,null,"test.aero.first,,,,,,test.aero.second");a.setDock(true);drain();layout();
    for(GridLayout g:new GridLayout[]{a.dockRow1,a.dockRow2}){int seen=0;for(int i=0;i<g.getChildCount();i++)seen+=check(g.getChildAt(i));
      assertTrue("each row has a real labelled dock cell",seen>0);}
  }
  void installDockApp(String pkg){
    android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName=pkg;ai.name=pkg;ai.nonLocalizedLabel=pkg;ai.enabled=true;ai.flags=android.content.pm.ApplicationInfo.FLAG_INSTALLED;
    android.content.pm.ActivityInfo ac=new android.content.pm.ActivityInfo();ac.packageName=pkg;ac.name=pkg+".Main";ac.applicationInfo=ai;ac.enabled=true;ac.exported=true;
    android.content.pm.PackageInfo pi=new android.content.pm.PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pi.activities=new android.content.pm.ActivityInfo[]{ac};
    android.content.pm.ResolveInfo ri=new android.content.pm.ResolveInfo();ri.activityInfo=ac;ShadowPackageManager pm=Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager());pm.installPackage(pi);
    android.content.Intent launch=new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);pm.addResolveInfoForIntent(launch,ri);pm.addResolveInfoForIntent(new android.content.Intent(launch).setPackage(pkg),ri);
  }
  int check(View v){
    int n=0;assertEquals(View.LAYER_TYPE_NONE,v.getLayerType());
    if(v instanceof TextView&&((TextView)v).getText().length()>0){TextView t=(TextView)v;assertTrue("shadow",t.getShadowRadius()>0);if("+".contentEquals(t.getText()))assertEquals("empty-slot control keeps its existing translucent white",0xaaffffff,t.getCurrentTextColor());else{assertEquals("app labels stay opaque white",-1,t.getCurrentTextColor());n++;}}
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)n+=check(g.getChildAt(i));}return n;
  }
  @Test public void hideDockBuildsNoDockAndNeverBlurs(){
    start(true,null,null);assertNull(a.dockRow1);assertEquals(0,runs());a.select("apps");a.select("home");settle();assertEquals(0,runs());
  }
  @Test public void dpadBetweenRowsWorksWithAeroBackgroundInstalled() throws Exception {
    // This test navigates an onboarded launcher, not the asynchronous first-run consent modal.
    new UpdaterStore(RuntimeEnvironment.getApplication()).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    // Set the window-session input mode before mounting, as a D-pad-driven launch does.
    new android.app.Instrumentation().setInTouchMode(false);
    start(false,null,null);assertTrue(bg() instanceof AeroDockBackground);layout();
    assertFalse("D-pad navigation is outside touch mode",a.dockRow1.isInTouchMode());
    for(int col=0;col<a.dockCols();col++){
      View top=a.dockRow1.getChildAt(col);
      assertTrue("top row takes focus in column "+col,top.requestFocus());drain();
      assertTrue("down key consumed in column "+col,top.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
      assertTrue("down immediately focuses second row in column "+col,a.dockRow2.getChildAt(col).isFocused());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);layout();drain();layout();
      assertTrue("down focuses second row in column "+col,a.dockRow2.getChildAt(col).isFocused());
      assertTrue("up key consumed in column "+col,a.dockRow2.getChildAt(col).dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP)));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);layout();drain();layout();
      assertTrue("up focuses first row in column "+col,a.dockRow1.getChildAt(col).isFocused());
      assertEquals("closed row is exactly zero height",0,a.dockRow2.getLayoutParams().height);
      assertEquals("closed row is gone",View.GONE,a.dockRow2.getVisibility());
    }
  }
  @Test public void secondColumnFocusSurvivesRepeatedAnimatedCollapseAndReopen() throws Exception {
    new UpdaterStore(RuntimeEnvironment.getApplication()).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    new android.app.Instrumentation().setInTouchMode(false);
    start(false,null,null);layout();
    final View top=a.dockRow1.getChildAt(1),bottom=a.dockRow2.getChildAt(1);
    for(int cycle=0;cycle<3;cycle++){
      assertTrue("initial top focus cycle "+cycle,top.requestFocus());drain();
      assertTrue(top.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
      assertTrue("immediate real Down focus cycle "+cycle,bottom.isFocused());
      for(int frame=0;frame<20;frame++){
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(16,TimeUnit.MILLISECONDS);layout();
        assertTrue("opening frame keeps nonzero layout cycle "+cycle+" frame "+frame,a.dockRow2.getLayoutParams().height>=1);
        assertTrue("opening traversal preserves focus cycle "+cycle+" frame "+frame,bottom.isFocused());
      }
      assertTrue("settled column one Down",bottom.isFocused());
      assertTrue(bottom.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP)));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);layout();drain();layout();
      assertTrue("Up returns real focus",top.isFocused());
      assertEquals("closed state height unchanged",0,a.dockRow2.getLayoutParams().height);
      assertEquals("closed state visibility unchanged",View.GONE,a.dockRow2.getVisibility());
    }
  }
  @Test public void publishedBitmapIsNeverRecycledEvenAfterSupersede(){
    start(false,null,null);AeroDockBackground ab=(AeroDockBackground)bg();Bitmap first=cache().snapshot(ab.key());assertNotNull(first);
    png(0xff20a050);a.sp.edit().putLong("wallVersion",9).commit();c.pause().resume();settle();
    assertFalse("old published bitmap must stay valid for any in-flight draw",first.isRecycled());first.getPixel(0,0);
    layout();drawDock();assertNotNull(cache().snapshot(((AeroDockBackground)bg()).key()));
  }
  @Test public void staleKeyNeverDrawsAcrossRotationUntilNewCacheReady(){
    start(false,null,null);layout();AeroDockBackground ab=(AeroDockBackground)bg();drawDock();assertNotNull(ab.lastSource);
    AeroWallpaperCache.stepHook=new Runnable(){public void run(){try{Thread.sleep(300);}catch(InterruptedException e){}}};
    RuntimeEnvironment.setQualifiers("+land");a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));layout();
    AeroDockBackground nb=(AeroDockBackground)bg();drawDock();assertNull("new key not ready: flat fallback, never the old orientation bitmap",nb.lastSource);
    AeroWallpaperCache.stepHook=null;settle();drawDock();assertNotNull(nb.lastSource);
  }
  @Test public void supersededBuildIsAbandonedAtStepsNotJustPublish() throws Exception {
    start(false,null,null);settle();AeroWallpaperCache.resetForTest();Context app=RuntimeEnvironment.getApplication();File f=new File(app.getFilesDir(),"launcher-wallpaper");
    final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);final AtomicBoolean first=new AtomicBoolean(true);
    AeroWallpaperCache.stepHook=new Runnable(){public void run(){if(first.compareAndSet(true,false)){entered.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){}}}};
    AeroWallpaperCache k=cache();k.request(app,"A",360,640,true,f,null);assertTrue(entered.await(10,TimeUnit.SECONDS));
    k.request(app,"B",360,640,true,f,null);release.countDown();assertTrue(k.awaitIdle(10000));drain();
    assertNull("A abandoned",k.snapshot("A"));assertNotNull("B published",k.snapshot("B"));assertEquals("A never reached blur, only B blurred",1,k.blurRuns.get());
  }
  @Test public void buildUsesItsOwnDecodeEvenIfLauncherWallpaperBitmapIsRecycledMidBuild() throws Exception {
    start(false,null,null);settle();Context app=RuntimeEnvironment.getApplication();File f=new File(app.getFilesDir(),"launcher-wallpaper");
    final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);final AtomicBoolean first=new AtomicBoolean(true);
    AeroWallpaperCache.stepHook=new Runnable(){public void run(){if(first.compareAndSet(true,false)){entered.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){}}}};
    AeroWallpaperCache k=cache();k.request(app,"own",360,640,true,f,null);assertTrue(entered.await(10,TimeUnit.SECONDS));
    Bitmap shown=a.wallpaper.displayed;if(shown!=null){shown.recycle();a.wallpaper.displayed=null;}
    release.countDown();assertTrue(k.awaitIdle(10000));drain();assertNotNull("independent decode survives the other class recycling its bitmap",k.snapshot("own"));
  }
  @Test public void boundedMemoryOnePublishedBitmapAtScreenOverEight(){
    start(false,null,null);android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();Bitmap b=cache().snapshot(((AeroDockBackground)bg()).key());
    assertEquals(AeroMath.cacheW(m.widthPixels),b.getWidth());assertEquals(AeroMath.cacheH(m.heightPixels),b.getHeight());assertTrue(b.getByteCount()<2*1024*1024);
  }
  @Test public void renderRestoresSharedDrawableBoundsAndOwnsItsBitmap(){
    android.graphics.drawable.BitmapDrawable d=new android.graphics.drawable.BitmapDrawable(RuntimeEnvironment.getApplication().getResources(),Bitmap.createBitmap(200,300,Bitmap.Config.ARGB_8888));
    d.setBounds(3,4,5,6);Bitmap out=AeroWallpaperCache.render(d);assertNotNull(out);assertEquals(new Rect(3,4,5,6),d.getBounds());assertNotSame(d.getBitmap(),out);
  }
  @Test public void assetNameMatchesLauncherWallpaperLiteral(){assertEquals("launcher-default.png",AeroWallpaperCache.ASSET);}
  @Test public void systemWallpaperChangeBroadcastInvalidatesOnceOnAnyApiWithoutWallVersion(){
    start(false,null,null);a.sp.edit().putBoolean("wallForce",false).commit();a.wallpaper.drawing=false;AeroWallpaperCache.unwatchForTest();
    ((AeroDockBackground)bg()).ensure();settle();String k1=((AeroDockBackground)bg()).key();int base=runs();
    ((AeroDockBackground)bg()).ensure();settle();assertEquals("no change, no rebuild",base,runs());assertEquals(k1,((AeroDockBackground)bg()).key());
    RuntimeEnvironment.getApplication().sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_WALLPAPER_CHANGED));drain();
    AeroDockBackground.refreshOn(a);settle();assertNotEquals("key changed with wallVersion untouched",k1,((AeroDockBackground)bg()).key());assertEquals(1L,a.sp.getLong("wallVersion",0));
    for(int i=0;i<5;i++){layout();drawDock();}AeroDockBackground.refreshOn(a);settle();assertTrue("draws never rebuild",runs()<=base+1);
  }
  @org.robolectric.annotation.Implements(android.app.WallpaperManager.class)
  public static class ReadableWallpaperShadow extends ShadowWallpaperManager {
    @org.robolectric.annotation.Implementation protected Drawable getDrawable(){return new ColorDrawable(0xff234567);}
  }
  @Test @Config(shadows=ReadableWallpaperShadow.class) public void foregroundSystemWallpaperBroadcastReKeysAndRebuildsWithNoResumeAndNoManualEnsure(){
    start(false,null,null);a.sp.edit().putBoolean("wallForce",false).commit();a.wallpaper.drawing=false;AeroWallpaperCache.unwatchForTest();
    ((AeroDockBackground)bg()).ensure();settle();String k1=((AeroDockBackground)bg()).key();int base=runs();
    RuntimeEnvironment.getApplication().sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_WALLPAPER_CHANGED));drain();settle();
    assertNotEquals("dock re-keyed by the callback alone",k1,((AeroDockBackground)bg()).key());assertEquals("exactly one rebuild",base+1,runs());
  }
  @Test public void launcherWallpaperImportCompletionRefreshReKeysDockWithoutResume(){
    start(false,null,null);String k1=((AeroDockBackground)bg()).key();int base=runs();
    png(0xffd0a020);a.sp.edit().putLong("wallVersion",77).commit();a.wallpaper.refresh(false);settle();
    assertNotEquals(k1,((AeroDockBackground)bg()).key());assertEquals(base+1,runs());
    a.wallpaper.refresh(false);settle();assertEquals("early return keeps no extra work",base+1,runs());
  }
  @Test public void dockOffNeverRebuildsOnWallpaperRefreshOrBroadcast(){
    start(false,false,null);a.wallpaper.refresh(true);RuntimeEnvironment.getApplication().sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_WALLPAPER_CHANGED));drain();settle();assertEquals(0,runs());
  }
  void broadcast(){RuntimeEnvironment.getApplication().sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_WALLPAPER_CHANGED));drain();settle();}
  @Test public void oldCallbackAfterToggleOffIsInertEvenIfStronglyHeld(){
    start(false,null,null);a.wallpaper.drawing=false;AeroDockBackground old=(AeroDockBackground)bg();old.ensure();settle();int base=runs();
    a.sp.edit().putBoolean(AeroDockBackground.KEY,false).commit();c.pause().resume();a.wallpaper.drawing=false;
    String k=old.key();broadcast();assertEquals(base,runs());assertEquals(k,old.key());
  }
  @Test public void oldCallbackAfterHideDockAndDestroyIsInert(){
    start(false,null,null);a.wallpaper.drawing=false;AeroDockBackground old=(AeroDockBackground)bg();old.ensure();settle();int base=runs();
    a.sp.edit().putBoolean("hideDock",true).commit();c.pause().stop().destroy();boot();broadcast();assertEquals("hidden dock, destroyed old",base,runs());assertNull(a.dockRow1);
  }
  @Test public void unwatchRemovesRealReceiverNoDuplicateIncrements(){
    start(false,null,null);int g=AeroWallpaperCache.wallGen.get();AeroWallpaperCache.unwatchForTest();broadcast();assertEquals("no receiver after unwatch",g,AeroWallpaperCache.wallGen.get());
    ((AeroDockBackground)bg()).ensure();broadcast();assertEquals("one receiver, one increment",g+1,AeroWallpaperCache.wallGen.get());
  }
}
