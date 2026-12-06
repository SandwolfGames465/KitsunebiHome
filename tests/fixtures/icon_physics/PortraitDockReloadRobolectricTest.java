package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.*;
import android.graphics.RectF;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,30},manifest=Config.NONE,qualifiers="sw393dp-w393dp-h851dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PortraitDockReloadRobolectricTest {
 MainActivity a; ActivityController<MainActivity> ctl;
 @Before public void start() throws Exception {
  Context c=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
  ShadowPackageManager pm=Shadows.shadowOf(c.getPackageManager());
  for(int n=0;n<12;n++){ApplicationInfo ai=new ApplicationInfo();ai.packageName="dockreload.app"+n;ai.nonLocalizedLabel="App"+n;
   PackageInfo pi=new PackageInfo();pi.packageName=ai.packageName;pi.applicationInfo=ai;pm.installPackage(pi);
   ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=ai.packageName;ri.activityInfo.applicationInfo=ai;
   pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);}
  c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true).putBoolean("wallForce",true)
   .putString("homeApps","dockreload.app5,dockreload.app6,dockreload.app7").putString("dock","dockreload.app0,dockreload.app1,dockreload.app2,dockreload.app3,dockreload.app4,,,,,").commit();
  new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);BackendSetup.select(c,BackendHandoff.Mode.NORMAL);
  ctl=Robolectric.buildActivity(MainActivity.class).setup().visible();a=ctl.get();
  for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
  a.select("home");layoutRaw();preDraw();Shadows.shadowOf(Looper.getMainLooper()).idle();layoutRaw();
  assertFalse(a.land);assertNull(a.tablet);assertFalse(a.compact());assertEquals(5,a.page.dockRow1.getChildCount());
 }
 @After public void end(){OsdDialog.dismissAll();if(ctl!=null)ctl.pause().stop().destroy();}
 void layoutRaw(){View d=a.getWindow().getDecorView();d.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(851,View.MeasureSpec.EXACTLY));d.layout(0,0,393,851);}
 void preDraw(){for(IconSurface s:a.page.iconSurfaces)s.root().getViewTreeObserver().dispatchOnPreDraw();}
 void stable(){
  assertFalse(a.page.dockOpen);assertEquals(View.GONE,a.page.dockRow2.getVisibility());
  for(int i=0;i<5;i++){View v=a.page.dockRow1.getChildAt(i);assertTrue("normal portrait slot width",v.getWidth()>=78);assertEquals(0,v.getTranslationX(),.01f);assertEquals(0,v.getTranslationY(),.01f);assertEquals(48,((ViewGroup)v).getChildAt(0).getWidth());}
 }
 @Test public void repeatedIdleCancelRetainsViewsAndInvalidatesCache(){
  IconDrag drag=a.icons();IconLayout.State cached=drag.layout();View first=a.page.dockRow1.getChildAt(0);int token=a.page.dock.refresh;
  drag.cancel();drag.cancel();assertSame(first,a.page.dockRow1.getChildAt(0));assertEquals(token,a.page.dock.refresh);
  assertNull(drag.cached);assertNotSame(cached,drag.layout());layoutRaw();preDraw();stable();
 }
 @Test public void homeIntentPauseResumeDoesNotCollapseDock(){
  View first=a.page.dockRow1.getChildAt(0);
  ctl.pause().newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)).resume();
  layoutRaw();preDraw();stable();assertSame(first,a.page.dockRow1.getChildAt(0));
 }
 @Test public void explicitRepeatedReloadSkipsUnlaidOutOrigins(){
  a.page.dock.reload();assertTrue(a.page.dock.capture().isEmpty());
  a.page.dock.reload();layoutRaw();preDraw();stable();
 }
 @Test public void captureAcceptsRealVisualTranslationAndRejectsZeroSize(){
  IconDock dock=a.page.dock;IconLayout.Item item=dock.visible.get(1);View v=dock.view(item.id);v.setTranslationX(13);
  RectF rect=dock.capture().get(item.id);assertNotNull(rect);int[] xy=new int[2];v.getLocationOnScreen(xy);assertEquals(xy[0],rect.left,.01f);
  v.layout(0,0,0,0);assertFalse(dock.capture().containsKey(item.id));dock.springs.clear();
 }
 @Test public void activeDragCancelRestoresModelGhostAndThenIdleCancelIsHarmless(){
  IconDock dock=a.page.dock;View original=dock.slots.get(0);String stored=a.sp.getString("dock","");
  assertTrue(a.icons().begin(a.icons().binding(original),original,true));assertTrue(a.icons().busy());assertNotNull(a.icons().ghost);
  a.icons().moveTo(dock,2);a.icons().cancel();
  assertFalse(a.icons().busy());assertNull(a.icons().draft);assertNull(a.icons().ghost);for(View cell:dock.slots)assertEquals(1,cell.getAlpha(),.01f);assertEquals(stored,a.sp.getString("dock",""));
  View restored=dock.slots.get(0);a.icons().cancel();assertSame(restored,dock.slots.get(0));assertTrue(a.page.dockOpen);layoutRaw();preDraw();
 }
 @Test public void validLaidOutReorderStillAnimatesFromCapturedVisualPosition(){
  IconDock dock=a.page.dock;Map<String,RectF> old=dock.capture();assertEquals(5,old.size());
  IconLayout.State state=a.icons().layout().copy();Collections.swap(state.row(IconLayout.DOCK),0,1);
  a.icons().draft=state;dock.reload();layoutRaw();preDraw();
  View moved=dock.view(state.row(IconLayout.DOCK).get(0).id);assertTrue(Math.abs(moved.getTranslationX())>1);
  assertEquals(old.get(state.row(IconLayout.DOCK).get(0).id).left,IconSurface.visual(moved).left,1f);
 }
 @Test @Config(sdk={21,24}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
 public void legacyRepeatedReloadAndLifecycleKeepNormalGeometry(){
  int[] widths=new int[5];for(int n=0;n<5;n++)widths[n]=a.page.dock.slots.get(n).getWidth();
  a.page.dock.reload();assertTrue(a.page.dock.capture().isEmpty());a.page.dock.reload();layoutRaw();preDraw();
  ctl.pause().newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)).resume();layoutRaw();preDraw();
  // API21's legacy weighted GridLayout fixture has zero-width baseline slots.
  // Assert preservation rather than inventing rendering support in that fixture.
  for(int n=0;n<5;n++){View v=a.page.dock.slots.get(n);assertEquals(widths[n],v.getWidth());assertEquals(0,v.getTranslationX(),.01f);}
  assertFalse(a.page.dockOpen);assertEquals(View.GONE,a.page.dockRow2.getVisibility());
 }
}
