package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="sw360dp-w360dp-h640dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class IconGridColumnsRobolectricTest {
  MainActivity a; ActivityController<MainActivity> c;
  void start(boolean withApps){
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",false).putString("homeApps",withApps?"x.app0,x.app1,x.app2":"").commit();
    if(withApps){
      ShadowPackageManager sp=Shadows.shadowOf(app.getPackageManager());
      for(int i=0;i<20;i++){
        String pkg="x.app"+i;ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.name="A"+i;ai.flags=0;
        if(i>=10)ai.category=ApplicationInfo.CATEGORY_GAME;
        PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;sp.installPackage(pi);
        ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.packageName=pkg;ri.activityInfo.name="M";ri.activityInfo.applicationInfo=ai;ri.activityInfo.labelRes=0;ri.activityInfo.nonLocalizedLabel="App"+i;
        sp.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
      }
    }
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();Shadows.shadowOf(Looper.getMainLooper()).idle();
  }
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  /** Returns the column counts of every icon grid found in the view tree. */
  static void cols(View v,java.util.List<Integer> out){
    if(v instanceof GridView)try{java.lang.reflect.Field f=GridView.class.getDeclaredField("mRequestedNumColumns");f.setAccessible(true);out.add(f.getInt(v));}catch(Exception e){throw new AssertionError(e);}
    if(v instanceof RecyclerView){RecyclerView.LayoutManager m=((RecyclerView)v).getLayoutManager();if(m instanceof GridLayoutManager)out.add(((GridLayoutManager)m).getSpanCount());}
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)cols(g.getChildAt(i),out);}
  }
  void currentGrid(int want,boolean required){
    java.util.List<Integer> found=new java.util.ArrayList<Integer>();cols(a.page.view,found);
    if(required)assertFalse(a.cur+" grid missing",found.isEmpty());
    for(int n:found)assertEquals(a.cur+" columns",want,n);
  }
  void dock(int want){
    assertEquals(want,a.dockCols());assertNotNull(a.dockRow1);assertNotNull(a.dockRow2);
    assertEquals(a.land?1:want,a.dockRow1.getColumnCount());assertEquals(a.land?1:want,a.dockRow2.getColumnCount());
    assertEquals(want,a.dockRow1.getChildCount());assertEquals(want,a.dockRow2.getChildCount());
  }
  void pages(int want,boolean withApps){
    assertEquals(want,a.homeAppsCols());
    a.select("home");currentGrid(want,withApps);
    if(withApps)assertNotNull(a.favGrid);
    dock(a.sp.getInt("dockCols",5));
    a.select("apps");currentGrid(want,true);
    if(withApps)assertTrue(((ViewGroup)a.page.view).getChildAt(((ViewGroup)a.page.view).getChildCount()-1) instanceof RecyclerView);
    // Games uses four portrait phone columns but retains its legacy landscape and natural row layout.
    a.select("games");currentGrid(a.land?8:4,true);assertEquals(a.land?8:5,a.cols());
    a.select("home");dock(a.sp.getInt("dockCols",5));
  }
  void check(int want,boolean withApps){start(withApps);pages(want,withApps);}
  void change(String qualifiers){
    View oldRoot=a.root;
    RuntimeEnvironment.setQualifiers(qualifiers);
    // Config.NONE has no manifest configChanges. Call the real callback after resources change.
    a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));
    assertNotSame("configuration callback rebuilds",oldRoot,a.root);
  }
  @Test @Config(qualifiers="sw319dp-w319dp-h640dp-port-mdpi") public void below320PortraitFour(){check(4,true);}
  @Test @Config(qualifiers="sw319dp-w960dp-h319dp-land-mdpi") public void below320LandscapeKeepsEight(){check(8,true);}
  @Test @Config(qualifiers="sw320dp-w320dp-h640dp-port-mdpi") public void at320PortraitFour(){check(4,true);}
  @Test @Config(qualifiers="sw320dp-w960dp-h320dp-land-mdpi") public void at320LandscapeSeven(){check(7,true);}
  @Test @Config(qualifiers="sw383dp-w383dp-h640dp-port-mdpi") public void at383PortraitFour(){check(4,true);}
  @Test @Config(qualifiers="sw383dp-w960dp-h383dp-land-mdpi") public void at383LandscapeSeven(){check(7,true);}
  @Test @Config(qualifiers="sw384dp-w384dp-h640dp-port-mdpi") public void at384PortraitFour(){check(4,true);}
  @Test @Config(qualifiers="sw384dp-w960dp-h384dp-land-mdpi") public void at384LandscapeEight(){check(8,true);}
  @Test public void emptyPortraitAppsFallbackFour(){check(4,false);}
  @Test @Config(qualifiers="sw320dp-w960dp-h320dp-land-mdpi") public void emptyLandscapeAppsFallbackSeven(){check(7,false);}
  @Test @Config(qualifiers="sw384dp-w384dp-h640dp-port-mdpi") public void emptyWideClassPortraitFour(){check(4,false);}
  @Test @Config(qualifiers="sw384dp-w960dp-h384dp-land-mdpi") public void emptyWideClassLandscapeEight(){check(8,false);}
  @Test @Config(qualifiers="sw800dp-w1280dp-h800dp-land-mdpi") public void wideTabletStillEight(){check(8,true);}
  @Test @Config(qualifiers="sw320dp-w320dp-h640dp-port-mdpi") public void rotateSmallClassBothWays(){
    start(true);pages(4,true);
    change("sw320dp-w960dp-h320dp-land-mdpi");pages(7,true);
    change("sw320dp-w320dp-h960dp-port-mdpi");pages(4,true);
  }
  @Test @Config(qualifiers="sw384dp-w960dp-h384dp-land-mdpi") public void rotateLargeClassBothWays(){
    start(true);pages(8,true);
    change("sw384dp-w384dp-h960dp-port-mdpi");pages(4,true);
    change("sw384dp-w960dp-h384dp-land-mdpi");pages(8,true);
  }
  @Test @Config(qualifiers="sw320dp-w960dp-h320dp-land-mdpi") public void wideWindowDoesNotPromoteSmallestWidthClass(){
    start(true);pages(7,true);
    change("sw320dp-w1280dp-h800dp-land-mdpi");pages(7,true);
    assertEquals(1280,a.getResources().getConfiguration().screenWidthDp);
    assertEquals(320,a.getResources().getConfiguration().smallestScreenWidthDp);
  }
  @Test @Config(qualifiers="sw383dp-w960dp-h383dp-land-mdpi") public void landscapeResizeRecomputesClassBothWays(){
    start(true);pages(7,true);
    change("sw384dp-w960dp-h384dp-land-mdpi");pages(8,true);
    change("sw383dp-w960dp-h383dp-land-mdpi");pages(7,true);
    change("sw319dp-w960dp-h319dp-land-mdpi");pages(8,true);
    change("sw320dp-w960dp-h320dp-land-mdpi");pages(7,true);
  }
  @Test @Config(qualifiers="sw383dp-w383dp-h900dp-port-mdpi") public void portraitResizeRecomputesClassBothWays(){
    start(true);pages(4,true);
    change("sw384dp-w384dp-h900dp-port-mdpi");pages(4,true);
    change("sw383dp-w383dp-h900dp-port-mdpi");pages(4,true);
    change("sw319dp-w319dp-h900dp-port-mdpi");pages(4,true);
    change("sw320dp-w320dp-h900dp-port-mdpi");pages(4,true);
  }
  @Test public void everyDockSettingSurvivesRotationAndResize(){
    start(true);
    for(int n=3;n<=8;n++){
      a.sp.edit().putInt("dockCols",n).commit();
      change("sw320dp-w320dp-h960dp-port-mdpi");pages(4,true);dock(n);
      change("sw320dp-w960dp-h320dp-land-mdpi");pages(7,true);dock(n);
      change("sw384dp-w960dp-h384dp-land-mdpi");pages(8,true);dock(n);
      change("sw384dp-w384dp-h960dp-port-mdpi");pages(4,true);dock(n);
      assertEquals(n,a.sp.getInt("dockCols",0));
    }
  }
  @Test public void hiddenDockRemainsHiddenAfterRotation(){
    start(true);a.sp.edit().putBoolean("hideDock",true).putInt("dockCols",6).commit();
    change("sw320dp-w960dp-h320dp-land-mdpi");assertEquals(7,a.homeAppsCols());
    assertNull(a.dockRow1);assertNull(a.dockRow2);
    change("sw384dp-w384dp-h960dp-port-mdpi");assertEquals(4,a.homeAppsCols());
    assertNull(a.dockRow1);assertNull(a.dockRow2);assertEquals(6,a.dockCols());
  }
  @Test public void dpadMovesByResponsiveColumnCount(){
    start(true);
    for(String q:new String[]{"sw320dp-w320dp-h960dp-port-mdpi","sw320dp-w960dp-h320dp-land-mdpi","sw384dp-w384dp-h960dp-port-mdpi","sw384dp-w960dp-h384dp-land-mdpi"}){
      change(q);int n=a.homeAppsCols();
      assertEquals(n,FocusPolicy.move(0,20,n,FocusPolicy.DOWN));
      assertEquals(0,FocusPolicy.move(n,20,n,FocusPolicy.UP));
      assertEquals(1,FocusPolicy.move(0,20,n,FocusPolicy.RIGHT));
    }
  }
}
