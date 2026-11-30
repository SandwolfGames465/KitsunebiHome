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

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class IconGridColumnsRobolectricTest {
  static int rv;
  MainActivity a; ActivityController<MainActivity> c;
  void start(boolean withApps){
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",true).putString("homeApps",withApps?"x.app0,x.app1,x.app2":"").commit();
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
    if(v instanceof RecyclerView){rv++;RecyclerView.LayoutManager m=((RecyclerView)v).getLayoutManager();if(m instanceof GridLayoutManager)out.add(((GridLayoutManager)m).getSpanCount());}
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)cols(g.getChildAt(i),out);}
  }
  java.util.List<Integer> page(View v){java.util.List<Integer> o=new java.util.ArrayList<Integer>();cols(v,o);return o;}
  void check(int want,boolean withApps){
    start(withApps);assertEquals(want,a.cols());
    java.util.List<Integer> h=page(a.homePage()),p=page(a.appsPage(false)),g=page(a.appsPage(true));
    if(withApps)assertFalse(h.isEmpty());assertFalse(p.isEmpty());assertFalse(g.isEmpty());
    if(withApps){assertTrue(rv>=2);}
    for(int n:h)assertEquals(want,n);for(int n:p)assertEquals(want,n);for(int n:g)assertEquals(want,n);
  }
  @Test public void portraitFiveEmpty(){check(5,false);}
  @Test public void portraitFiveWithApps(){check(5,true);}
  @Test @Config(qualifiers="w960dp-h540dp-land-xhdpi") public void landscapeEightEmpty(){check(8,false);}
  @Test @Config(qualifiers="w960dp-h540dp-land-xhdpi") public void landscapeEightWithApps(){check(8,true);}
  @Test @Config(qualifiers="w1280dp-h800dp-land-mdpi") public void wideTabletStillEight(){check(8,true);}
  @Test public void dpadMovesByColumnCountPortrait(){
    assertEquals(5,FocusPolicy.move(0,20,5,FocusPolicy.DOWN));assertEquals(0,FocusPolicy.move(5,20,5,FocusPolicy.UP));assertEquals(1,FocusPolicy.move(0,20,5,FocusPolicy.RIGHT));
  }
  @Test public void dpadMovesByColumnCountLandscape(){
    assertEquals(8,FocusPolicy.move(0,20,8,FocusPolicy.DOWN));assertEquals(0,FocusPolicy.move(8,20,8,FocusPolicy.UP));
  }
}
