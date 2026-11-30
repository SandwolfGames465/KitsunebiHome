package com.android.cts.kitsunebihome;
import android.content.Context;
import android.graphics.*;
import android.os.Looper;
import android.view.View;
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

/** Failed-key policy on the real cache and real dock. Failure is forced deterministically by throwing from the production stepHook on the build thread (build catches RuntimeException and returns null). Not run by its author. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w360dp-h640dp-port-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AeroDockFailedKeyTest {
  MainActivity a; ActivityController<MainActivity> c; final AtomicBoolean failNow=new AtomicBoolean(false);
  AeroWallpaperCache cache(){return AeroWallpaperCache.get();}
  @Before public void reset(){AeroWallpaperCache.resetForTest();}
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);AeroWallpaperCache.resetForTest();}
  void failBuilds(){failNow.set(true);AeroWallpaperCache.stepHook=new Runnable(){public void run(){if(failNow.get())throw new IllegalStateException("forced unreadable wallpaper");}};}
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void settle(){try{for(int i=0;i<3;i++){assertTrue(cache().awaitIdle(10000));drain();}}catch(InterruptedException x){throw new AssertionError(x);}}
  File png(){try{File f=new File(RuntimeEnvironment.getApplication().getFilesDir(),"launcher-wallpaper");Bitmap b=Bitmap.createBitmap(64,128,Bitmap.Config.ARGB_8888);FileOutputStream o=new FileOutputStream(f);b.compress(Bitmap.CompressFormat.PNG,100,o);o.close();return f;}catch(IOException e){throw new AssertionError(e);}}
  void boot(){Context app=RuntimeEnvironment.getApplication();png();app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",false).putString("homeApps","").putBoolean("wallForce",true).putLong("wallVersion",1).commit();
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();settle();}
  AeroDockBackground bg(){return (AeroDockBackground)((View)a.dockRow1.getParent()).getBackground();}
  void draw(){View d=(View)a.dockRow1.getParent();Bitmap b=Bitmap.createBitmap(Math.max(1,d.getWidth()),Math.max(1,d.getHeight()),Bitmap.Config.ARGB_8888);d.draw(new Canvas(b));}

  @Test public void failedKeyIsNeverRetriedOnSameStateRequests() throws Exception {
    failBuilds();Context app=RuntimeEnvironment.getApplication();File f=png();AeroWallpaperCache k=cache();
    k.request(app,"K1",360,640,true,f,null);assertTrue(k.awaitIdle(10000));assertEquals(1,k.attempts.get());assertNull(k.snapshot("K1"));assertEquals(0,k.blurRuns.get());
    failNow.set(false);
    for(int i=0;i<5;i++){k.request(app,"K1",360,640,true,f,null);assertTrue(k.awaitIdle(10000));}
    assertEquals("same failed key, even though it would now succeed: no new attempt",1,k.attempts.get());assertNull(k.snapshot("K1"));
  }
  @Test public void changedKeyAttemptsExactlyOnceMoreAndCanRecover() throws Exception {
    failBuilds();Context app=RuntimeEnvironment.getApplication();File f=png();AeroWallpaperCache k=cache();
    k.request(app,"K1",360,640,true,f,null);assertTrue(k.awaitIdle(10000));failNow.set(false);
    k.request(app,"K2",360,640,true,f,null);assertTrue(k.awaitIdle(10000));drain();
    assertEquals(2,k.attempts.get());assertNotNull("new key builds normally",k.snapshot("K2"));
    k.request(app,"K2",360,640,true,f,null);assertEquals("hit, no attempt",2,k.attempts.get());
  }
  @Test public void failedKeyFailsAgainOnlyOncePerChangeWhenStillFailing() throws Exception {
    failBuilds();Context app=RuntimeEnvironment.getApplication();File f=png();AeroWallpaperCache k=cache();
    for(String key:new String[]{"A","B"}){for(int i=0;i<3;i++){k.request(app,key,360,640,true,f,null);assertTrue(k.awaitIdle(10000));}}
    assertEquals("one attempt per distinct failing key",2,k.attempts.get());
  }
  @Test public void supersededBuildNeverPoisonsItsKey() throws Exception {
    Context app=RuntimeEnvironment.getApplication();File f=png();final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);final AtomicBoolean first=new AtomicBoolean(true);
    AeroWallpaperCache.stepHook=new Runnable(){public void run(){if(first.compareAndSet(true,false)){entered.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){}}}};
    AeroWallpaperCache k=cache();k.request(app,"A",360,640,true,f,null);assertTrue(entered.await(10,TimeUnit.SECONDS));
    k.request(app,"B",360,640,true,f,null);release.countDown();assertTrue(k.awaitIdle(10000));drain();
    assertNull(k.snapshot("A"));assertNotNull(k.snapshot("B"));
    k.request(app,"A",360,640,true,f,null);assertTrue(k.awaitIdle(10000));drain();
    assertNotNull("A was only cancelled, not failed, so it builds now",k.snapshot("A"));assertEquals(3,k.attempts.get());
  }
  @Test public void failedDockKeepsFlatFallbackAndResumeToggleNeverRetry(){
    failBuilds();boot();AeroWallpaperCache k=cache();assertTrue(bg()!=null);int base=k.attempts.get();assertEquals(1,base);
    draw();assertNull("flat fallback, never a stale or null bitmap blit",bg().lastSource);
    failNow.set(false);
    for(int i=0;i<3;i++){c.pause().resume();settle();AeroDockBackground.refreshOn(a);settle();draw();}
    a.select("apps");a.select("home");a.sp.edit().putBoolean("hideDock",true).commit();a.select("home");a.sp.edit().putBoolean("hideDock",false).commit();a.select("home");settle();
    assertEquals("no retry of the same unreadable state",base,k.attempts.get());assertNull(bg().lastSource);
  }
  @Test public void failedDockRetriesOnceOnRealRotationThenDrawsBlur(){
    failBuilds();boot();AeroWallpaperCache k=cache();int base=k.attempts.get();failNow.set(false);
    RuntimeEnvironment.setQualifiers("+land");a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));settle();
    assertEquals("exactly one new attempt for the changed key",base+1,k.attempts.get());assertNotNull(k.snapshot(bg().key()));
    View d=(View)a.dockRow1.getParent();d.measure(View.MeasureSpec.makeMeasureSpec(a.getResources().getDisplayMetrics().widthPixels,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.AT_MOST));d.layout(0,0,d.getMeasuredWidth(),d.getMeasuredHeight());draw();assertNotNull(bg().lastSource);
  }

  CountDownLatch[] blockFirstStep(){final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);final AtomicBoolean first=new AtomicBoolean(true);
    AeroWallpaperCache.stepHook=new Runnable(){public void run(){if(first.compareAndSet(true,false)){entered.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){}}}};
    return new CountDownLatch[]{entered,release};}
  @Test public void cachedKeyHitCancelsObsoleteDifferentBuildAndKeepsBitmap() throws Exception {
    Context app=RuntimeEnvironment.getApplication();File f=png();AeroWallpaperCache k=cache();
    k.request(app,"A",360,640,true,f,null);assertTrue(k.awaitIdle(10000));drain();Bitmap a1=k.snapshot("A");assertNotNull(a1);int blurs=k.blurRuns.get(),att=k.attempts.get();
    CountDownLatch[] l=blockFirstStep();k.request(app,"B",360,640,true,f,null);assertTrue(l[0].await(10,TimeUnit.SECONDS));
    k.request(app,"A",360,640,true,f,null);l[1].countDown();assertTrue(k.awaitIdle(10000));drain();
    assertSame(a1,k.snapshot("A"));assertFalse(a1.isRecycled());assertNull("B never published",k.snapshot("B"));
    assertEquals("B cancelled before any blur",blurs,k.blurRuns.get());assertEquals("only B started, A never rebuilt",att+1,k.attempts.get());
    k.request(app,"A",360,640,true,f,null);assertTrue(k.awaitIdle(10000));assertEquals(att+1,k.attempts.get());
  }
  @Test public void sameBuildingKeyRequestStaysNoOpAndStillPublishes() throws Exception {
    Context app=RuntimeEnvironment.getApplication();File f=png();AeroWallpaperCache k=cache();CountDownLatch[] l=blockFirstStep();
    k.request(app,"B",360,640,true,f,null);assertTrue(l[0].await(10,TimeUnit.SECONDS));k.request(app,"B",360,640,true,f,null);l[1].countDown();assertTrue(k.awaitIdle(10000));drain();
    assertNotNull(k.snapshot("B"));assertEquals(1,k.attempts.get());
  }
  @Test public void failedKeyHitCancelsDifferentBuildAndKeepsFailure() throws Exception {
    failBuilds();Context app=RuntimeEnvironment.getApplication();File f=png();AeroWallpaperCache k=cache();
    k.request(app,"A",360,640,true,f,null);assertTrue(k.awaitIdle(10000));assertEquals(1,k.attempts.get());failNow.set(false);
    CountDownLatch[] l=blockFirstStep();k.request(app,"B",360,640,true,f,null);assertTrue(l[0].await(10,TimeUnit.SECONDS));
    k.request(app,"A",360,640,true,f,null);l[1].countDown();assertTrue(k.awaitIdle(10000));drain();
    assertNull(k.snapshot("B"));assertNull(k.snapshot("A"));assertEquals("A+B started, A not retried",2,k.attempts.get());
    k.request(app,"A",360,640,true,f,null);assertTrue(k.awaitIdle(10000));assertEquals("failure of A not reset by cancelled B",2,k.attempts.get());assertNull(k.snapshot("A"));
  }
  @Test public void rapidReturnToCachedKeyAfterRealDockRotationKeepsDockDrawingBlur() throws Exception {
    boot();AeroWallpaperCache k=cache();String ka=bg().key();assertNotNull(k.snapshot(ka));int att=k.attempts.get();
    CountDownLatch[] l=blockFirstStep();RuntimeEnvironment.setQualifiers("+land");a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));
    assertTrue(l[0].await(10,TimeUnit.SECONDS));
    RuntimeEnvironment.setQualifiers("+port");a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));l[1].countDown();settle();
    assertEquals(ka,bg().key());assertNotNull(k.snapshot(bg().key()));assertEquals("only the landscape attempt ran",att+1,k.attempts.get());
  }
}
