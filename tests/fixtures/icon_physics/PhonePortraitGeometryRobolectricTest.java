package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="sw320dp-w320dp-h570dp-port-hdpi",
 shadows=LauncherReturnRobolectricTest.Storage.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhonePortraitGeometryRobolectricTest {
 MainActivity a; ActivityController<? extends MainActivity> controller;
 int w=480,h=854;
 @Before public void prepare() throws Exception {
  Context c=RuntimeEnvironment.getApplication();StringBuilder home=new StringBuilder();
  ShadowPackageManager pm=Shadows.shadowOf(c.getPackageManager());
  for(int n=0;n<64;n++){
   String pkg="geometry.app"+n;if(n<8){if(n>0)home.append(',');home.append(pkg);}
   ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.nonLocalizedLabel=n==0?"Android Settings":"Geometry "+n;
   if(n>=32)ai.category=ApplicationInfo.CATEGORY_GAME;
   PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
   ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;
   pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
  }
  c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true)
   .putBoolean("hideDock",false).putBoolean("widgetButtons",false).putBoolean("hideGamesFromApps",false)
   .putString("homeApps",home.toString()).putString("dock","geometry.app0").commit();
  HomeShortcuts.prefs(c).edit().clear().commit();
  new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);BackendSetup.select(c,BackendHandoff.Mode.NORMAL);
 }
 void start() throws Exception { start(MainActivity.class); }
 void start(Class<? extends MainActivity> type) throws Exception {
  Display d=((WindowManager)RuntimeEnvironment.getApplication().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
  ShadowDisplay sd=Shadows.shadowOf(d);sd.setWidth(w);sd.setHeight(h);sd.setRealWidth(w);sd.setRealHeight(h);
  controller=Robolectric.buildActivity(type).setup().visible();a=controller.get();drain();
 }
 void drain() throws Exception {for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}}
 void layout() {
  for(int n=0;n<3;n++){View v=a.getWindow().getDecorView();v.measure(exact(w),exact(h));v.layout(0,0,w,h);Shadows.shadowOf(Looper.getMainLooper()).idle();}
 }
 static int exact(int n){return View.MeasureSpec.makeMeasureSpec(n,View.MeasureSpec.EXACTLY);}
 @After public void stop(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();}
 IconGrid grid(String page) {
  a.select(page);layout();for(IconSurface s:a.page.iconSurfaces)if(s instanceof IconGrid)return (IconGrid)s;
  throw new AssertionError("missing "+page);
 }
 LinearLayout first(IconGrid g){
  g.lm.scrollToPositionWithOffset(g.headerCount(),0);layout();View holder=g.lm.findViewByPosition(g.headerCount());assertNotNull(holder);
  return (LinearLayout)((ViewGroup)holder).getChildAt(0);
 }
 void cell(LinearLayout cell,int size){
  assertTrue(cell instanceof PhonePortraitCell);
  assertEquals(size,cell.getChildAt(0).getMeasuredWidth());assertEquals(size,cell.getChildAt(0).getMeasuredHeight());
  TextView label=(TextView)cell.getChildAt(1);assertEquals(13.5f*a.getResources().getDisplayMetrics().scaledDensity,label.getTextSize(),.01);
  assertEquals(1,label.getMaxLines());assertEquals(android.text.TextUtils.TruncateAt.END,label.getEllipsize());
  assertEquals(a.dp(4),cell.getPaddingLeft());assertEquals(a.dp(4),cell.getPaddingRight());
  assertEquals(a.dp(6),cell.getPaddingTop());assertEquals(a.dp(6),cell.getPaddingBottom());
 }
 GridView games(){
  a.select("games");layout();ViewGroup p=(ViewGroup)a.page.view;View v=p.getChildAt(p.getChildCount()-1);
  assertTrue("Games remains legacy GridView",v instanceof GridView);return (GridView)v;
 }
 void fitted(LinearLayout c) {
  TextView label=(TextView)c.getChildAt(1);
  int fits=Math.min(a.dp(60),Math.min(c.getWidth()-c.getPaddingLeft()-c.getPaddingRight(),c.getHeight()-c.getPaddingTop()-c.getPaddingBottom()-label.getMeasuredHeight()));
  System.out.println("PHONE_ACTUAL cell="+c.getWidth()+"x"+c.getHeight()+" label="+label.getMeasuredHeight()+" slot="+fits+" requested="+a.dp(60));
  cell(c,fits);
 }
 void allRoutes() throws Exception {
  assertTrue(PhonePortraitCell.enabled(a));assertEquals(4,a.homeAppsCols());
  IconGrid apps=grid("apps");assertEquals(4,apps.columns);fitted(first(apps));
  IconGrid home=grid("home");assertEquals(4,home.columns);fitted(first(home));
  GridView games=games();assertEquals(4,games.getNumColumns());assertTrue(games.getChildCount()>0);cell((LinearLayout)games.getChildAt(0),a.dp(60));
  assertNotEquals("Games has natural rows, not Apps row tiers", (games.getHeight()-games.getPaddingTop()-games.getPaddingBottom())/PhoneGridRows.from(a),games.getChildAt(0).getHeight());
  a.sp.edit().putStringSet("folders",new HashSet<String>(Arrays.asList("Study"))).putString("f_Study","geometry.app0,geometry.app1").commit();
  a.openFolder="Study";IconGrid folder=grid("apps");assertEquals(IconLayout.folderKey("Study"),folder.container);assertEquals(4,folder.columns);fitted(first(folder));
 }
 @Test public void m150AllFourRoutesUseReal320dpCells() throws Exception {
  start();allRoutes();LinearLayout c=first(grid("home"));assertEquals(a.dp(68),c.getWidth()-c.getPaddingLeft()-c.getPaddingRight());assertEquals(4,PhoneGridRows.from(a));
 }
 @Test @Config(qualifiers="sw411dp-w411dp-h731dp-port-280dpi") public void j7AllFourRoutesUseMeasuredFit() throws Exception {w=720;h=1280;start();allRoutes();assertEquals(4,PhoneGridRows.from(a));}
 @Test @Config(qualifiers="sw393dp-w393dp-h851dp-port-440dpi") public void modeledXCoverAllFourRoutesUseMeasuredFit() throws Exception {w=1080;h=2340;start();allRoutes();assertEquals(6,PhoneGridRows.from(a));}
 @Test public void exactPreviewPixelMathAndNarrowWidthRecovery() throws Exception {
  start();int[][] cases={{480,854,320,4},{720,1280,411,4},{1080,2340,393,6}};
  for(int[] f:cases){
   float density=(float)f[0]/f[2];a.getResources().getDisplayMetrics().density=density;a.getResources().getDisplayMetrics().scaledDensity=density;
   LinearLayout c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);
   int width=(f[0]-2*a.dp(8))/4, row=(f[1]-a.dp(118)-a.dp(34)-2*a.dp(4))/f[3];
   c.measure(exact(width),exact(row));c.layout(0,0,width,row);cell(c,a.dp(60));
  }
  a.getResources().getDisplayMetrics().density=1;a.getResources().getDisplayMetrics().scaledDensity=1;
  LinearLayout c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);
  c.measure(exact(68),exact(150));assertEquals(60,c.getChildAt(0).getMeasuredWidth());
  c.measure(exact(67),exact(150));assertEquals(59,c.getChildAt(0).getMeasuredWidth());
  c.measure(exact(76),exact(150));assertEquals(60,c.getChildAt(0).getMeasuredWidth());
 }
 @Test public void actualPostInsetWidthAndHeightAloneTriggerFallback() throws Exception {
  start();IconGrid g=grid("apps");int target=a.dp(60);
  g.rv.setPadding(a.dp(80),g.rv.getPaddingTop(),a.dp(80),g.rv.getPaddingBottom());layout();
  LinearLayout c=first(g);assertEquals(c.getWidth()-a.dp(8),c.getChildAt(0).getMeasuredWidth());assertTrue(c.getChildAt(0).getMeasuredWidth()<target);
  g.rv.setPadding(a.dp(8),g.rv.getPaddingTop(),a.dp(8),g.rv.getPaddingBottom());layout();fitted(first(g));
  c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);int row=a.dp(55);c.measure(exact(a.dp(76)),exact(row));
  TextView label=(TextView)c.getChildAt(1);assertEquals(row-a.dp(12)-label.getMeasuredHeight(),c.getChildAt(0).getMeasuredHeight());
  assertEquals(13.5f*a.getResources().getDisplayMetrics().scaledDensity,label.getTextSize(),.01);
 }
 @Test public void pinnedShortcutAndFolderGlyphUseHomeGeometryNotDockGeometry() throws Exception {
  start();String key=HomeShortcuts.stage(a,new JSONObject().put("label","Pinned activity").put("intent",new Intent(Intent.ACTION_VIEW).toUri(Intent.URI_INTENT_SCHEME)));
  a.sp.edit().putString("homeApps",key).putStringSet("folders",new HashSet<String>(Arrays.asList("Study")))
   .putStringSet("pinnedFolders",new HashSet<String>(Arrays.asList("Study"))).putString("f_Study","geometry.app0").commit();
  IconGrid g=grid("home");drain();layout();assertEquals(2,g.visible.size());fitted(first(g));
  View holder=g.lm.findViewByPosition(g.headerCount()+1);assertNotNull(holder);LinearLayout folder=(LinearLayout)((ViewGroup)holder).getChildAt(0);
  fitted(folder);assertTrue(folder.getChildAt(0) instanceof TextView);assertEquals(folder.getChildAt(0).getMeasuredWidth()*2f/3f,((TextView)folder.getChildAt(0)).getTextSize(),.01);
  assertEquals(5,a.dockCols());assertEquals(5,a.dockRow1.getColumnCount());
  LinearLayout dock=(LinearLayout)a.page.dock.slots.get(0);assertFalse(dock instanceof PhonePortraitCell);assertEquals(a.dp(48),dock.getChildAt(0).getLayoutParams().width);
  LinearLayout recent=(LinearLayout)a.cell(a.getApplicationInfo(),a.dp(84));assertFalse(recent instanceof PhonePortraitCell);assertEquals(a.dp(48),recent.getChildAt(0).getLayoutParams().width);
 }
 // Legacy method name is retained for baseline testcase identity. The label is now 13.5sp (measured against Samsung reference, see phonelabel-measure-report.md).
 @Test public void fontScalingNeverShrinksThe12spLabel() throws Exception {
  start();a.getResources().getDisplayMetrics().scaledDensity=3;
  LinearLayout c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);c.measure(exact(a.dp(76)),exact(a.dp(85)));
  TextView t=(TextView)c.getChildAt(1);assertEquals(40.5f,t.getTextSize(),.01);
  assertEquals(Math.min(a.dp(60),a.dp(85)-a.dp(12)-t.getMeasuredHeight()),c.getChildAt(0).getMeasuredHeight());
 }
 @Test @Config(qualifiers="sw600dp-w600dp-h1024dp-port-mdpi") public void tabletKeepsExistingColumnsIconsAndLabels() throws Exception {
  w=600;h=1024;start();assertNotNull(a.tablet);assertFalse(PhonePortraitCell.enabled(a));assertEquals(a.tablet.columns,a.homeAppsCols());
  LinearLayout c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);assertFalse(c instanceof PhonePortraitCell);assertEquals(a.tablet.icon,c.getChildAt(0).getLayoutParams().width);assertEquals(a.tablet.label,((TextView)c.getChildAt(1)).getTextSize(),.01);assertEquals(5,games().getNumColumns());
 }
 @Test @Config(qualifiers="sw240dp-w240dp-h320dp-port-mdpi") public void flipUsesApprovedThreeColumn48PixelCells() throws Exception {
  w=240;h=320;start(CompactLayoutRobolectricTest.Flip.class);assertFalse(PhonePortraitCell.enabled(a));assertEquals(3,a.homeAppsCols());
  LinearLayout c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);assertFalse(c instanceof PhonePortraitCell);assertEquals(48,c.getChildAt(0).getLayoutParams().width);assertEquals(11,((TextView)c.getChildAt(1)).getTextSize(),.01);assertEquals(2,((TextView)c.getChildAt(1)).getMaxLines());assertEquals(5,games().getNumColumns());
 }
 @Test public void forcedPortraitTvKeepsPriorFourColumns48dpAt320dp() throws Exception {
  Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,true);
  start();assertTrue(DevicePresentation.television(a));assertFalse(PhonePortraitCell.enabled(a));assertEquals(4,a.homeAppsCols());
  LinearLayout c=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);assertFalse(c instanceof PhonePortraitCell);assertEquals(a.dp(48),c.getChildAt(0).getLayoutParams().width);assertEquals(5,games().getNumColumns());
 }
 @Test public void rotateBothWaysPreservesLandscapeAndRestoresPhoneGeometry() throws Exception {
  start();fitted(first(grid("home")));
  RuntimeEnvironment.setQualifiers("sw320dp-w570dp-h320dp-land-hdpi");w=854;h=480;
  ShadowDisplay sd=Shadows.shadowOf(a.getWindowManager().getDefaultDisplay());sd.setWidth(w);sd.setHeight(h);sd.setRealWidth(w);sd.setRealHeight(h);
  a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));layout();
  assertFalse(PhonePortraitCell.enabled(a));assertEquals(7,a.homeAppsCols());LinearLayout c=first(grid("apps"));assertFalse(c instanceof PhonePortraitCell);assertEquals(a.dp(56),c.getChildAt(0).getLayoutParams().width);assertEquals(14*a.getResources().getDisplayMetrics().scaledDensity,((TextView)c.getChildAt(1)).getTextSize(),.01);assertEquals(8,games().getNumColumns());
  RuntimeEnvironment.setQualifiers("sw320dp-w320dp-h570dp-port-hdpi");w=480;h=854;sd.setWidth(w);sd.setHeight(h);sd.setRealWidth(w);sd.setRealHeight(h);
  a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));layout();assertEquals(4,a.homeAppsCols());fitted(first(grid("apps")));
 }
 @Test @Config(qualifiers="sw411dp-w411dp-h731dp-port-280dpi") public void forcedPortraitTvAt411dpKeepsFiveColumns() throws Exception {
  w=720;h=1280;Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,true);
  start();assertFalse(PhonePortraitCell.enabled(a));assertEquals(5,a.homeAppsCols());assertEquals(5,games().getNumColumns());
 }
}
