package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.*;
import android.os.Looper;
import android.view.*;
import androidx.recyclerview.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="sw360dp-w360dp-h640dp-port-xhdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhoneRowsRobolectricTest {
 ActivityController<? extends MainActivity> controller;MainActivity a;
 int w=720,h=1280;
 @Before public void prepare() throws Exception {
  Context c=RuntimeEnvironment.getApplication();StringBuilder favorites=new StringBuilder();
  ShadowPackageManager pm=Shadows.shadowOf(c.getPackageManager());
  for(int n=0;n<60;n++){
   String pkg="rows.app"+n;if(n>0)favorites.append(',');favorites.append(pkg);
   ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.nonLocalizedLabel="Row "+n;
   PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
   ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;
   pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
  }
  c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true)
   .putBoolean("hideDock",true).putBoolean("widgetButtons",false).putString("homeApps",favorites.toString()).commit();
  new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);BackendSetup.select(c,BackendHandoff.Mode.NORMAL);
 }
 void start(int height) throws Exception {
  h=height;RuntimeEnvironment.setQualifiers("sw"+(w/2)+"dp-w"+(w/2)+"dp-h"+(height/2)+"dp-port-xhdpi");Display d=((WindowManager)RuntimeEnvironment.getApplication().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
  Shadows.shadowOf(d).setWidth(w);Shadows.shadowOf(d).setHeight(h);Shadows.shadowOf(d).setRealWidth(w);Shadows.shadowOf(d).setRealHeight(h);
  controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
  for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
 }
 @After public void stop(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();}
 void layout(){for(int pass=0;pass<3;pass++){View v=a.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h);Shadows.shadowOf(Looper.getMainLooper()).idle();}}
 IconGrid grid(String page){a.select(page);layout();for(IconSurface s:a.page.iconSurfaces)if(s instanceof IconGrid && page.equals(s.container))return (IconGrid)s;throw new AssertionError(page);}
 void geometry(String page,int rows){
  IconGrid g=grid(page);assertEquals(4,g.lm.getSpanCount());assertEquals(rows,PhoneGridRows.from(a));
  // Home's optional widget header keeps its existing natural size and scrolling behavior.
  g.lm.scrollToPositionWithOffset(g.headerCount(),0);layout();
  cells(g,rows);
 }
 void cells(IconGrid g,int rows){
  int available=g.rv.getHeight()-g.rv.getPaddingTop()-g.rv.getPaddingBottom();int sum=0;
  for(int row=0;row<rows;row++){
   View v=g.lm.findViewByPosition(g.headerCount()+row*g.lm.getSpanCount());assertNotNull(g.container+" row "+row+" children="+g.rv.getChildCount()+" first="+g.lm.findFirstVisibleItemPosition()+" last="+g.lm.findLastVisibleItemPosition()+" items="+g.adapter.getItemCount(),v);
   assertEquals(g.container+" avail="+available+" measured="+g.rv.getMeasuredHeight()+" lm="+g.lm.getHeight()+" padding="+g.rv.getPaddingTop()+","+g.rv.getPaddingBottom()+" phone="+PhoneGridRows.from(a)+" row="+row,available/rows+(row<available%rows?1:0),v.getHeight());sum+=v.getHeight();
  }
  assertEquals(available,sum);
 }
 @Test public void exactThresholdsAndInvalidGeometry(){
  assertEquals(4,PhoneGridRows.count(1000,1889));assertEquals(5,PhoneGridRows.count(1000,1890));
  assertEquals(5,PhoneGridRows.count(1000,2079));assertEquals(6,PhoneGridRows.count(1000,2080));
  assertEquals(6,PhoneGridRows.count(1000,4000));assertEquals(0,PhoneGridRows.count(0,640));assertEquals(0,PhoneGridRows.count(1280,720));
 }
 @Test public void sixteenByNineAppsAndHomeHaveFourRows() throws Exception {start(1280);geometry("apps",4);geometry("home",4);}
 @Test public void eighteenByNineAppsAndHomeHaveFiveRows() throws Exception {start(1440);geometry("apps",5);geometry("home",5);}
 @Test public void tallAppsAndHomeHaveSixRowsAndResizeWithInsets() throws Exception {
  start(1560);geometry("apps",6);geometry("home",6);IconGrid g=grid("apps");g.rv.setPadding(g.rv.getPaddingLeft(),23,g.rv.getPaddingRight(),37);g.rv.requestLayout();g.lm.scrollToPositionWithOffset(g.headerCount(),0);layout();cells(g,6);
  int oldHeight=g.rv.getHeight();View parent=(View)g.rv.getParent();
  parent.setPadding(parent.getPaddingLeft(),parent.getPaddingTop(),parent.getPaddingRight(),parent.getPaddingBottom()+111);
  g.lm.scrollToPositionWithOffset(g.headerCount(),0);layout();
  assertEquals(oldHeight-111,g.rv.getHeight());cells(g,6);
 }
 @Test public void widePhoneHasFourColumns() throws Exception {w=822;start(1782);geometry("apps",6);geometry("home",6);}
 @Test public void tabletAndFlipStayOutOfPhonePolicy(){
  RuntimeEnvironment.setQualifiers("sw600dp-w600dp-h1024dp-port-mdpi");
  controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
  assertNotNull(a.tablet);assertEquals(0,PhoneGridRows.from(a));assertEquals(5,a.homeAppsCols());stop();controller=null;
  RuntimeEnvironment.setQualifiers("sw240dp-w240dp-h320dp-port-mdpi");
  controller=Robolectric.buildActivity(CompactLayoutRobolectricTest.Flip.class).setup().visible();a=controller.get();
  assertTrue(a.compact());assertEquals(0,PhoneGridRows.from(a));assertEquals(3,a.homeAppsCols());
 }
 @Test public void rotationRebuildsPhoneRowsWithoutChangingLandscape() throws Exception {
  start(1560);geometry("apps",6);
  RuntimeEnvironment.setQualifiers("sw360dp-w780dp-h360dp-land-xhdpi");
  Display d=a.getWindowManager().getDefaultDisplay();ShadowDisplay sd=Shadows.shadowOf(d);
  w=1560;h=720;sd.setWidth(w);sd.setHeight(h);sd.setRealWidth(w);sd.setRealHeight(h);
  a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));layout();
  assertTrue(a.land);assertEquals(0,PhoneGridRows.from(a));assertEquals(7,a.homeAppsCols());
  IconGrid g=grid("apps");View first=g.lm.findViewByPosition(0);assertNotNull(first);
  assertNotEquals((g.rv.getHeight()-g.rv.getPaddingTop()-g.rv.getPaddingBottom())/6,first.getHeight());
  RuntimeEnvironment.setQualifiers("sw360dp-w360dp-h780dp-port-xhdpi");
  w=720;h=1560;sd.setWidth(w);sd.setHeight(h);sd.setRealWidth(w);sd.setRealHeight(h);
  a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));
  geometry("apps",6);geometry("home",6);
 }
 @Test public void landscapeAndTvStayOutOfPhonePolicy() throws Exception {
  start(1560);a.land=true;assertEquals(0,PhoneGridRows.from(a));a.land=false;
  Shadows.shadowOf(a.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,true);assertEquals(0,PhoneGridRows.from(a));
 }
}
