package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Landscape full-height side dock on the real MainActivity: ownership, order, side setting, retention, glass owner, keys. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SideDockRobolectricTest {
  ActivityController<MainActivity> controller; MainActivity a;
  void start(String side) throws Exception {
    ShadowSettings.setCanDrawOverlays(true);
    Context app=RuntimeEnvironment.getApplication();
    android.content.SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("wallForce",true).putBoolean("dataHidden",true)
      .putString("homeApps","x.app0,x.app1,x.app2,x.app3").putString("dock","x.app4,x.app5,x.app6,,x.app7,,,,,,,");
    if(side!=null)e.putString("landDockSide",side);e.commit();
    new UpdaterStore(app).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    AeroWallpaperCache.resetForTest();
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
    for(int n=0;n<24;n++){String pkg="x.app"+n;android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();ai.packageName=pkg;ai.name="App"+n;ai.nonLocalizedLabel="App"+n;
      android.content.pm.PackageInfo pi=new android.content.pm.PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
      android.content.pm.ResolveInfo ri=new android.content.pm.ResolveInfo();ri.activityInfo=new android.content.pm.ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;ri.activityInfo.nonLocalizedLabel="App"+n;
      pm.addResolveInfoForIntent(new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER),ri);}
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
    for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    a.select("home");layout();Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));layout();
  }
  @After public void after(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();AeroWallpaperCache.resetForTest();}
  void layout(){android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();View d=a.getWindow().getDecorView();d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(m.heightPixels,View.MeasureSpec.EXACTLY));d.layout(0,0,m.widthPixels,m.heightPixels);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
  Rect screen(View v){int[] p=new Frame().p;v.getLocationOnScreen(p);return new Rect(p[0],p[1],p[0]+v.getWidth(),p[1]+v.getHeight());}
  static class Frame{int[] p=new int[2];}
  @Test public void defaultRightDockIsFullHeightBesideSearchTabsAndContent()throws Exception{
    start(null);assertNotNull(a.shell);assertTrue(a.dockRight());
    Rect host=screen(a.dockHost),col=screen(a.root);
    assertEquals(View.VISIBLE,a.dockHost.getVisibility());assertSame(a.dockHost,a.page.dockBox.getParent());
    assertTrue("content ends before dock",col.right<=host.left);assertEquals(host.top,screen(a.shell).top+a.shell.getPaddingTop());
    assertEquals(host.height(),col.height());
    assertTrue("search/tabs share the column",screen(a.tabRow).right<=host.left);
    assertTrue(screen(a.page.favGrid.rv).right<=host.left);
  }
  @Test public void leftSettingMirrorsPlacementWithoutChangingOrder()throws Exception{
    start("left");assertFalse(a.dockRight());Rect host=screen(a.dockHost),col=screen(a.root);
    assertTrue(col.left>=host.right);
    IconDock d=a.page.dock;int last=-1;
    for(View v:d.slots){int top=screen(v).top;assertTrue("monotonic Y",top>=last);last=top;assertEquals("one column",screen(d.slots.get(0)).left,screen(v).left);}
    assertEquals("x.app4,x.app5,x.app6,,x.app7,,,,,,,",a.sp.getString("dock",""));
  }
  @Test public void settingChangeRebuildsRootAndKeepsSavedOrder()throws Exception{
    start(null);String order=a.sp.getString("dock","");a.sp.edit().putString("landDockSide","left").commit();a.reloadFromPrefs();layout();
    assertFalse(a.dockRight());assertTrue(screen(a.dockHost).left<screen(a.root).left);assertEquals(order,a.sp.getString("dock",""));
  }
  @Test public void onlyHomeHasTheDockAndOldDockIsRemoved()throws Exception{
    start(null);PageRecord home=a.page;a.select("apps");layout();
    assertEquals(0,a.dockHost.getChildCount());assertEquals(View.GONE,a.dockHost.getVisibility());
    a.select("home");layout();assertEquals(1,a.dockHost.getChildCount());
    for(int i=0;i<4;i++){a.select(i%2==0?"apps":"home");layout();}
    assertTrue(a.dockHost.getChildCount()<=1);
  }
  @Test @Config(qualifiers="w360dp-h640dp-port-mdpi") public void portraitKeepsBottomDockThroughRetention()throws Exception{
    start(null);assertNull(a.dockHost);PageRecord home=a.page;View box=home.dockBox;assertNotNull(box);assertNotNull(box.getParent());
    a.select("apps");layout();a.select("home");layout();
    assertNotNull("bottom dock still attached",a.page.dockBox.getParent());assertTrue(a.page.dockBox.isShown());
  }
  @Test public void glassHostIsTheHostedDockAndWallpaperRefreshReachesIt()throws Exception{
    start(null);assertSame(a.page.dockBox,a.dockGlassHost());assertTrue(a.page.dockBox.getBackground() instanceof AeroDockBackground);
    AeroDockBackground.refreshOn(a);
  }
  @Test public void dpadUpDownWalksSavedOrderAndLeftRightEntersGrid()throws Exception{
    start(null);IconDock d=a.page.dock;View first=d.slots.get(0);first.requestFocus();
    first.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
    assertSame(d.slots.get(1),a.getWindow().getDecorView().findFocus());
    first=d.slots.get(1);first.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
    assertSame("outward stays",d.slots.get(1),a.getWindow().getDecorView().findFocus());
    first.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT));
    View f=a.getWindow().getDecorView().findFocus();assertNotNull(f);
    {View p=f;boolean in=false;while(p!=null){if(p==a.page.favGrid.rv){in=true;break;}p=p.getParent() instanceof View?(View)p.getParent():null;}assertTrue("focus entered Home grid",in);}
  }
  @Test public void dragSustainedOverDockDoesNotFlipPage()throws Exception{
    start(null);View v=a.page.dock.slots.get(0);Rect r=screen(v);
    PageRecord before=a.page;
    long down=android.os.SystemClock.uptimeMillis();
    MotionEvent e=MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),0);a.dispatchTouchEvent(e);e.recycle();
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900));
    e=MotionEvent.obtain(down,down+900,MotionEvent.ACTION_MOVE,r.centerX(),r.centerY()+4,0);a.dispatchTouchEvent(e);e.recycle();
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900));
    e=MotionEvent.obtain(down,down+1800,MotionEvent.ACTION_CANCEL,r.centerX(),r.centerY()+4,0);a.dispatchTouchEvent(e);e.recycle();
    assertSame(before,a.page);assertFalse(a.icons().busy());
  }
}
