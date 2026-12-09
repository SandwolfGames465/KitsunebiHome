package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,qualifiers="sw600dp-w600dp-h1024dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class TabletSizingRobolectricTest {
  public static class TabletActivity extends MainActivity {
    Resources testResources; boolean beforeSizing; int builds;
    @Override void build(){builds++;super.build();}
    @Override public Resources getResources(){return testResources==null?super.getResources():testResources;}
    @Override TabletLayout tabletDimensions(){return beforeSizing?null:super.tabletDimensions();}
  }
  TabletActivity a;ActivityController<TabletActivity> controller;
  Context app;
  @Before public void prepare() throws Exception {
    TabletLayout.TRACKER.clear();physical(0,0);app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
      .putBoolean("dataHidden",true).putBoolean("tabsCustomized",true).putString("tabs","home,apps,games,files")
      .putString("homeApps","tablet.app00,tablet.app01").putString("dock","tablet.app02").commit();
    new UpdaterStore(app).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
    for(int n=0;n<50;n++){
      String pkg=String.format(java.util.Locale.ROOT,"tablet.app%02d",n);
      ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;
      ai.nonLocalizedLabel=n%3==0?"Long application name "+n:"Application "+n;
      PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";
      ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
  }
  float px,py;int nw,nh;
  Display display(){return ((WindowManager)RuntimeEnvironment.getApplication().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();}
  /** Fixture physical reading; 0 means unusable (fallback to width base), never an accidental mdpi default. */
  void physical(float xdpi,float ydpi){px=xdpi;py=ydpi;nw=800;nh=1280;fixture(false);}
  /** Natural (portrait) panel pixels and dpi to apply for the next start. */
  void phys(float dpi,int w,int h){px=py=dpi;nw=w;nh=h;}
  /** Real Display.Mode matching natural pixels, through supported modes (hidden constructor via reflection). */
  void mode(int w,int h) throws Exception {
    if(Build.VERSION.SDK_INT<23)return;
    java.lang.reflect.Constructor<Display.Mode> k=Display.Mode.class.getDeclaredConstructor(int.class,int.class,int.class,float.class);k.setAccessible(true);
    ShadowDisplayManager.setSupportedModes(display().getDisplayId(),k.newInstance(display().getMode().getModeId(),w,h,60f));
  }
  /** Applies natural panel geometry; xdpi/ydpi stay natural when rotated, as AOSP reports them. */
  void fixture(boolean land){
    ShadowDisplay d=Shadows.shadowOf(display());d.setXdpi(px);d.setYdpi(py);
    if(px>0){d.setRealWidth(land?nh:nw);d.setRealHeight(land?nw:nh);d.setRotation(land?1:0);try{mode(nw,nh);}catch(Exception e){throw new RuntimeException(e);}}
  }
  Resources resources(int sw,int density,boolean land,int width,int height,float font) throws Exception {
    AssetManager assets=AssetManager.class.getDeclaredConstructor().newInstance();
    String archive=System.getProperty("tablet.resourceArchive");
    int cookie=(Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,archive);
    assertTrue("compiled production resource table must load",cookie!=0);
    Configuration c=new Configuration(app.getResources().getConfiguration());
    c.smallestScreenWidthDp=sw;c.screenWidthDp=Math.round(width*160f/density);c.screenHeightDp=Math.round(height*160f/density);
    c.densityDpi=density;c.orientation=land?Configuration.ORIENTATION_LANDSCAPE:Configuration.ORIENTATION_PORTRAIT;
    c.uiMode=Configuration.UI_MODE_TYPE_NORMAL;c.fontScale=font;
    DisplayMetrics dm=new DisplayMetrics();dm.setTo(app.getResources().getDisplayMetrics());
    dm.densityDpi=density;dm.density=density/160f;dm.scaledDensity=dm.density*font;dm.widthPixels=width;dm.heightPixels=height;
    return new Resources(assets,dm,c);
  }
  void start(int sw,int density,boolean land,int width,int height,boolean before) throws Exception {
    fixture(land);controller=Robolectric.buildActivity(TabletActivity.class);a=controller.get();
    a.testResources=resources(sw,density,land,width,height,1);a.beforeSizing=before;
    controller.setup().visible();drain();a.select("apps");layout(width,height);
  }
  void drain() throws Exception {for(int n=0;n<4;n++){a.catalog().worker.submit(()->{}).get(15,TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(15,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}}
  void layout(int width,int height){View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);}
  void stop(){if(controller!=null){controller.pause().stop().destroy();a.h.removeCallbacksAndMessages(null);controller=null;a=null;}}
  @After public void after(){stop();}
  RecyclerView grid(){for(IconSurface surface:a.page.iconSurfaces)if(surface instanceof IconGrid)return ((IconGrid)surface).rv;throw new AssertionError("grid missing");}
  LinearLayout firstCell(){return (LinearLayout)((ViewGroup)grid().getChildAt(0)).getChildAt(0);}
  @Test public void exactWidthAndActualDensityBoundaries(){
    for(int sw:new int[]{464,465,475,476,599,600,699,700,713,800})for(int density:new int[]{160,180,213}){
      int expected=sw<465?0:sw<600?1:sw<700?2:3;
      assertEquals("logical density is never a shortcut",expected,TabletLayout.profile(sw,false));
      assertEquals(0,TabletLayout.profile(sw,true));
    }
    assertEquals(3,TabletLayout.profile(800,false));
    assertEquals(0,TabletLayout.profile(411,false));
    assertEquals(0,TabletLayout.profile(320,false));
  }
  @Test public void realQualifiedDimensionResourcesRespectLowDpiFirst() throws Exception {
    for(int sw:new int[]{465,475,476,599,600,699,700,713,800})for(int dpi:new int[]{160,180,213})for(boolean land:new boolean[]{false,true}){
      int shortSide=Math.round(sw*dpi/160f),longSide=Math.round(sw*dpi/100f);
      start(sw,dpi,land,land?longSide:shortSide,land?shortSide:longSide,false);
      assertNotNull(a.tablet);int icon=sw<700?72:64;int row=sw<600?140:sw<700?128:132;
      assertEquals(a.dp(icon),a.tablet.icon);assertEquals(a.dp(row),a.tablet.row);
      assertEquals(a.dp(sw<600?48:40),a.tablet.search);
      assertEquals(land?8:5,a.homeAppsCols());
      LinearLayout cell=firstCell();assertEquals(a.tablet.icon,cell.getChildAt(0).getWidth());
      assertEquals(a.tablet.row,cell.getHeight());
      assertEquals(a.tablet.label,((TextView)cell.getChildAt(1)).getTextSize(),0.01f);
      stop();
    }
  }
  @Test public void credibleMeasurementsCapBelow700EndToEnd() throws Exception {
    // 800x1280 panel at logical 184dpi (full short side about 696dp): diagonal 1509.4/dpi gives 7.9, 6.8 and 5.0 inches
    for(Object[] c:new Object[][]{{190f,TabletLayout.HD8},{222f,TabletLayout.FIRE7},{300f,TabletLayout.NONE}}){
      TabletLayout.TRACKER.clear();phys((Float)c[0],800,1280);
      start(699,184,false,800,1280,false);
      assertEquals("physical cap really executes on API "+Build.VERSION.SDK_INT,(Integer)c[1],Integer.valueOf(a.tablet==null?0:a.tablet.profile));stop();
    }
    phys(300f,800,1280);start(713,180,false,800,1280,false);assertEquals(TabletLayout.HD10,a.tablet.profile);stop();
  }
  @Test public void rotatedPanelKeepsNaturalDpiEndToEnd() throws Exception {
    phys(222f,800,1280);start(699,184,true,1280,800,false);
    assertEquals(1,display().getRotation()&1);assertEquals(TabletLayout.FIRE7,a.tablet.profile);stop();
  }
  @Test public void modeMismatchFallsBackExplicitly() throws Exception {
    org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT>=23);
    phys(222f,800,1280);fixture(false);mode(1600,2560);
    controller=Robolectric.buildActivity(TabletActivity.class);a=controller.get();a.testResources=resources(699,184,false,800,1280,1);controller.setup().visible();
    assertEquals("mode scaling ambiguity falls back to sw base",TabletLayout.HD8,a.tablet.profile);
  }
  @Test public void legacyGateRequiresRegularActivityOnApi21() throws Exception {
    org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT<23);
    assertNull("non activity context is ambiguous on API21/22",TabletLayout.sample(app,160));
    TabletLayout.Sample full=new TabletLayout.Sample(0,0,0,160,600,1024,0,0,169.55f,169.55f);
    assertEquals(7.0f,TabletLayout.inches(full,600,false),0.05f);
    assertEquals("window much smaller than the panel (split or freeform) is rejected",-1f,TabletLayout.inches(full,520,false),0f);
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(600,false,full,false,new TabletLayout.Tracker()));
  }
  @Test public void displayChangeRebuildsOnlyWhenClassificationChanges() throws Exception {
    phys(300f,800,1280);start(699,184,false,800,1280,false);
    assertNull(a.tablet);LinearLayout oldRoot=a.root;int builds=a.builds;
    // refresh-rate/name style callback: same classification, no rebuild
    Shadows.shadowOf(display()).setName("renamed");drain();
    assertSame(oldRoot,a.root);assertEquals(builds,a.builds);
    // unrelated display
    int other=ShadowDisplayManager.addDisplay("w600dp-h1024dp");drain();
    ShadowDisplayManager.changeDisplay(other,"w700dp-h1024dp");drain();
    assertSame(oldRoot,a.root);assertEquals(builds,a.builds);
    // physical update without any configuration callback
    phys(190f,800,1280);fixture(false);drain();layout(800,1280);
    assertEquals(TabletLayout.HD8,a.tablet.profile);assertNotSame(oldRoot,a.root);assertEquals(builds+1,a.builds);
    LinearLayout newRoot=a.root;drain();assertSame(newRoot,a.root);
    // teardown unregisters the listener
    controller.pause().stop().destroy();int after=a.builds;
    phys(300f,800,1280);fixture(false);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(after,a.builds);
    a.h.removeCallbacksAndMessages(null);controller=null;a=null;
  }
  @Test public void tvModeAndHardwareNeverOptIn() throws Exception {
    start(713,180,false,800,1280,false);
    Configuration config=new Configuration(a.getResources().getConfiguration());
    config.uiMode=Configuration.UI_MODE_TYPE_TELEVISION;a.getResources().updateConfiguration(config,a.getResources().getDisplayMetrics());a.onConfigurationChanged(config);
    assertNull(a.tablet);assertEquals(a.dp(48),((ViewGroup)a.cell(a.allApps.get(0),0)).getChildAt(0).getLayoutParams().width);
    config.uiMode=Configuration.UI_MODE_TYPE_NORMAL;a.getResources().updateConfiguration(config,a.getResources().getDisplayMetrics());
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TELEVISION,true);a.onConfigurationChanged(config);assertNull(a.tablet);
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TELEVISION,false);
    // Approved classifier policy treats leanback as strong TV evidence too.
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,true);a.onConfigurationChanged(config);assertNull(a.tablet);
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,false);
    stop();start(713,180,true,1280,800,false);assertEquals(TabletLayout.HD10,a.tablet.profile);assertEquals(8,a.homeAppsCols());assertEquals(a.dp(64),firstCell().getChildAt(0).getWidth());
  }
  @Test public void dpChangesRebuildBothActiveAndDetachedHome() throws Exception {
    start(713,180,false,800,1280,false);assertEquals(TabletLayout.HD10,a.tablet.profile);
    a.select("home");PageRecord home=a.page;a.select("apps");assertSame(home,a.retainedHome());
    a.testResources=resources(600,213,false,800,1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());drain();layout(800,1280);
    assertTrue(home.destroyed);assertNotSame(home,a.retainedHome());assertEquals(TabletLayout.HD8,a.tablet.profile);assertEquals(a.dp(72),firstCell().getChildAt(0).getWidth());
    a.testResources=resources(713,180,true,1280,800,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(1280,800);
    assertEquals(8,a.homeAppsCols());assertEquals(a.dp(64),firstCell().getChildAt(0).getWidth());assertEquals(a.dp(132),firstCell().getHeight());
    a.testResources=resources(713,180,false,800,1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(800,1280);assertEquals(5,a.homeAppsCols());
    for(int density:new int[]{160,180,213}){
      a.testResources=resources(713,density,false,800,1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(800,1280);
      assertEquals(TabletLayout.HD10,a.tablet.profile);
    }
    for(int sw:new int[]{699,700,713,800,599,476,475,465,464}){
      a.testResources=resources(sw,180,false,Math.round(sw*180f/160f),1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(a.getResources().getDisplayMetrics().widthPixels,1280);
      assertEquals(sw<465?0:sw<600?1:sw<700?2:3,a.tablet==null?0:a.tablet.profile);
    }
  }

  static TabletLayout.Sample smp(int w,int h,int density,float xdpi,float ydpi){return new TabletLayout.Sample(0,1,0,density,w,h,w,h,xdpi,ydpi);}
  static int cls(int sw,TabletLayout.Sample x){return TabletLayout.profile(sw,false,x,true,new TabletLayout.Tracker());}
  @Test public void physicalCeilingOnlyLowersBelow700() {
    // credible 8 inch 1280x800 (about 188.7 ppi) at sw699 is HD8, sw700 and stock Onn sw713 are always HD10
    TabletLayout.Sample eight=smp(800,1280,180,188.7f,188.7f);
    assertEquals(TabletLayout.HD8,cls(699,smp(800,1280,184,188.7f,188.7f)));
    assertEquals(TabletLayout.HD10,cls(713,eight));
    assertEquals(TabletLayout.HD10,cls(700,smp(720,1280,165,200f,200f)));
    // credible 6 inch panel at sw700 stays HD10 (no downgrade at 700+)
    assertEquals(TabletLayout.HD10,cls(700,smp(800,1280,183,(float)(1280/5.0),(float)(1280/5.0))));
    // credible 6 inch at sw600 becomes phone, 7 inch Fire 7, 8 inch stays HD8 at sw699
    assertEquals(TabletLayout.NONE,cls(600,smp(600,1024,160,(float)(1024/5.1),(float)(1024/5.1))));
    assertEquals(TabletLayout.FIRE7,cls(600,smp(600,1024,160,169.55f,169.55f)));
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,160,(float)(1024/6.6),(float)(1024/6.6))));
    // a physical ceiling never promotes the width base
    assertEquals(TabletLayout.FIRE7,cls(520,smp(520,1024,160,110f,110f)));
    assertEquals(TabletLayout.NONE,cls(411,smp(1080,2400,420,300f,300f)));
  }
  @Test public void invalidPhysicalReadingsFallBackToWidthBase() {
    int[] ok=null;
    assertEquals(TabletLayout.HD8,cls(600,null));
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,160,0f,0f)));
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,160,Float.NaN,169f)));
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,160,40f,40f)));
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,160,300f,169f)));        // axis ratio over 1.20
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,160,1200f,1200f)));      // dpi out of range
    assertEquals(TabletLayout.HD8,cls(600,smp(600,1024,0,200f,200f)));          // missing logical density
    assertEquals(TabletLayout.HD8,cls(699,smp(480,800,160,200f,200f)));         // sw exceeds full side by more than tolerance
    assertEquals(TabletLayout.HD8,cls(600,smp(100,100,160,60f,60f)));           // diagonal under 3 inches and sw mismatch
    // mode does not match real metrics (scaling or partition ambiguity)
    TabletLayout.Sample bad=new TabletLayout.Sample(0,1,0,160,600,1024,1200,2048,(float)(1024/5.1),(float)(1024/5.1));
    assertEquals(TabletLayout.HD8,cls(600,bad));
    // logical 160 does not make a sw800 10 inch panel Fire 7
    assertEquals(TabletLayout.HD10,cls(800,smp(800,1280,160,150.9f,150.9f)));
    // equality is not required: Onn 713 versus computed 711 passes the logical check, sw 713 on 711 stays valid
    assertTrue(TabletLayout.inches(smp(800,1280,180,188.7f,188.7f),713,true)>0);
    assertTrue(TabletLayout.inches(smp(800,1280,180,188.7f,188.7f),730,true)<0);
  }
  @Test public void api21PathUsesNoModeAndSampleOnly() {
    TabletLayout.Sample s=new TabletLayout.Sample(0,0,0,160,600,1024,0,0,(float)(1024/5.1),(float)(1024/5.1));
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,s,false,new TabletLayout.Tracker()));
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,s,true,new TabletLayout.Tracker()));
  }
  @Test public void tvAlwaysFirst() {
    assertEquals(0,TabletLayout.profile(800,true,smp(800,1280,160,150.9f,150.9f),true,new TabletLayout.Tracker()));
  }
  /** Natural 600x1024 with unequal axes 200/167 dpi is 6.83in (Fire 7); mis-rotating the dpi would read 6.25in (phone). */
  static TabletLayout.Sample natural(int rotation,float x,float y){
    boolean turn=(rotation&1)==1;
    return new TabletLayout.Sample(0,1,rotation,160,turn?1024:600,turn?600:1024,600,1024,x,y);
  }
  @Test public void asymmetricNaturalDpiNearTierBoundaryAcrossRotations() {
    for(int r=0;r<4;r++)assertEquals("rotation "+r,TabletLayout.FIRE7,cls(600,natural(r,200f,167f)));
    // 7.5in boundary: natural 150/170 is 7.23in Fire 7, while swapping the axes with rotation would read 7.69in and promote to HD 8
    for(int r=0;r<4;r++)assertEquals("rotation "+r,TabletLayout.FIRE7,cls(600,natural(r,150f,170f)));
    TabletLayout.Tracker both=new TabletLayout.Tracker();
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(600,false,natural(0,200f,167f),true,both));
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(600,false,natural(1,200f,167f),true,both));
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(600,false,natural(3,200f,167f),true,both));
  }
  @Test public void genuinelyBadRotationReadingFallsBackAndStays() {
    TabletLayout.Tracker t=new TabletLayout.Tracker();
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(600,false,natural(0,200f,167f),true,t));
    // OEM swaps the dpi axes when rotating: natural axes disagree by about 20%
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,natural(1,167f,200f),true,t));
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,natural(0,200f,167f),true,t));
  }
  @Test public void densityEchoComparesNaturalAxesAndStaysSticky() {
    float d=(float)(1024/5.1);
    TabletLayout.Tracker e=new TabletLayout.Tracker();
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,new TabletLayout.Sample(0,7,0,160,600,1024,600,1024,d,d),true,e));
    // same mode and pixels, logical density up 25% and both axes up 25%: dpi merely echoes the density setting
    TabletLayout.Sample echo=new TabletLayout.Sample(0,7,0,200,600,1024,600,1024,d*1.25f,d*1.25f);
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(476,false,echo,true,e));
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,new TabletLayout.Sample(0,7,0,160,600,1024,600,1024,d,d),true,e));
    // rotated, unequal axes echo
    TabletLayout.Tracker r=new TabletLayout.Tracker();
    TabletLayout.Sample first=new TabletLayout.Sample(0,7,1,160,1024,600,600,1024,200f,167f);
    TabletLayout.Sample second=new TabletLayout.Sample(0,7,1,200,1024,600,600,1024,250f,208.75f);
    assertTrue(r.record(first));assertFalse(r.record(second));
  }
  @Test public void invalidSamplesNeverPoisonLaterValidOnes() {
    TabletLayout.Tracker t=new TabletLayout.Tracker();
    float d=(float)(1024/5.1);
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,Float.NaN,Float.NaN),true,t));
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,0f,0f),true,t));
    assertEquals("invalid to valid recovery",TabletLayout.NONE,TabletLayout.profile(600,false,new TabletLayout.Sample(0,1,1,160,1024,600,600,1024,d,d),true,t));
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,d,d),true,t));
  }
  @Test public void changedModeGeometryWithSameIdIsAnIndependentHistory() {
    TabletLayout.Tracker t=new TabletLayout.Tracker();
    float d=(float)(1024/5.1);
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,new TabletLayout.Sample(0,0,0,160,600,1024,600,1024,d,d),true,t));
    // same id 0 but another natural geometry (pre-23 style id) must not be compared with the first panel
    float e=1509.4f/7.0f;
    assertEquals(TabletLayout.FIRE7,TabletLayout.profile(600,false,new TabletLayout.Sample(0,0,0,160,800,1280,800,1280,e,e),true,t));
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,new TabletLayout.Sample(0,0,0,160,600,1024,600,1024,d,d),true,t));
  }
  @Test public void sampleReadingsMustMatchAcrossModeRotationAndGeometry() {
    TabletLayout.Sample base=new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,169.55f,169.55f);
    assertTrue(base.sameReading(new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,169.55f,169.55f)));
    assertFalse(base.sameReading(new TabletLayout.Sample(0,2,0,160,600,1024,600,1024,169.55f,169.55f)));
    assertFalse(base.sameReading(new TabletLayout.Sample(0,1,1,160,1024,600,600,1024,169.55f,169.55f)));
    assertFalse(base.sameReading(new TabletLayout.Sample(0,1,0,160,720,1280,720,1280,169.55f,169.55f)));
    assertFalse(base.sameReading(new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,170f,169.55f)));
    assertFalse(base.sameReading(null));
  }
  @Test public void portraitPhonePolicyChangesOnlyGridColumnsAndIconSlots() throws Exception {
    for(int sw:new int[]{320,411}){
      start(sw,240,false,Math.round(sw*1.5f),1280,false);assertNull(a.tablet);
      assertEquals(4,a.homeAppsCols());LinearLayout cell=firstCell();
      assertEquals(a.dp(60),cell.getChildAt(0).getWidth());assertEquals(13.5f*a.getResources().getDisplayMetrics().scaledDensity,((TextView)cell.getChildAt(1)).getTextSize(),0.01f);assertEquals(0,cell.getMinimumHeight());stop();
    }
  }
}
