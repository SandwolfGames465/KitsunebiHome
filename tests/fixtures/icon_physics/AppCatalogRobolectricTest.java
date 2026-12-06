package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,shadows=VisibleIconFixture.Defaults.class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@LooperMode(LooperMode.Mode.PAUSED)
public class AppCatalogRobolectricTest {
  Context app; AppCatalog cache; int changes;
  @Before public void before() {
    app=RuntimeEnvironment.getApplication(); changes=0;
    install("z.app","Zulu",Intent.CATEGORY_LAUNCHER);
    install("a.app","Alpha",Intent.CATEGORY_LAUNCHER);
    install("a.app","Alpha",Intent.CATEGORY_LEANBACK_LAUNCHER);
    cache=new AppCatalog(app,()->changes++);
  }
  @After public void after(){cache.close();}
  void install(String pkg,String label,String category) {
    // An explicit visible fixture, not Robolectric LEGACY's unpainted framework default.
    ApplicationInfo ai=new ApplicationInfo(); ai.packageName=pkg;ai.nonLocalizedLabel=label;ai.enabled=true;
    PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager()); pm.installPackage(pi);
    ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.packageName=pkg;ri.activityInfo.name="Main";ri.activityInfo.applicationInfo=ai;
    pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(category),ri);
  }
  void drain() throws Exception {
    for(int n=0;n<4;n++){
      cache.worker.submit(()->{}).get(10,TimeUnit.SECONDS);cache.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);
      Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
  }
  @Test public void repeatedRequestsScanSortAndLoadLabelsOnlyOnce() throws Exception {
    cache.ensure();drain();assertEquals(1,cache.scans);assertEquals(1,changes);
    assertEquals(2,cache.sorted.size());assertEquals("a.app",cache.sorted.get(0).packageName);
    for(int n=0;n<100;n++){cache.ensure();assertEquals("Alpha",cache.label(cache.info("a.app")));}
    drain();assertEquals(1,cache.scans);assertEquals(1,changes);
  }
  @Test public void invalidatedScanCannotPublishItsOldGeneration() throws Exception {
    CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
    cache.worker.execute(()->{blocked.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
    assertTrue(blocked.await(10,TimeUnit.SECONDS));
    cache.ensure();cache.invalidate();cache.invalidate();release.countDown();drain();
    assertEquals(2,cache.scans);assertEquals(1,changes);assertTrue(cache.loaded);
  }
  @Test public void iconsAreAsyncCoalescedAndDrawableInstancesAreNotShared() throws Exception {
    cache.ensure();drain();ApplicationInfo i=cache.info("a.app");
    ImageView first=new ImageView(app),second=new ImageView(app);
    cache.bind(first,i);cache.bind(second,i);assertEquals(1,cache.iconLoads);drain();
    assertNotNull(first.getDrawable());assertNotNull(second.getDrawable());assertNotSame(first.getDrawable(),second.getDrawable());
    assertSame(((BitmapDrawable)first.getDrawable()).getBitmap(),((BitmapDrawable)second.getDrawable()).getBitmap());
    cache.bind(first,i);drain();assertEquals(1,cache.iconLoads);assertTrue(cache.icons.size()<=4*1024*1024);
  }
  @Test public void recycledImageCannotReceiveThePreviousPackagesIcon() throws Exception {
    cache.ensure();drain();ImageView v=new ImageView(app);
    cache.bind(v,cache.info("a.app"));cache.bind(v,cache.info("z.app"));drain();
    assertEquals("z.app",v.getTag());assertNotNull(v.getDrawable());
    assertSame(cache.icons.get(cache.iconKey("z.app",cache.iconSize(v))),((BitmapDrawable)v.getDrawable()).getBitmap());
  }
  @Test public void closePreventsAnyQueuedPublicationOrNewScan() throws Exception {
    cache.ensure();cache.close();Shadows.shadowOf(Looper.getMainLooper()).idle();
    cache.ensure();assertEquals(0,changes);assertTrue(cache.worker.isShutdown());assertEquals(0,cache.icons.size());
  }
  @Test public void orientationOnlyChangesDoNotInvalidateMetadataOrIcons() throws Exception {
    cache.ensure();drain();cache.configurationChanged();cache.ensure();drain();assertEquals(1,cache.scans);
  }
  @Test public void packageMutationRefreshesMetadataOnNextInvalidation() throws Exception {
    cache.ensure();drain();install("b.app","Beta",Intent.CATEGORY_LAUNCHER);
    cache.ensure();drain();assertEquals(2,cache.sorted.size());cache.invalidate();drain();
    assertEquals(3,cache.sorted.size());assertEquals("b.app",cache.sorted.get(1).packageName);assertEquals(2,changes);
  }
}
