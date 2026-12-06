package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.graphics.RectF;
import android.os.*;
import android.view.*;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Real MotionEvent dispatch for dragging a member out of an open Apps folder. */
@RunWith(RobolectricTestRunner.class)
@Config(shadows=LauncherReturnRobolectricTest.Storage.class,sdk=28,manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class IconFolderEjectRobolectricTest {
  MainActivity a;ActivityController<MainActivity> controller;
  @Before public void before() throws Exception{
    Context app=RuntimeEnvironment.getApplication();
    ShadowSettings.setCanDrawOverlays(true);
    Shadows.shadowOf((android.app.Application)app).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);
    OsdDialog.dismissAll();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",false).putBoolean("dataHidden",true)
      .putString("homeApps","x.app0").putStringSet("folders",new HashSet<String>(Arrays.asList("Tools"))).putString("f_Tools","x.app1,x.app2,x.app3").commit();
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
    for(int n=0;n<12;n++){
      String pkg="x.app"+n;ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.name="App"+n;ai.nonLocalizedLabel="App"+n;
      PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;ri.activityInfo.nonLocalizedLabel="App"+n;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
    // This fixture exercises post-setup interaction, not the upgrade setup prompt.
    BackendSetup.select(app,BackendHandoff.Mode.NORMAL);
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();controller.windowFocusChanged(true);
    for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
  }
  @After public void after(){OsdDialog.dismissAll();if(a!=null){a.icons().cancel();a.h.removeCallbacksAndMessages(null);}if(controller!=null)controller.pause().stop().destroy();}
  void advance(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
  int windowWidth=960,windowHeight=640;
  void layout(){View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(windowWidth,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(windowHeight,View.MeasureSpec.EXACTLY));decor.layout(0,0,windowWidth,windowHeight);advance(50);}
  void openFolder(boolean custom){a.sp.edit().putBoolean("iconCustomApps",custom).commit();a.openFolder="Tools";a.select("apps");layout();}
  IconSurface folder(){for(IconSurface s:a.page.iconSurfaces)if(IconLayout.folderKey("Tools").equals(s.container))return s;throw new AssertionError("folder surface");}
  void touch(int action,float x,float y,long down){MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);a.dispatchTouchEvent(e);e.recycle();}
  /** Long press the first member then move to a point; returns the down time. */
  long lift(float toX,float toY){
    IconSurface f=folder();View v=f.view(f.visible.get(0).id);assertNotNull(v);RectF r=IconSurface.visual(v);long down=SystemClock.uptimeMillis();
    touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),down);
    advance(ViewConfiguration.getTapTimeout()+ViewConfiguration.getLongPressTimeout()+80);
    assertTrue(a.icons().active);
    touch(MotionEvent.ACTION_MOVE,r.centerX()+a.dp(30),r.centerY()+a.dp(30),down);
    touch(MotionEvent.ACTION_MOVE,toX,toY,down);advance(60);return down;
  }
  float headerX(){return IconSurface.visual(a.page.view).left+a.dp(40);}
  float headerY(){RectF p=IconSurface.visual(a.page.view),g=IconSurface.visual(folder().root());assertTrue("header exists "+p+" "+g,g.top>p.top+a.dp(8));return p.top+(g.top-p.top)/2;}
  Set<String> members(){return new LinkedHashSet<String>(IconLayout.split(a.sp.getString("f_Tools",""),false));}
  List<String> rootKeys(){List<String> k=new ArrayList<String>();for(IconLayout.Item i:IconLayout.read(a.sp,catalogKeys()).row("apps"))if(i!=null)k.add(i.key);return k;}
  List<String> catalogKeys(){List<String> c=new ArrayList<String>();for(int n=0;n<12;n++)c.add("x.app"+n);return c;}
  void setMembers(String csv){a.sp.edit().putString("f_Tools",csv).commit();}
  /** The active Apps root surface after the drop, with the app bound to a real view. */
  void assertVisibleInAppsGrid(String key){
    assertNull("folder closed",a.openFolder);assertEquals("apps",a.cur);
    IconSurface apps=null;for(IconSurface s:a.page.iconSurfaces)if(IconLayout.APPS.equals(s.container)&&s.active())apps=s;
    assertNotNull("active Apps root surface",apps);
    for(IconSurface s:a.page.iconSurfaces)assertFalse("no folder surface left",IconLayout.folder(s.container));
    for(IconLayout.Item i:apps.visible)if(i!=null&&key.equals(i.key)){assertNotNull("bound view",apps.view(i.id));return;}
    throw new AssertionError(key+" not visible in Apps grid");
  }
  void finish(){layout();advance(1900);layout();}
  float marginX(){return IconSurface.visual(a.pager).right-a.dp(60);}
  @Test @Config(sdk={21,30}) public void headerDropRemovesMembershipClosesFolderAndShowsAppInAppsGrid(){
    openFolder(false);long down=lift(headerX(),headerY());assertTrue(a.icons().eject);assertEquals("hover previews nothing",3,members().size());
    touch(MotionEvent.ACTION_UP,headerX(),headerY(),down);finish();
    assertFalse(a.icons().busy());assertEquals(Arrays.asList("x.app2","x.app3"),new ArrayList<String>(members()));
    assertTrue(a.sp.getStringSet("folders",null).contains("Tools"));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    assertVisibleInAppsGrid("x.app1");
  }
  @Test public void headerDropWithCustomOrderAppendsAppMissingFromRawOrder(){
    a.sp.edit().putString("iconAppsOrder","x.app5,x.app0").commit();
    openFolder(true);long down=lift(headerX(),headerY());touch(MotionEvent.ACTION_UP,headerX(),headerY(),down);finish();
    assertEquals(Arrays.asList("x.app2","x.app3"),new ArrayList<String>(members()));
    List<String> order=IconLayout.split(a.sp.getString("iconAppsOrder",""),false);assertEquals("x.app1",order.get(order.size()-1));assertEquals(1,Collections.frequency(order,"x.app1"));
    assertVisibleInAppsGrid("x.app1");
  }
  @Test public void headerDropKeepsExistingRawRootPosition(){
    a.sp.edit().putString("iconAppsOrder","x.app4,x.app1,x.app0,x.app5,x.app6").commit();
    openFolder(true);long down=lift(headerX(),headerY());touch(MotionEvent.ACTION_UP,headerX(),headerY(),down);finish();
    List<String> order=IconLayout.split(a.sp.getString("iconAppsOrder",""),false);
    assertEquals(1,order.indexOf("x.app1"));assertEquals(1,Collections.frequency(order,"x.app1"));assertEquals(0,order.indexOf("x.app4"));assertEquals(2,order.indexOf("x.app0"));
    assertEquals(Arrays.asList("x.app2","x.app3"),new ArrayList<String>(members()));assertVisibleInAppsGrid("x.app1");
  }
  @Test public void marginInsidePagerOutsideFolderGridAlsoEjects(){
    openFolder(false);RectF p=IconSurface.visual(a.pager),g=IconSurface.visual(folder().root());float y=p.top+a.dp(4);
    assertTrue("margin point is outside grid",!g.contains(marginX(),y)&&p.contains(marginX(),y));
    long down=lift(marginX(),y);assertTrue(a.icons().eject);touch(MotionEvent.ACTION_UP,marginX(),y,down);finish();
    assertEquals(Arrays.asList("x.app2","x.app3"),new ArrayList<String>(members()));assertVisibleInAppsGrid("x.app1");
  }
  @Test public void lastMemberEjectRetainsEmptyFolderAndReturnsToAppsGrid(){
    setMembers("x.app1");openFolder(false);
    long down=lift(headerX(),headerY());touch(MotionEvent.ACTION_UP,headerX(),headerY(),down);finish();
    assertEquals("",a.sp.getString("f_Tools",""));assertTrue(a.sp.getStringSet("folders",null).contains("Tools"));assertVisibleInAppsGrid("x.app1");
  }
  @Test @Config(sdk={21,30}) public void cancelOverHeaderKeepsMembershipAndFolderOpen(){
    openFolder(false);String saved=a.sp.getString("f_Tools","");long down=lift(headerX(),headerY());assertTrue(a.icons().eject);
    touch(MotionEvent.ACTION_CANCEL,headerX(),headerY(),down);finish();
    assertFalse(a.icons().busy());assertFalse(a.icons().eject);assertEquals(saved,a.sp.getString("f_Tools",""));assertEquals(3,folder().visible.size());assertEquals("Tools",a.openFolder);
  }
  @Test public void insideThenHeaderThenInsideDropStaysAMember(){
    openFolder(false);RectF g=IconSurface.visual(folder().root());long down=lift(headerX(),headerY());assertTrue(a.icons().eject);
    touch(MotionEvent.ACTION_MOVE,g.centerX(),g.centerY(),down);advance(60);assertFalse(a.icons().eject);
    touch(MotionEvent.ACTION_UP,g.centerX(),g.centerY(),down);finish();
    assertEquals(3,members().size());assertTrue(members().contains("x.app1"));assertEquals("Tools",a.openFolder);
  }
  @Test public void releaseInsideAfterHeaderHoverWithoutFinalMoveDoesNotEject(){
    openFolder(false);RectF g=IconSurface.visual(folder().root());long down=lift(headerX(),headerY());assertTrue(a.icons().eject);
    touch(MotionEvent.ACTION_UP,g.centerX(),g.centerY(),down);finish();
    assertEquals(3,members().size());assertEquals("Tools",a.openFolder);assertFalse(a.icons().busy());
  }
  @Test public void releaseOnHeaderWithoutFinalMoveStillEjects(){
    openFolder(false);RectF g=IconSurface.visual(folder().root());long down=lift(g.centerX(),g.centerY());assertFalse(a.icons().eject);
    touch(MotionEvent.ACTION_UP,headerX(),headerY(),down);finish();assertVisibleInAppsGrid("x.app1");
  }
  @Test public void longDwellOnHeaderLeftEdgeDoesNotPageAndStillEjectsOnDrop(){
    openFolder(false);float x=IconSurface.visual(a.pager).left+a.dp(10);String tab=a.cur;
    long down=lift(x,headerY());for(int n=0;n<4;n++){touch(MotionEvent.ACTION_MOVE,x,headerY(),down);advance(300);}
    assertTrue(a.icons().eject);assertEquals(tab,a.cur);assertEquals("Tools",a.openFolder);assertEquals("membership kept until drop",3,members().size());
    touch(MotionEvent.ACTION_UP,x,headerY(),down);finish();assertEquals(2,members().size());assertVisibleInAppsGrid("x.app1");
  }
  @Test public void dropOverTabBarAbovePagerNeverRemoves(){
    openFolder(false);String saved=a.sp.getString("f_Tools","");RectF p=IconSurface.visual(a.pager);
    long down=lift(headerX(),p.top-a.dp(20));assertFalse(a.icons().eject);touch(MotionEvent.ACTION_UP,headerX(),p.top-a.dp(20),down);finish();
    assertFalse(a.icons().busy());assertEquals(saved,a.sp.getString("f_Tools",""));assertEquals("Tools",a.openFolder);
  }
  @Test public void insideHeaderInsideThenCancelRestoresExactSavedMembership(){
    openFolder(false);String saved=a.sp.getString("f_Tools","");RectF g=IconSurface.visual(folder().root());
    long down=lift(headerX(),headerY());touch(MotionEvent.ACTION_MOVE,g.centerX(),g.centerY(),down);
    touch(MotionEvent.ACTION_CANCEL,g.centerX(),g.centerY(),down);finish();
    assertEquals(saved,a.sp.getString("f_Tools",""));assertEquals("Tools",a.openFolder);assertFalse(a.icons().busy());
  }
  @Test public void folderReorderCommitsButRetainsEveryMember(){
    openFolder(false);IconSurface f=folder();RectF g=IconSurface.visual(f.root());String saved=a.sp.getString("f_Tools","");
    long down=lift(g.right-a.dp(40),g.bottom-a.dp(50));touch(MotionEvent.ACTION_UP,g.right-a.dp(40),g.bottom-a.dp(50),down);finish();
    assertNotEquals("grid="+g+" pager="+IconSurface.visual(a.pager)+" saved="+a.sp.getString("f_Tools",""),saved,a.sp.getString("f_Tools",""));assertEquals(new HashSet<String>(Arrays.asList("x.app1","x.app2","x.app3")),members());assertEquals("Tools",a.openFolder);
  }
  @Test @Config(sdk={21,30},qualifiers="w480dp-h360dp-land-mdpi") public void offsetViewportAndScrolledFolderHeaderDropUsesScreenCoordinates(){
    setMembers("x.app1,x.app2,x.app3,x.app4,x.app5,x.app6,x.app7,x.app8,x.app9,x.app10,x.app11");
    windowWidth=480;windowHeight=360;openFolder(false);
    // Model a content viewport reduced/offset by system bars and side cutouts, not a changed grab anchor.
    (a.shell!=null?a.shell:a.root).setPadding(a.dp(12),a.dp(24),a.dp(16),a.dp(24));if(a.shell!=null)a.root.setPadding(0,0,0,0);layout();
    IconGrid grid=(IconGrid)folder();grid.rv.scrollBy(0,a.dp(90));advance(50);
    assertTrue("fixture actually scrolls grid="+IconSurface.visual(grid.root())+" page="+IconSurface.visual(a.page.view)+" children="+grid.rv.getChildCount()+" count="+grid.visible.size()+" range="+grid.rv.computeVerticalScrollRange()+" extent="+grid.rv.computeVerticalScrollExtent(),grid.rv.computeVerticalScrollOffset()>0);
    IconLayout.Item selected=null;View cell=null;RectF viewport=IconSurface.visual(grid.root());
    for(IconLayout.Item i:grid.visible){View v=grid.view(i.id);if(v!=null){RectF b=IconSurface.visual(v);if(viewport.contains(b.centerX(),b.centerY())){selected=i;cell=v;break;}}}
    assertNotNull("visible scrolled cell",cell);String key=selected.key;RectF r=IconSurface.visual(cell);long down=SystemClock.uptimeMillis();
    touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),down);advance(ViewConfiguration.getTapTimeout()+ViewConfiguration.getLongPressTimeout()+80);assertTrue(a.icons().active);
    touch(MotionEvent.ACTION_MOVE,headerX(),headerY(),down);assertTrue(a.icons().eject);assertTrue(members().contains(key));
    touch(MotionEvent.ACTION_UP,headerX(),headerY(),down);finish();assertFalse(members().contains(key));assertVisibleInAppsGrid(key);
  }
  @Test public void reducerKeepsOtherMembersAndRetainsEmptyFolder(){
    IconLayout.State s=IconLayout.read(a.sp,catalogKeys());String k=IconLayout.folderKey("Tools");
    for(int n=0;n<3;n++){String id=s.row(k).get(0).id;assertTrue(IconLayout.eject(s,k,id));}
    assertTrue(s.row(k).isEmpty());assertTrue(s.names.contains("Tools"));
    assertFalse(IconLayout.eject(s,k,"missing"));assertFalse(IconLayout.eject(s,IconLayout.APPS,"x"));
  }
}
