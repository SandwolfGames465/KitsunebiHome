package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(shadows=LauncherReturnRobolectricTest.Storage.class,sdk={21,30},manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@LooperMode(LooperMode.Mode.PAUSED)
public class AppCacheActivityRobolectricTest {
  MainActivity a;ActivityController<MainActivity> controller;
  @Before public void before() throws Exception {
    Context app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",false).putBoolean("dataHidden",true).putString("homeApps","cache.one").putString("dock","cache.two").commit();
    for(String pkg:new String[]{"cache.one","cache.two"}){
      ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.nonLocalizedLabel=pkg;
      PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;
      ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();drain();
  }
  void drain() throws Exception {for(int n=0;n<5;n++){a.catalog().worker.submit(()->{}).get(10,TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}}
  @After public void after(){if(a!=null){a.h.removeCallbacksAndMessages(null);controller.pause().stop().destroy();}}
  @Test public void tabChangesUseSnapshotWithoutRescans() throws Exception {
    int count=a.catalog().scans;assertEquals(2,a.allApps.size());
    for(int n=0;n<8;n++){a.select("apps");a.select("home");a.loadApps();}drain();assertEquals(count,a.catalog().scans);
  }
  @Test public void cellRebindRetainsTreeButChangesClickAndLabel() throws Exception {
    View first=a.cell(a.catalog().info("cache.one"),0);View image=((ViewGroup)first).getChildAt(0);
    View next=a.bindCell(first,a.catalog().info("cache.two"),0,false);
    assertSame(first,next);assertSame(image,((ViewGroup)next).getChildAt(0));assertEquals("cache.two",image.getTag());
    assertEquals("cache.two",((TextView)((ViewGroup)next).getChildAt(1)).getText().toString());
  }
  @Test public void refreshingHomeMetadataKeepsPageAndWidgetHeader() throws Exception {
    a.select("home");PageRecord page=a.page;View header=((HomeFavoritesGrid)page.favGrid).header;
    a.catalog().invalidate();drain();assertSame(page,a.page);assertSame(header,((HomeFavoritesGrid)a.page.favGrid).header);
  }
  @Test public void packageChangesInvalidateButReplacingRemovalDoesNot() throws Exception {
    int count=a.catalog().scans;
    a.onPackageRemoved(new Intent(Intent.ACTION_PACKAGE_REMOVED).putExtra(Intent.EXTRA_REPLACING,true));drain();assertEquals(count,a.catalog().scans);
    a.onPackageRemoved(new Intent(Intent.ACTION_PACKAGE_CHANGED));drain();assertEquals(count+1,a.catalog().scans);
  }
  @Test public void iconLayoutBindingDoesNotSerializePreferencesPerCellAndInvalidates() throws Exception {
    final SharedPreferences real=a.sp;final int[] snapshots={0};
    a.sp=(SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),new Class[]{SharedPreferences.class},(proxy,method,args)->{
      if(method.getName().equals("getAll"))snapshots[0]++;
      return method.invoke(real,args);
    });
    IconLayout.State first=a.icons().layout();
    for(int n=0;n<200;n++)assertSame(first,a.icons().layout());
    assertEquals("cell binding must not repeatedly serialize preferences",0,snapshots[0]);
    a.sp.edit().putString("homeApps","cache.two").commit();
    IconLayout.State next=a.icons().layout();assertNotSame(first,next);assertEquals("cache.two",next.row(IconLayout.HOME).get(0).key);
    a.loadApps();assertNotSame(next,a.icons().layout());
    a.sp=real;assertNotSame(next,a.icons().layout());
  }

}
