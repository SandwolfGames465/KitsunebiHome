package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import androidx.recyclerview.widget.RecyclerView;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Actual production Activity, scrolling, tab clicks, pager gestures and dock key dispatch. */
@RunWith(RobolectricTestRunner.class)
@Config(shadows=LauncherReturnRobolectricTest.Storage.class,sdk={21,30},manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@LooperMode(LooperMode.Mode.PAUSED)
public class PerformanceInteractionActivityRobolectricTest {
  MainActivity a;ActivityController<MainActivity> controller;PerformanceReport p;
  @Before public void before() throws Exception {
    Context app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
    app.getSharedPreferences("performance_report",0).edit().clear().commit();
    Field singleton=PerformanceReport.class.getDeclaredField("instance");singleton.setAccessible(true);java.lang.reflect.Constructor<PerformanceReport> ctor=PerformanceReport.class.getDeclaredConstructor(Context.class,boolean.class);
    ctor.setAccessible(true);p=ctor.newInstance(app,true);singleton.set(null,p);
    Shadows.shadowOf((PowerManager)app.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
    ShadowChoreographer.setPaused(true);
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
    PlaybackPresence.active=false;GlobalOsd.dismiss();OsdDialog.dismissAll();
    StringBuilder pins=new StringBuilder();
    for(int n=0;n<80;n++){
      String pkg="coverage.app"+n;if(n>0)pins.append(',');pins.append(pkg);
      ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.nonLocalizedLabel=pkg;
      PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;
      ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",false).putBoolean("dataHidden",true)
      .putString("homeApps",pins.toString()).putString("dock","coverage.app0,coverage.app1,coverage.app2").commit();
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();advance(32);controller.windowFocusChanged(true);
    // There is no system WindowManager in this fixture to deliver app visibility.
    // Deliver that real ViewRoot callback rather than weakening recorder eligibility.
    Object viewRoot=org.robolectric.util.ReflectionHelpers.callInstanceMethod(a.root,"getViewRootImpl");
    org.robolectric.util.ReflectionHelpers.callInstanceMethod(viewRoot,"handleAppVisibility",
      org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class,true));
    for(int n=0;n<5;n++){a.catalog().worker.submit(()->{}).get(10,TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    layout();assertEquals("fixture window must actually be visible",View.VISIBLE,a.root.getWindowVisibility());p=PerformanceReport.get(a);p.start();
  }
  void advance(int ms){for(int left=ms;left>0;){int step=Math.min(16,left);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step));left-=step;}}
  void layout(){View decor=a.getWindow().getDecorView();int w=a.getResources().getDisplayMetrics().widthPixels,h=a.getResources().getDisplayMetrics().heightPixels;decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);advance(40);}
  RecyclerView grid(View v){if(v instanceof RecyclerView)return (RecyclerView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){RecyclerView rv=grid(g.getChildAt(n));if(rv!=null)return rv;}}return null;}
  Object field(String name)throws Exception{Field f=PerformanceReport.class.getDeclaredField(name);f.setAccessible(true);return f.get(p);}
  String result(int kind)throws Exception{return ((PerformanceIntervals[])field("stats"))[kind].report("coverage");}
  void sampled(int kind)throws Exception{
    View v=(View)field("surface");
    String state="enabled="+p.enabled()+" scenario="+field("scenario")+" posted="+field("posted")+" now="+SystemClock.uptimeMillis()+" activeUntil="+field("activeUntil")
      +" root="+a.root.isShown()+" attached="+a.root.isAttachedToWindow()+" window="+a.root.getWindowVisibility()+" surface="+v
      +" pulses="+java.util.Arrays.toString((long[])field("interactionPulses"))+" osd="+OsdDialog.visible()+" playback="+PlaybackPresence.active;
    assertNotNull(state,field("stats"));assertFalse(state+"\n"+result(kind),result(kind).contains("N=0 "));
  }
  void touch(int action,float x,float y,long down){MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);a.dispatchTouchEvent(e);e.recycle();}
  @After public void after()throws Exception{
    if(p!=null){p.finish(false,null);((java.util.concurrent.ExecutorService)field("worker")).submit(()->{}).get(10,TimeUnit.SECONDS);advance(1);}
    if(a!=null){a.h.removeCallbacksAndMessages(null);controller.pause().stop().destroy();}
  }
  @Test public void homeAndAppsIdleStateScrollByGetIntervalsAndStopAfterTail()throws Exception{
    for(int kind:new int[]{PerformanceReport.HOME,PerformanceReport.APPS}){
      a.select(kind==PerformanceReport.HOME?"home":"apps");layout();p.stopLauncher();
      RecyclerView rv=kind==PerformanceReport.HOME?a.page.favGrid.rv:grid(a.page.view);
      assertEquals(RecyclerView.SCROLL_STATE_IDLE,rv.getScrollState());assertTrue(rv.canScrollVertically(1));
      rv.scrollBy(0,90);assertEquals(kind,((Integer)field("scenario")).intValue());advance(70);sampled(kind);
      advance(200);String end=result(kind);assertFalse((Boolean)field("posted"));advance(300);assertEquals(end,result(kind));
    }
  }
  @Test public void actualVerticalTouchDispatchRecordsBothGridKinds()throws Exception{
    for(int kind:new int[]{PerformanceReport.HOME,PerformanceReport.APPS}){
      a.select(kind==PerformanceReport.HOME?"home":"apps");layout();p.stopLauncher();
      RecyclerView rv=kind==PerformanceReport.HOME?a.page.favGrid.rv:grid(a.page.view);
      int[] xy=new int[2];rv.getLocationInWindow(xy);float x=xy[0]+rv.getWidth()/2f,y=xy[1]+rv.getHeight()*0.8f;
      long down=SystemClock.uptimeMillis();touch(MotionEvent.ACTION_DOWN,x,y,down);advance(20);
      touch(MotionEvent.ACTION_MOVE,x,y-40,down);advance(20);touch(MotionEvent.ACTION_MOVE,x,y-130,down);advance(20);
      touch(MotionEvent.ACTION_UP,x,y-130,down);advance(70);sampled(kind);
    }
  }
  @Test public void tabButtonClickAndPagerGestureRecordPaging()throws Exception{
    View tab=null;for(int n=0;n<a.tabRow.getChildCount();n++)if("apps".equals(a.tabRow.getChildAt(n).getTag()))tab=a.tabRow.getChildAt(n);
    assertNotNull(tab);tab.performClick();advance(70);assertEquals("apps",a.cur);sampled(PerformanceReport.PAGING);
    p.stopLauncher();a.select("home");layout();p.stopLauncher();
    int[] xy=new int[2];a.pager.getLocationInWindow(xy);float x=xy[0]+a.pager.getWidth()*0.75f,y=xy[1]+a.pager.getHeight()*0.5f;
    long down=SystemClock.uptimeMillis();touch(MotionEvent.ACTION_DOWN,x,y,down);advance(20);
    touch(MotionEvent.ACTION_MOVE,x-80,y,down);advance(20);touch(MotionEvent.ACTION_MOVE,x-300,y,down);advance(40);
    assertEquals(PerformanceReport.PAGING,((Integer)field("scenario")).intValue());sampled(PerformanceReport.PAGING);
    touch(MotionEvent.ACTION_CANCEL,x-300,y,down);advance(250);
  }
  @Test public void dockRemoteOpenCloseAndDragRevealUseVisibleOwners()throws Exception{
    // Landscape uses the full-height side dock: it has no open/close drawer, so only the drag reveal owner is sampled.
    assertTrue(a.page.dockVertical);
    advance(250);assertFalse((Boolean)field("posted"));
    for(IconSurface s:a.page.iconSurfaces)if(s instanceof IconDock){((IconDock)s).reveal();advance(60);assertSame(s.root(),field("surface"));sampled(PerformanceReport.DOCK);}
  }
  @Test @Config(qualifiers="w360dp-h640dp-port-mdpi") public void portraitDockRemoteOpenCloseUseVisibleOwners()throws Exception{
    assertFalse("portrait keeps the bottom dock",a.page.dockVertical);
    a.select("home");layout();
    View first=a.page.dockRow1.getChildAt(0);first.requestFocus();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN));
    assertTrue(a.page.dockOpen);advance(100);sampled(PerformanceReport.DOCK);advance(160);
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_UP));
    assertFalse(a.page.dockOpen);advance(60);assertSame(a.page.view,field("surface"));sampled(PerformanceReport.DOCK);
  }
}
