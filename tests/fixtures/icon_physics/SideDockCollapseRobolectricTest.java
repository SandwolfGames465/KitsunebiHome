package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.GridLayout;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import androidx.recyclerview.widget.RecyclerView;

/** Landscape full-height side dock on the real MainActivity: ownership, order, side setting, retention, glass owner, keys. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SideDockCollapseRobolectricTest {
  @Implements(android.app.WallpaperManager.class) public static class ReadableWallpaper extends ShadowWallpaperManager { @Implementation protected android.graphics.drawable.Drawable getDrawable(){return new android.graphics.drawable.ColorDrawable(0xff206090);} }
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
    for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    a.select("home");layout();Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));layout();
  }
  @Before public void resetFont(){RuntimeEnvironment.setFontScale(1f);}
  @After public void after(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();AeroWallpaperCache.resetForTest();}
  void layout(){android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();View d=a.getWindow().getDecorView();d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(m.heightPixels,View.MeasureSpec.EXACTLY));d.layout(0,0,m.widthPixels,m.heightPixels);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
  Rect screen(View v){int[] p=new Frame().p;v.getLocationOnScreen(p);return new Rect(p[0],p[1],p[0]+v.getWidth(),p[1]+v.getHeight());}
  static class Frame{int[] p=new int[2];}

  void advance(long ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
  void key(int k){a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,k));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,k));layout();}
  void open(){a.setDock(true);assertEquals(220,a.page.dockAnimator.getDuration());advance(250);layout();}
  void close(){a.setDock(false);advance(250);layout();}
  int outward(){return a.dockRight()?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT;}
  int inward(){return a.dockRight()?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT;}
  void touch(int action,float x,float y,long down){MotionEvent e=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,x,y,0);a.dispatchTouchEvent(e);e.recycle();}
  void swipe(float dx,float dy,int release){Rect b=screen(a.page.dockBox);float x=b.centerX(),y=b.bottom-a.dp(8);long t=android.os.SystemClock.uptimeMillis();
    touch(MotionEvent.ACTION_DOWN,x,y,t);touch(MotionEvent.ACTION_MOVE,x+dx,y+dy,t);touch(release,x+dx,y+dy,t);advance(250);layout();}
  void closed(){assertFalse(a.page.dockOpen);assertFalse(a.dockOpen);assertEquals(View.GONE,a.page.dockRow2.getVisibility());assertEquals(a.dockWidth()/2,a.dockHost.getWidth());
    Rect box=screen(a.dockHost),first=screen(a.page.dockRow1);assertEquals(box.left,first.left);assertEquals(box.right,first.right);assertTrue(a.page.dockRow1.isShown());
    for(int i=a.page.dock.columns;i<a.page.dock.slots.size();i++){View v=a.page.dock.slots.get(i);assertFalse(v.isShown());assertFalse("hidden slot cannot take focus",v.requestFocus());}
  }
  void expanded(){assertTrue(a.page.dockOpen);assertTrue(a.dockOpen);assertEquals(View.VISIBLE,a.page.dockRow2.getVisibility());assertEquals(a.dockWidth(),a.dockHost.getWidth());
    assertNull(a.page.dockScroll);Rect host=screen(a.dockHost);
    for(int i=0;i<a.page.dock.columns;i++){Rect first=screen(a.page.dock.slots.get(i)),second=screen(a.page.dock.slots.get(i+a.page.dock.columns));
      assertEquals(first.top,second.top);assertEquals(first.bottom,second.bottom);assertTrue(host.contains(first));assertTrue(host.contains(second));
      assertTrue(a.dockRight()?first.right==second.left:second.right==first.left);}
  }
  void side(String side)throws Exception{if(controller!=null){controller.pause().stop().destroy();controller=null;}start(side);}
  @Test public void freshClosedAndBothMirroredKeysPairAndEscapeToGrid()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);closed();IconDock d=a.page.dock;View one=d.slots.get(1),two=d.slots.get(1+d.columns);one.requestFocus();
      key(outward());assertTrue(a.page.dockOpen);assertTrue("paired second immediately focused",two.hasFocus());advance(250);layout();expanded();assertTrue(two.hasFocus());
      key(inward());assertFalse(a.page.dockOpen);assertTrue(one.hasFocus());advance(250);layout();closed();assertTrue(one.hasFocus());
      key(inward());assertFalse("first inward exits dock",one.hasFocus());closed();}
  }
  @Test public void mirroredSwipeThresholdsVerticalIgnoredAndCancelMatchesPortrait()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);float sign=a.dockRight()?-1:1;closed();
      swipe(sign*a.dp(20),0,MotionEvent.ACTION_UP);closed();
      swipe(0,-a.dp(60),MotionEvent.ACTION_UP);closed();
      swipe(sign*a.dp(21),0,MotionEvent.ACTION_UP);expanded();
      swipe(-sign*a.dp(21),0,MotionEvent.ACTION_UP);closed();
      swipe(sign*a.dp(21),0,MotionEvent.ACTION_CANCEL);expanded();
      swipe(-sign*a.dp(21),0,MotionEvent.ACTION_CANCEL);closed();
    }
  }
  @Test public void interceptionFourteenAndHorizontalAxisAreExact()throws Exception{
    start(null);MainActivity.DockBox box=(MainActivity.DockBox)a.page.dockBox;long t=android.os.SystemClock.uptimeMillis();
    for(int[] m:new int[][]{{a.dp(14),0},{0,a.dp(60)},{a.dp(15),0}}){
      MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,10,10,0),move=MotionEvent.obtain(t,t,MotionEvent.ACTION_MOVE,10+m[0],10+m[1],0);
      assertFalse(box.onInterceptTouchEvent(down));assertEquals(m[0]>a.dp(14),box.onInterceptTouchEvent(move));down.recycle();move.recycle();}
  }
  @Test public void backClosesAndRepairsPairedFocusWithoutRebuildingOrExiting()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);PageRecord r=a.page;open();View first=r.dock.slots.get(2),second=r.dock.slots.get(2+r.dock.columns);assertTrue(second.requestFocus());
      key(KeyEvent.KEYCODE_BACK);assertSame(r,a.page);assertFalse(a.page.dockOpen);assertTrue(first.hasFocus());advance(250);layout();closed();assertFalse(a.isFinishing());}
  }
  @Test public void openSurvivesTimeoutOutsideTapFocusLossAndRetainedHomeButNotFreshBuild()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);open();PageRecord home=a.page;View grid=a.gridNear(home,home.dock.slots.get(0));assertNotNull(grid);grid.requestFocus();advance(60000);layout();expanded();
      Rect r=screen(grid);long t=android.os.SystemClock.uptimeMillis();touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),t);touch(MotionEvent.ACTION_UP,r.centerX(),r.centerY(),t);layout();expanded();
      a.select("apps");layout();assertEquals(View.GONE,a.dockHost.getVisibility());a.select("home");layout();assertSame(home,a.page);expanded();
      a.sp.edit().putInt("dockCols",6).commit();a.reloadFromPrefs();layout();assertNotSame(home,a.page);closed();}
  }
  @Test public void retainedMidAnimationCompletesWithoutTouchingAnotherPageHost()throws Exception{
    start(null);PageRecord home=a.page;a.setDock(true);advance(50);a.select("apps");layout();assertNull(home.dockAnimator);assertEquals(View.GONE,a.dockHost.getVisibility());
    a.select("home");layout();assertSame(home,a.page);expanded();close();a.select("apps");a.select("home");layout();closed();
  }
  @Test public void oppositeCommandMidAnimationAndRebuildCannotReviveOldDock()throws Exception{
    start(null);PageRecord old=a.page;a.setDock(true);advance(60);layout();a.setDock(false);advance(250);layout();closed();
    a.setDock(true);advance(60);a.sp.edit().putInt("dockCols",6).commit();a.reloadFromPrefs();layout();advance(300);layout();assertTrue(old.destroyed);closed();
  }
  @Test public void remoteRearrangeOpensThenBackCancelsBeforeCollapseAndDropStaysOpen()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);String before=a.sp.getString("dock","");View first=a.page.dock.slots.get(0);first.requestFocus();assertTrue(a.icons().begin(a.icons().binding(first),first,true));layout();expanded();
      key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_BACK);advance(1900);layout();assertFalse(a.icons().busy());assertEquals(before,a.sp.getString("dock",""));expanded();
      first=a.page.dock.slots.get(0);assertTrue(a.icons().begin(a.icons().binding(first),first,true));layout();key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_CENTER);advance(1900);layout();assertFalse(a.icons().busy());assertNotEquals(before,a.sp.getString("dock",""));expanded();
      key(KeyEvent.KEYCODE_BACK);advance(250);layout();closed();}
  }
  @Test public void touchRearrangeOpensFromClosedAndCancelStaysOpen()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);String before=a.sp.getString("dock","");Rect r=screen(a.page.dock.slots.get(0));long t=android.os.SystemClock.uptimeMillis();
      touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),t);advance(ViewConfiguration.getTapTimeout()+ViewConfiguration.getLongPressTimeout()+80);assertTrue(a.icons().active);layout();expanded();
      touch(MotionEvent.ACTION_MOVE,r.centerX(),r.centerY()+a.dp(30),t);touch(MotionEvent.ACTION_CANCEL,r.centerX(),r.centerY()+a.dp(30),t);advance(1900);layout();assertFalse(a.icons().busy());assertEquals(before,a.sp.getString("dock",""));expanded();}
  }
  @Test @Config(sdk={28,30},qualifiers="w569dp-h320dp-land-hdpi") public void shortScreenFitAndSlotSizesStayIdenticalAcrossWidthAnimationBothSides()throws Exception{
    for(String side:new String[]{"right","left"}){side(side);a.sp.edit().putInt("dockCols",8).commit();a.reloadFromPrefs();layout();a.shell.setPadding(20,32,20,24);layout();
      SideDockColumns c=a.sideColumns(a.page);float fit=c.fitScale;assertTrue(fit<1f);int h=a.page.dock.slots.get(0).getHeight(),w=a.page.dock.slots.get(0).getWidth();
      a.setDock(true);for(int i=0;i<6;i++){advance(40);layout();assertEquals(fit,c.fitScale,0.00001f);assertEquals(h,a.page.dock.slots.get(0).getHeight());assertEquals(w,a.page.dock.slots.get(0).getWidth());assertNull(a.page.dockScroll);assertEquals(0,c.getScrollY());}
      expanded();close();closed();assertEquals(fit,c.fitScale,0.00001f);assertEquals(h,a.page.dock.slots.get(0).getHeight());}
  }
  @Test @Config(qualifiers="w360dp-h640dp-port-mdpi") public void portraitStillUsesVerticalSwipeAndDownUpPairingAndRetention()throws Exception{
    start(null);assertFalse(a.page.dockVertical);assertFalse(a.page.dockOpen);assertNull(a.dockHost);IconDock d=a.page.dock;View first=d.slots.get(1),second=d.slots.get(1+d.columns);first.requestFocus();key(KeyEvent.KEYCODE_DPAD_DOWN);advance(250);layout();assertTrue(second.hasFocus());assertTrue(a.page.dockOpen);
    key(KeyEvent.KEYCODE_DPAD_UP);advance(250);layout();assertTrue(first.hasFocus());assertFalse(a.page.dockOpen);
    swipe(0,-a.dp(21),MotionEvent.ACTION_UP);assertTrue(a.page.dockOpen);swipe(0,a.dp(21),MotionEvent.ACTION_UP);assertFalse(a.page.dockOpen);
    a.setDock(true);advance(250);PageRecord r=a.page;a.select("apps");a.select("home");layout();assertSame(r,a.page);assertTrue(r.dockOpen);key(KeyEvent.KEYCODE_BACK);advance(250);layout();assertFalse(r.dockOpen);
  }
}
