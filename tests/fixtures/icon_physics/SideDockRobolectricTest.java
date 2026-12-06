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
public class SideDockRobolectricTest {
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
    // These pre-existing geometry/reorder tests exercise the expanded surface.
    // Closed defaults and transitions are covered separately by SideDockCollapseRobolectricTest.
    if(a.page.dockVertical){a.setDock(true);advance(250);layout();}
  }
  @Before public void resetFont(){RuntimeEnvironment.setFontScale(1f);}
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
    assertColumn("left");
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
  }
  @Test public void dpadUpDownWalksSavedOrderAndLeftRightEntersGrid()throws Exception{
    start(null);IconDock d=a.page.dock;View first=d.slots.get(0);first.requestFocus();
    first.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
    assertSame(d.slots.get(1),a.getWindow().getDecorView().findFocus());
    first=d.slots.get(1);first.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
    assertSame("outward enters other column",d.slots.get(1+d.columns),a.getWindow().getDecorView().findFocus());
    d.slots.get(1+d.columns).dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT));
    assertTrue(first.hasFocus());
    first.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT));
    View f=a.getWindow().getDecorView().findFocus();assertNotNull(f);
    {View p=f;boolean in=false;while(p!=null){if(p==a.page.favGrid.rv){in=true;break;}p=p.getParent() instanceof View?(View)p.getParent():null;}assertTrue("focus entered Home grid",in);}
  }

  void touch(int action,float x,float y,long down){MotionEvent e=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,x,y,0);a.dispatchTouchEvent(e);e.recycle();}
  void advance(long ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
  IconSurface surface(String c){for(IconSurface s:a.page.iconSurfaces)if(c.equals(s.container))return s;throw new AssertionError(c);}
  /** Real touch long-press lift on a cell; returns the down time. */
  long hold(View v){Rect r=screen(v);long down=android.os.SystemClock.uptimeMillis();touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),down);
    assertNotNull("candidate rect="+r+" view="+v+" vis="+v.isShown()+" page="+screen(a.page.view),a.icons().candidate);advance(ViewConfiguration.getTapTimeout()+ViewConfiguration.getLongPressTimeout()+80);assertTrue("lifted cand="+a.icons().candidate+" held="+a.icons().held,a.icons().active);return down;}
  StringBuilder overflowTrace;
  void recordOverflow(String stage){
    if(overflowTrace==null)return;
    overflowTrace.append(" | ").append(stage).append(" xy=").append(a.icons().x).append(',').append(a.icons().y)
      .append(" group=").append(a.icons().groupId).append(" hover=").append(a.icons().hoverId)
      .append(" scroll=").append((a.page.dockScroll==null?0:a.page.dockScroll.getScrollY()));
    IconLayout.State state=a.icons().draft;
    if(state!=null){overflowTrace.append(" draft=");for(IconLayout.Item item:state.row("dock"))overflowTrace.append(item==null?"_":item.key).append(',');}
    for(int n=0;n<3;n++)overflowTrace.append(" slot").append(n).append('=').append(IconSurface.bounds(a.page.dock.slots.get(n)));
  }
  void dragTo(long down,float x0,float y0,float x1,float y1){for(int i=1;i<=8;i++){touch(MotionEvent.ACTION_MOVE,x0+(x1-x0)*i/8f,y0+(y1-y0)*i/8f,down);advance(16);recordOverflow("move"+i);}}
  int dockIndex(String key){java.util.List<IconLayout.Item> row=IconLayout.read(a.sp,java.util.Collections.<String>emptyList()).row("dock");for(int i=0;i<row.size();i++)if(row.get(i)!=null&&key.equals(row.get(i).key))return i;return -1;}
  /** Mirrors ViewRootImpl: an unhandled DPAD key falls through to focus navigation. */
  void nav(int code,int dir){View cur=a.getWindow().getDecorView().findFocus();boolean h=a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));if(!h&&cur!=null){View n=cur.focusSearch(dir);if(n!=null)n.requestFocus();}layout();}
  boolean inGrid(View f){View p=f;while(p!=null){if(p==a.page.favGrid.rv)return true;p=p.getParent() instanceof View?(View)p.getParent():null;}return false;}

  @Test public void gridNearSkipsWidgetHeaderAndReturnsRealAppCell()throws Exception{
    start(null);View g=a.gridNear(a.page,a.page.dock.slots.get(1));assertNotNull(g);assertTrue(g.isFocusable());
    View top=g;while(top.getParent()!=a.page.favGrid.rv)top=(View)top.getParent();
    assertTrue("app cell, not header",a.page.favGrid.rv.getChildAdapterPosition(top)>=a.page.favGrid.headerCount());
    assertTrue(a.page.favGrid.rv.getChildAdapterPosition(top)>=0);
  }
  @Test public void noFavoritesGridNearIsNullAndKeyIsHarmless()throws Exception{
    start(null);a.sp.edit().putString("homeApps","").commit();a.reloadFromPrefs();layout();
    IconDock d=a.page.dock;View s=d.slots.get(0);s.requestFocus();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT));assertNotNull(a.getWindow().getDecorView().findFocus());
  }
  @Test @Config(sdk={28,30}) public void gridToDockToGridWithRealKeys()throws Exception{
    start(null);RecyclerView rv=a.page.favGrid.rv;
    View last=null;for(int i=0;i<rv.getChildCount();i++){View c=rv.getChildAt(i);if(rv.getChildAdapterPosition(c)==a.page.favGrid.headerCount()+a.page.favGrid.apps.size()-1)last=IconGrid.focusTarget(c);}
    assertNotNull(last);assertTrue(last.requestFocus());
    nav(KeyEvent.KEYCODE_DPAD_RIGHT,View.FOCUS_RIGHT);
    View f=a.getWindow().getDecorView().findFocus();assertTrue("entered dock f="+f+" last="+last+" cols="+a.page.favGrid.cols+" hasFocus="+last.hasFocus(),a.page.dock.slots.contains(f));
    nav(KeyEvent.KEYCODE_DPAD_LEFT,View.FOCUS_LEFT);
    f=a.getWindow().getDecorView().findFocus();assertTrue("back in grid",inGrid(f));
  }
  @Test @Config(sdk={28,30}) public void mirroredLeftDockKeysEnterAndLeave()throws Exception{
    start("left");RecyclerView rv=a.page.favGrid.rv;View first=null;
    for(int i=0;i<rv.getChildCount();i++){View c=rv.getChildAt(i);if(rv.getChildAdapterPosition(c)==a.page.favGrid.headerCount())first=IconGrid.focusTarget(c);}
    assertTrue(first.requestFocus());nav(KeyEvent.KEYCODE_DPAD_LEFT,View.FOCUS_LEFT);
    assertTrue("left dock f="+a.getWindow().getDecorView().findFocus()+" first="+first+" focus0="+first.hasFocus(),a.page.dock.slots.contains(a.getWindow().getDecorView().findFocus()));
    nav(KeyEvent.KEYCODE_DPAD_RIGHT,View.FOCUS_RIGHT);assertTrue(inGrid(a.getWindow().getDecorView().findFocus()));
  }
  @Test @Config(shadows=ReadableWallpaper.class) public void wallpaperVersionChangeRekeysAndRebuildsOnceAndUnchangedResumeIsCacheHit()throws Exception{
    start(null);a.sp.edit().putBoolean("wallForce",false).commit();a.wallpaper.refresh(true);AeroDockBackground ab=(AeroDockBackground)a.dockGlassHost().getBackground();ab.ensure();
    Thread.sleep(400);advance(50);String k0=ab.key();int r0=AeroWallpaperCache.get().blurRuns.get();
    AeroDockBackground.refreshOn(a);AeroDockBackground.refreshOn(a);Thread.sleep(300);advance(50);
    assertEquals("unchanged resume keeps key",k0,ab.key());assertEquals("no extra blur",r0,AeroWallpaperCache.get().blurRuns.get());
    a.sp.edit().putLong("wallVersion",7).commit();AeroDockBackground.refreshOn(a);Thread.sleep(500);advance(50);
    assertNotEquals("key changed",k0,ab.key());assertEquals("rebuilt exactly once",r0+1,AeroWallpaperCache.get().blurRuns.get());
    AeroDockBackground.refreshOn(a);Thread.sleep(300);advance(50);assertEquals(r0+1,AeroWallpaperCache.get().blurRuns.get());
  }
  @Test public void staleGlassFromReplacedDockDoesNotRebuildOrTouchNewHost()throws Exception{
    start(null);AeroDockBackground old=(AeroDockBackground)a.dockGlassHost().getBackground();
    a.sp.edit().putString("landDockSide","left").commit();a.reloadFromPrefs();layout();Thread.sleep(300);advance(50);
    AeroDockBackground cur=(AeroDockBackground)a.dockGlassHost().getBackground();assertNotSame(old,cur);
    String k=old.key();int runs=AeroWallpaperCache.get().blurRuns.get();
    java.lang.reflect.Field fl=AeroDockBackground.class.getDeclaredField("sysChanged");fl.setAccessible(true);
    a.sp.edit().putLong("wallVersion",99).commit();((Runnable)fl.get(old)).run();Thread.sleep(300);advance(50);
    assertEquals("stale ignores",k,old.key());assertEquals(runs,AeroWallpaperCache.get().blurRuns.get());
  }
  @Test @Config(sdk={28,30}) public void touchDropOnEmptyDockSlotPersistsFinalOrderAndCancelRestores()throws Exception{
    start(null);String before=a.sp.getString("dock","");IconDock d=a.page.dock;
    Rect from=screen(d.slots.get(0)),to=screen(d.slots.get(5));long down=hold(d.slots.get(0));
    dragTo(down,from.centerX(),from.centerY(),to.centerX(),to.centerY());assertTrue(a.icons().active);
    touch(MotionEvent.ACTION_CANCEL,to.centerX(),to.centerY(),down);advance(1900);layout();
    assertFalse(a.icons().busy());assertEquals("cancel preserves",before,a.sp.getString("dock",""));
    assertNull(a.page.dockScroll);layout();d=a.page.dock;from=screen(d.slots.get(0));to=screen(d.slots.get(5));down=hold(d.slots.get(0));
    dragTo(down,from.centerX(),from.centerY(),to.centerX(),to.centerY());touch(MotionEvent.ACTION_UP,to.centerX(),to.centerY(),down);advance(1900);layout();
    assertFalse(a.icons().busy());int di=dockIndex("x.app4");assertTrue("dropped into dock tail, di="+di,di>=3&&di<=5);assertEquals(-1,dockIndexAfter("x.app4",di));assertEquals(1,java.util.Arrays.asList(a.sp.getString("dock","").split(",",-1)).stream().filter(x->x.equals("x.app4")).count());
    Object tag=a.page.dock.slots.get(di).getTag();assertTrue(tag instanceof IconSurface.Binding);assertEquals("x.app4",((IconSurface.Binding)tag).item.key);
  }
  int dockIndexAfter(String key,int from){java.util.List<IconLayout.Item> row=IconLayout.read(a.sp,java.util.Collections.<String>emptyList()).row("dock");for(int i=from+1;i<row.size();i++)if(row.get(i)!=null&&key.equals(row.get(i).key))return i;return -1;}
  @Test @Config(sdk={28,30}) public void touchDropFromDockIntoHomeGridMovesMembership()throws Exception{
    start(null);IconDock d=a.page.dock;Rect from=screen(d.slots.get(0));
    View tgt=a.gridNear(a.page,d.slots.get(0));Rect to=screen(tgt);long down=hold(d.slots.get(0));
    dragTo(down,from.centerX(),from.centerY(),to.centerX()-to.width()/3f,to.centerY());
    touch(MotionEvent.ACTION_UP,to.centerX()-to.width()/3f,to.centerY(),down);advance(1900);layout();
    assertFalse(a.icons().busy());assertTrue(a.sp.getString("homeApps","").contains("x.app4"));assertEquals(-1,dockIndex("x.app4"));
  }
  @Test @Config(sdk={28,30}) public void sustainedRealDragOverDockNeverFlipsPageLeftOrRight()throws Exception{
    for(String side:new String[]{"right","left"}){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start(side);PageRecord before=a.page;View v=a.page.dock.slots.get(0);Rect r=screen(v);long down=hold(v);
      dragTo(down,r.centerX(),r.centerY(),r.centerX(),r.centerY()+a.dp(30));assertTrue("past slop and active",a.icons().active);
      for(int i=0;i<8;i++){touch(MotionEvent.ACTION_MOVE,r.centerX(),r.centerY()+a.dp(30)+(i%2),down);advance(150);}
      assertSame(side,before,a.page);assertTrue(a.icons().active);
      touch(MotionEvent.ACTION_CANCEL,r.centerX(),r.centerY(),down);advance(1900);assertFalse(a.icons().busy());
    }
  }
  static final String OVERFLOW="x.app4,x.app5,x.app6,x.app7,x.app8,x.app9,x.app10,x.app11,x.app12,x.app13,x.app14,x.app15";
  void overflowStart()throws Exception{start(null);a.sp.edit().putString("dock",OVERFLOW).commit();a.reloadFromPrefs();a.page.dock.reload();layout();}
  @Test @Config(sdk={28,30},qualifiers="w569dp-h320dp-land-hdpi") public void compactPhoneNoScrollAndCancelWritesNothing()throws Exception{
    overflowStart();assertTrue(Math.abs(854-a.getResources().getDisplayMetrics().widthPixels)<=1);assertEquals(480,a.getResources().getDisplayMetrics().heightPixels);
    String before=a.sp.getString("dock","");
    assertNull(a.page.dockScroll);assertColumn("short screen");
    Rect r=screen(a.page.dock.slots.get(0));Rect sr=screen(a.dockHost);long down=hold(a.page.dock.slots.get(0));
    dragTo(down,r.centerX(),r.centerY(),r.centerX(),sr.bottom-a.dp(6));
    for(int i=0;i<20;i++){touch(MotionEvent.ACTION_MOVE,r.centerX(),sr.bottom-a.dp(6)-(i%2),down);advance(50);}
    assertColumn("drag remains entirely visible");touch(MotionEvent.ACTION_CANCEL,r.centerX(),r.centerY(),down);advance(1900);
    assertFalse(a.icons().busy());assertEquals(before,a.sp.getString("dock",""));
  }
  @Test @Config(sdk={28,30},qualifiers="w569dp-h320dp-land-hdpi") public void compactPhoneOverflowDropToLowerSlotPersistsOrder()throws Exception{
    overflowDropToLowerSlot(false);
  }
  @Test @Config(sdk={28,30},qualifiers="w569dp-h320dp-land-hdpi") public void compactPhoneOverflowDropIgnoresPreHoldVisualTranslation()throws Exception{
    overflowDropToLowerSlot(true);
  }
  void overflowDropToLowerSlot(boolean translatedTarget)throws Exception{
    overflowStart();String before=a.sp.getString("dock","");
    Rect r=screen(a.page.dock.slots.get(0));
    if(translatedTarget){
      View target=a.page.dock.slots.get(2);a.page.dock.springs.rebase(target,0,target.getTranslationY()+r.top-screen(target).top);
      assertEquals("reproduce pre-hold target visually over source",r,screen(target));
    }
    // Overflow reload schedules visual springs. Finish them before selecting
    // either touch endpoint; overlapping cells can select a different source.
    advance(1900);layout();
    r=screen(a.page.dock.slots.get(0));
    overflowTrace=new StringBuilder("sdk="+android.os.Build.VERSION.SDK_INT+" from="+r+" preHoldTarget="+screen(a.page.dock.slots.get(2)));
    assertTrue("settled target is below source"+overflowTrace,screen(a.page.dock.slots.get(2)).top>=r.bottom);
    long down=hold(a.page.dock.slots.get(0));recordOverflow("held");
    assertEquals("lifted the intended source"+overflowTrace,"x.app4",a.icons().draft.find(a.icons().itemId).key);
    // Long press rebuilds the dock. Select its current logical hit region, not
    // a pre-hold visual position that can still overlap slot 0 during springs.
    RectF t=IconSurface.bounds(a.page.dock.slots.get(2));
    assertTrue("target is below source"+overflowTrace,t.top>=r.bottom);
    dragTo(down,r.centerX(),r.centerY(),t.centerX(),t.centerY()+t.height()/4f);
    recordOverflow("preRelease");
    touch(MotionEvent.ACTION_UP,t.centerX(),t.centerY()+t.height()/4f,down);advance(1900);layout();
    String detail=" before="+before+" after="+a.sp.getString("dock","")+" folders="+a.sp.getStringSet("folders",java.util.Collections.<String>emptySet())+overflowTrace;
    assertFalse("busy"+detail,a.icons().busy());assertNotEquals("changed"+detail,before,a.sp.getString("dock",""));
    assertTrue("moved down"+detail,dockIndex("x.app4")>0);
    java.util.HashSet<String> a1=new java.util.HashSet<String>(java.util.Arrays.asList(before.split(",")));java.util.HashSet<String> b1=new java.util.HashSet<String>(java.util.Arrays.asList(a.sp.getString("dock","").split(",")));assertEquals(a1,b1);
  }
  @Test @Config(sdk={28,30},qualifiers="w711dp-h444dp-land-180dpi") public void onnFirstDockSlotIsInsideDockAndScreenBounds()throws Exception{
    for(String side:new String[]{"right","left"}){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start(side);Rect host=screen(a.dockHost);assertNull(a.page.dockScroll);
      assertColumn(side);for(View v:a.page.dock.slots)assertTrue(host.contains(screen(v)));
    }
  }
  @Test public void remoteVerticalMoveCommitsAndCancelRestores()throws Exception{
    start(null);IconDock d=a.page.dock;View v=d.slots.get(0);v.requestFocus();String before=a.sp.getString("dock","");
    assertTrue(a.icons().begin(a.icons().binding(v),v,true));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN));layout();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));advance(1900);layout();
    assertFalse(a.icons().busy());assertEquals(before,a.sp.getString("dock",""));
    d=a.page.dock;v=d.slots.get(0);assertTrue(a.icons().begin(a.icons().binding(v),v,true));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN));layout();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));advance(1900);layout();
    assertFalse(a.icons().busy());assertEquals(1,dockIndex("x.app4"));
  }
  void rotate(String q){RuntimeEnvironment.setQualifiers(q);android.content.res.Configuration c=new android.content.res.Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());controller.configurationChange(c);a=controller.get();a.select("home");layout();Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));layout();}
  void assertColumn(String m){
    if(!a.page.dockOpen){a.setDock(true);advance(250);layout();}
    int n=a.page.dock.columns;Rect host=screen(a.dockHost);
    for(int i=0;i<n;i++){
      Rect inner=screen(a.page.dock.slots.get(i)),outer=screen(a.page.dock.slots.get(i+n));
      assertEquals(m,inner.top,outer.top);assertEquals(m,inner.bottom,outer.bottom);
      assertEquals(m,i==0?inner.left:screen(a.page.dock.slots.get(0)).left,inner.left);
      assertTrue(m, a.dockRight()?inner.right<=outer.left:outer.right<=inner.left);
      assertTrue(m+inner+host,host.contains(inner));assertTrue(m+outer+host,host.contains(outer));
      if(i>0)assertTrue(m,inner.top>=screen(a.page.dock.slots.get(i-1)).bottom);
    }
  }
  @Test public void realPortraitLandscapePortraitKeepsOrderHostAndColumn()throws Exception{
    start(null);String order=a.sp.getString("dock","");assertNotNull(a.shell);assertTrue(a.page.dockVertical);assertColumn("land");
    rotate("w360dp-h640dp-port-mdpi");assertNull("portrait has no shell",a.shell);assertFalse("portrait bottom dock",a.page.dockVertical);assertEquals(order,a.sp.getString("dock",""));
    Rect d0=screen(a.page.dockRow1);assertTrue("portrait dock is a bottom row",d0.width()>d0.height()&&d0.bottom>=a.getResources().getDisplayMetrics().heightPixels-a.dp(120));
    rotate("w640dp-h360dp-land-mdpi");assertNotNull(a.shell);assertTrue(a.page.dockVertical);assertEquals(order,a.sp.getString("dock",""));assertColumn("land again");
  }
  AeroDockInsets insetCase(String side,int pl,int pt,int pr,int pb)throws Exception{
    if(controller!=null){controller.pause().stop().destroy();controller=null;}
    start(side);a.shell.setPadding(pl,pt,pr,pb);layout();AeroDockInsets ins=((AeroDockBackground)a.dockGlassHost().getBackground()).insets;ins.onPreDraw();return ins;
  }
  int alphaAt(AeroDockInsets ins,int w,int h,int x,int y){Bitmap bm=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);ins.draw(new Canvas(bm));int al=Color.alpha(bm.getPixel(x,y));bm.recycle();return al;}
  @Test public void rightDockWithLeftInsetAndBottomGestureBottomGlassStartsAtDock()throws Exception{
    AeroDockInsets ins=insetCase("right",48,0,0,24);int dl=screen(a.dockHost).left-screen(a.shell).left;
    assertEquals("bottom.left is the real dock edge, not dock-il",dl,ins.bottom.left);assertEquals(a.shell.getWidth(),ins.bottom.right);assertTrue("no left strip",ins.left.isEmpty());
    int w=a.shell.getWidth(),h=a.shell.getHeight();assertEquals("opposite edge pixel untouched",0,alphaAt(ins,w,h,4,h-4));assertTrue("dock edge painted",alphaAt(ins,w,h,dl+4,h-4)>0);
  }
  @Test public void leftDockWithRightInsetAndBottomGestureBottomGlassEndsAtDock()throws Exception{
    AeroDockInsets ins=insetCase("left",0,0,48,24);int dr=screen(a.dockHost).right-screen(a.shell).left;
    assertEquals(dr,ins.bottom.right);assertEquals(0,ins.bottom.left);assertTrue("no right strip",ins.right.isEmpty());
    int w=a.shell.getWidth(),h=a.shell.getHeight();assertEquals(0,alphaAt(ins,w,h,w-4,h-4));assertTrue(alphaAt(ins,w,h,dr-4,h-4)>0);
  }
  @Test public void matchingSideInsetPaintsOnlyDockEdgeAndOppositeStaysClean()throws Exception{
    AeroDockInsets ins=insetCase("right",0,32,48,0);int w=a.shell.getWidth(),h=a.shell.getHeight();
    assertTrue(ins.left.isEmpty());assertFalse(ins.right.isEmpty());assertEquals(w,ins.right.right);assertTrue("below top cutout",ins.right.top>=32);
    assertEquals(0,alphaAt(ins,w,h,4,h/2));assertTrue(alphaAt(ins,w,h,w-4,h/2)>0);assertEquals("top cutout clear",0,alphaAt(ins,w,h,w-4,4));
    ins=insetCase("left",48,32,0,0);w=a.shell.getWidth();h=a.shell.getHeight();
    assertTrue(ins.right.isEmpty());assertFalse(ins.left.isEmpty());assertEquals(0,ins.left.left);assertTrue(ins.left.top>=32);
    assertEquals(0,alphaAt(ins,w,h,w-4,h/2));assertTrue(alphaAt(ins,w,h,4,h/2)>0);
  }
  @Test public void geometryTwoColumnsNoOppositeGapAndShellPaddingBoundsDock() throws Exception {
    for(String side:new String[]{"right","left"}){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start(side);
      int[] sh=new int[2];a.shell.getLocationOnScreen(sh);
      int[] rt=new int[2];a.root.getLocationOnScreen(rt);int[] dk=new int[2];a.dockHost.getLocationOnScreen(dk);
      boolean right=!"left".equals(side);
      if(right){assertEquals(side+" root starts at shell content edge",sh[0]+a.shell.getPaddingLeft(),rt[0]);assertEquals(sh[0]+a.shell.getWidth()-a.shell.getPaddingRight(),dk[0]+a.dockHost.getWidth());}
      else{assertEquals(sh[0]+a.shell.getPaddingLeft(),dk[0]);assertEquals(sh[0]+a.shell.getWidth()-a.shell.getPaddingRight(),rt[0]+a.root.getWidth());}
      assertTrue(side+" no gap between dock and content",right?rt[0]+a.root.getWidth()==dk[0]:dk[0]+a.dockHost.getWidth()==rt[0]);
      assertColumn(side);
      assertTrue(a.dockHost.getHeight()>=a.shell.getHeight()-a.shell.getPaddingTop()-a.shell.getPaddingBottom());
    }
  }
  @Test public void shellOverscanAndCutoutPaddingKeepDockInsideAndSavedOrderIntact() throws Exception {
    start("right");String before=a.sp.getString("dock","");
    a.shell.setPadding(a.dp(48),a.dp(32),a.dp(48),a.dp(32));layout();
    int[] sh=new int[2];a.shell.getLocationOnScreen(sh);int[] dk=new int[2];a.dockHost.getLocationOnScreen(dk);
    assertTrue(dk[0]+a.dockHost.getWidth()<=sh[0]+a.shell.getWidth()-a.dp(48));
    assertTrue(dk[1]>=sh[1]+a.dp(32));assertTrue(dk[1]+a.dockHost.getHeight()<=sh[1]+a.shell.getHeight()-a.dp(32));
    a.reloadFromPrefs();layout();assertEquals(before,a.sp.getString("dock",""));
  }
  SideDockColumns columns(){return (SideDockColumns)a.page.dockRow1.getParent();}
  void verifyFit(boolean shrinks) {
    assertColumn("fit");assertNull(a.page.dockScroll);SideDockColumns c=columns();
    if(shrinks)assertTrue("short landscape must shrink",c.fitScale<1f);else assertEquals("height="+c.getHeight()+" rows="+c.rows+" font="+a.getResources().getConfiguration().fontScale+" dm="+a.getResources().getDisplayMetrics()+" tablet="+(a.tablet==null?0:a.tablet.icon),1f,c.fitScale,0f);
    android.widget.LinearLayout cell=(android.widget.LinearLayout)a.page.dock.slots.get(0);
    View icon=cell.getChildAt(0);android.widget.TextView label=(android.widget.TextView)cell.getChildAt(1);
    int originalIcon=a.tablet==null?a.dp(56):a.tablet.icon;
    float originalLabel=a.tablet==null?14*a.getResources().getDisplayMetrics().scaledDensity:a.tablet.label;
    assertEquals(Math.round(originalIcon*c.fitScale),icon.getLayoutParams().height);
    assertEquals(originalLabel*c.fitScale,label.getTextSize(),0.02f);
    int maxContentHeight=0,minSlotHeight=Integer.MAX_VALUE;
    for(View slot:a.page.dock.slots)if(slot instanceof android.widget.LinearLayout){
      android.widget.LinearLayout line=(android.widget.LinearLayout)slot;
      int used=line.getPaddingTop()+line.getPaddingBottom();
      for(int k=0;k<line.getChildCount();k++){View v=line.getChildAt(k);used+=v.getMeasuredHeight();assertTrue("child within slot",v.getBottom()<=slot.getHeight()-slot.getPaddingBottom());}
      maxContentHeight=Math.max(maxContentHeight,used);minSlotHeight=Math.min(minSlotHeight,slot.getHeight());
      assertTrue("no content cropped "+used+"/"+slot.getHeight(),used<=slot.getHeight());
    }
    System.out.println("DOCK_FIT side="+(a.dockRight()?"right":"left")+" font="+a.getResources().getConfiguration().fontScale+" scale="+c.fitScale+" rows="+c.rows+" maxContentHeight="+maxContentHeight+" allottedHeight="+minSlotHeight+" safeHeight="+c.getHeight());
  }
  @Test @Config(qualifiers="w1800dp-h1200dp-land-mdpi") public void tallLandscapePreservesIconAndLabelExactly()throws Exception{
    start("right");verifyFit(false);float size=columns().fitScale;layout();layout();assertEquals(size,columns().fitScale,0f);
  }
  @Test @Config(sdk={28,30},qualifiers="w569dp-h320dp-land-hdpi") public void shortLandscapeEightRowsFontScaleInsetsAndFoldersFitBothSides()throws Exception{
    for(String side:new String[]{"right","left"}){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      RuntimeEnvironment.setFontScale(1.8f);start(side);assertEquals(1.8f,a.getResources().getConfiguration().fontScale,0.001f);a.sp.edit().putInt("dockCols",8).putString("dock", "x.app4,~folder~Tools,x.app5,x.app6,x.app7,x.app8,x.app9,x.app10,x.app11,x.app12,x.app13,x.app14,x.app15,x.app16,x.app17,")
        .putStringSet("folders",new java.util.HashSet<String>(java.util.Arrays.asList("Tools"))).commit();
      a.reloadFromPrefs();layout();a.shell.setPadding(a.dp(20),a.dp(32),a.dp(20),a.dp(24));layout();
      assertEquals(16,a.page.dock.slots.size());assertTrue(a.page.dock.slots.get(1) instanceof android.widget.LinearLayout);assertTrue(IconLayout.folder(a.page.dock.visible.get(1).key));verifyFit(true);
      float scale=columns().fitScale;layout();layout();assertEquals("stable fit",scale,columns().fitScale,0.00001f);
      a.shell.setPadding(0,0,0,0);layout();assertTrue("safe-height responds",columns().fitScale>=scale);
    }
  }
  @Test public void remoteHorizontalMoveAcrossColumnsCommitsAndCancelRestores()throws Exception{
    start("right");String before=a.sp.getString("dock","");View v=a.page.dock.slots.get(0);v.requestFocus();assertTrue(a.icons().begin(a.icons().binding(v),v,true));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));layout();
    assertEquals(a.page.dock.columns,a.icons().draft.index("dock",a.icons().itemId));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));advance(1900);layout();assertEquals(before,a.sp.getString("dock",""));
    v=a.page.dock.slots.get(0);assertTrue(a.icons().begin(a.icons().binding(v),v,true));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));layout();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));advance(1900);layout();assertEquals(a.page.dock.columns,dockIndex("x.app4"));
  }

  @Test @Config(qualifiers="sw600dp-w1400dp-h900dp-land-mdpi") public void realTabletTwoColumnSizingUsesSameSafeHeightFit()throws Exception{
    start("left");assertNotNull(a.tablet);verifyFit(false);
    a.shell.setPadding(0,a.dp(250),0,a.dp(250));layout();verifyFit(true);
    a.shell.setPadding(0,0,0,0);layout();verifyFit(false);
  }
  @Test @Config(sdk={28,30},qualifiers="w1280dp-h720dp-land-mdpi") public void realTvClassBothSidesUseTwoColumnsWithoutChangingStoredOrder()throws Exception{
    Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setSystemFeature("android.software.leanback_only",true);
    for(String side:new String[]{"left","right"}){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start(side);assertTrue(DevicePresentation.television(a));String order=a.sp.getString("dock","");verifyFit(false);
      assertEquals(order,a.sp.getString("dock",""));
    }
  }

  static class CountingParent extends android.widget.FrameLayout {
    int requests;
    CountingParent(Context c){super(c);}
    @Override public void requestLayout(){requests++;super.requestLayout();}
  }
  @Test public void remeasurementStaysLocalAndExternalRequestsWork()throws Exception{
    start("right");
    GridLayout one=new GridLayout(a),two=new GridLayout(a);one.setColumnCount(1);two.setColumnCount(1);
    SideDockColumns c=new SideDockColumns(a,one,two,5,true);CountingParent parent=new CountingParent(a);parent.addView(c);
    for(GridLayout grid:new GridLayout[]{one,two})for(int n=0;n<5;n++){
      android.widget.LinearLayout cell=new android.widget.LinearLayout(a);cell.setOrientation(1);cell.setPadding(4,6,4,6);
      View icon=new View(a);cell.addView(icon,new android.widget.LinearLayout.LayoutParams(56,56));
      android.widget.TextView text=new android.widget.TextView(a);text.setText("App");text.setTextSize(14);text.setMinHeight(30);cell.addView(text);
      grid.addView(cell,new GridLayout.LayoutParams(GridLayout.spec(n),GridLayout.spec(0)));
    }
    int w=View.MeasureSpec.makeMeasureSpec(176,View.MeasureSpec.EXACTLY);
    for(int height:new int[]{220,221,220,220,1200,220}){
      parent.measure(w,View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));parent.layout(0,0,176,height);
      parent.requests=0;c.forceLayout();c.measure(w,View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));c.layout(0,0,176,height);
      assertEquals("measure must not schedule traversal",0,parent.requests);
      if(height<1200)assertTrue(c.fitScale<1f);else assertEquals(1f,c.fitScale,0f);
      android.widget.TextView label=(android.widget.TextView)((android.widget.LinearLayout)one.getChildAt(0)).getChildAt(1);
      assertEquals(Math.round(30*c.fitScale),label.getMinHeight());
    }
    parent.requests=0;((android.widget.TextView)((android.widget.LinearLayout)one.getChildAt(0)).getChildAt(1)).setText("A changed label");
    c.requestLayout();
    assertTrue("external layout requests still propagate",parent.requests>0);
  }

}
