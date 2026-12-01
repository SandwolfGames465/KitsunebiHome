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
    Resources testResources; boolean beforeSizing;
    @Override public Resources getResources(){return testResources==null?super.getResources():testResources;}
    @Override TabletLayout tabletDimensions(){return beforeSizing?null:super.tabletDimensions();}
  }
  TabletActivity a;ActivityController<TabletActivity> controller;
  Context app;
  @Before public void prepare() throws Exception {
    physical(0,0);app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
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
  /** Fixture physical reading; 0 means unusable (fallback to width base), never an accidental mdpi default. */
  void physical(float xdpi,float ydpi){ShadowDisplay d=Shadows.shadowOf(((WindowManager)RuntimeEnvironment.getApplication().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay());d.setXdpi(xdpi);d.setYdpi(ydpi);if(xdpi>0){d.setRealWidth(800);d.setRealHeight(1280);}}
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
    controller=Robolectric.buildActivity(TabletActivity.class);a=controller.get();
    a.testResources=resources(sw,density,land,width,height,1);a.beforeSizing=before;
    controller.setup().visible();drain();a.select("apps");layout(width,height);
  }
  void drain() throws Exception {for(int n=0;n<4;n++){a.catalog().worker.submit(()->{}).get(15,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}}
  void layout(int width,int height){View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,height);}
  void stop(){if(controller!=null){controller.pause().stop().destroy();a.h.removeCallbacksAndMessages(null);controller=null;a=null;}}
  @After public void after(){stop();}
  RecyclerView grid(){for(IconSurface surface:a.page.iconSurfaces)if(surface instanceof IconGrid)return ((IconGrid)surface).rv;throw new AssertionError("grid missing");}
  LinearLayout firstCell(){return (LinearLayout)((ViewGroup)grid().getChildAt(0)).getChildAt(0);}
  @Test public void exactWidthAndActualDensityBoundaries(){
    for(int sw:new int[]{475,476,599,600,699,700,713,800})for(int density:new int[]{160,180,213}){
      int expected=sw<476?0:sw<600?1:sw<700?2:3;
      assertEquals("logical density is never a shortcut",expected,TabletLayout.profile(sw,false));
      assertEquals(0,TabletLayout.profile(sw,true));
    }
    assertEquals(3,TabletLayout.profile(800,false));
    assertEquals(0,TabletLayout.profile(411,false));
    assertEquals(0,TabletLayout.profile(320,false));
  }
  @Test public void realQualifiedDimensionResourcesRespectLowDpiFirst() throws Exception {
    for(int sw:new int[]{476,599,600,699,700,713,800})for(int dpi:new int[]{160,180,213})for(boolean land:new boolean[]{false,true}){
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
    // 800x1280 panel, logical 184dpi gives full short side ~696dp; credible 6.2in/7in/8in readings
    for(Object[] c:new Object[][]{{190f,TabletLayout.HD8},{222f,TabletLayout.FIRE7},{300f,TabletLayout.NONE}}){
      physical((Float)c[0],(Float)c[0]);
      start(699,184,false,800,1280,false);
      int want=Build.VERSION.SDK_INT>=23&&(Float)c[0]>190f?TabletLayout.HD8/*Robolectric Display.Mode stays at qualifier size, mismatch must fall back*/:(Integer)c[1];assertEquals(want,a.tablet==null?0:a.tablet.profile);stop();
    }
    physical(300f,300f);start(713,180,false,800,1280,false);assertEquals(TabletLayout.HD10,a.tablet.profile);stop();
  }
  @Test public void tvModeAndHardwareNeverOptIn() throws Exception {
    start(713,180,false,800,1280,false);
    Configuration config=new Configuration(a.getResources().getConfiguration());
    config.uiMode=Configuration.UI_MODE_TYPE_TELEVISION;a.getResources().updateConfiguration(config,a.getResources().getDisplayMetrics());a.onConfigurationChanged(config);
    assertNull(a.tablet);assertEquals(a.dp(48),((ViewGroup)a.cell(a.allApps.get(0),0)).getChildAt(0).getLayoutParams().width);
    config.uiMode=Configuration.UI_MODE_TYPE_NORMAL;a.getResources().updateConfiguration(config,a.getResources().getDisplayMetrics());
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TELEVISION,true);a.onConfigurationChanged(config);assertNull(a.tablet);
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TELEVISION,false);
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,true);a.onConfigurationChanged(config);assertNotNull(a.tablet);
    stop();start(713,180,true,1280,800,false);assertEquals(TabletLayout.HD10,a.tablet.profile);assertEquals(8,a.homeAppsCols());assertEquals(a.dp(64),firstCell().getChildAt(0).getWidth());
  }
  @Test public void dpChangesRebuildBothActiveAndDetachedHome() throws Exception {
    start(713,180,false,800,1280,false);assertEquals(TabletLayout.HD10,a.tablet.profile);
    a.select("home");PageRecord home=a.page;a.select("apps");assertSame(home,a.retainedHome);
    a.testResources=resources(600,213,false,800,1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());drain();layout(800,1280);
    assertTrue(home.destroyed);assertNull(a.retainedHome);assertEquals(TabletLayout.HD8,a.tablet.profile);assertEquals(a.dp(72),firstCell().getChildAt(0).getWidth());
    a.testResources=resources(713,180,true,1280,800,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(1280,800);
    assertEquals(8,a.homeAppsCols());assertEquals(a.dp(64),firstCell().getChildAt(0).getWidth());assertEquals(a.dp(132),firstCell().getHeight());
    a.testResources=resources(713,180,false,800,1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(800,1280);assertEquals(5,a.homeAppsCols());
    for(int density:new int[]{160,180,213}){
      a.testResources=resources(713,density,false,800,1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(800,1280);
      assertEquals(TabletLayout.HD10,a.tablet.profile);
    }
    for(int sw:new int[]{699,700,713,800,599,476,475}){
      a.testResources=resources(sw,180,false,Math.round(sw*180f/160f),1280,1);a.onConfigurationChanged(a.testResources.getConfiguration());layout(a.getResources().getDisplayMetrics().widthPixels,1280);
      assertEquals(sw<476?0:sw<600?1:sw<700?2:3,a.tablet==null?0:a.tablet.profile);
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
  @Test public void rotationDisagreementAndDensityEchoDiscardPhysicalResult() {
    TabletLayout.Tracker t=new TabletLayout.Tracker();
    float d=(float)(1024/5.1);
    TabletLayout.Sample port=new TabletLayout.Sample(0,1,0,160,600,1024,600,1024,d,d);
    TabletLayout.Sample land=new TabletLayout.Sample(0,1,1,160,1024,600,1024,600,d,d);
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,port,true,t));
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,land,true,t)); // rotation agrees
    TabletLayout.Sample skew=new TabletLayout.Sample(0,1,1,160,1024,600,1024,600,d*1.3f,d*1.15f);
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,skew,true,t));  // >5% axis disagreement
    // OEM echoing logical dpi: x/ydpi track a density change with identical mode
    TabletLayout.Tracker e=new TabletLayout.Tracker();
    assertEquals(TabletLayout.NONE,TabletLayout.profile(600,false,new TabletLayout.Sample(0,7,0,160,600,1024,600,1024,d,d),true,e));
    TabletLayout.Sample echo=new TabletLayout.Sample(0,7,0,200,768,1280,768,1280,d*1.25f,d*1.25f);
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,echo,true,e));
    assertEquals(TabletLayout.HD8,TabletLayout.profile(600,false,new TabletLayout.Sample(0,7,0,160,600,1024,600,1024,d,d),true,e)); // sticky
  }
  @Test public void phoneAppearanceRemainsExactlyTheBaseline() throws Exception {
    for(int sw:new int[]{320,411}){
      start(sw,240,false,Math.round(sw*1.5f),1280,false);assertNull(a.tablet);
      assertEquals(sw==320?4:5,a.homeAppsCols());LinearLayout cell=firstCell();
      assertEquals(a.dp(48),cell.getChildAt(0).getWidth());assertEquals(12*a.getResources().getDisplayMetrics().scaledDensity,((TextView)cell.getChildAt(1)).getTextSize(),0.01f);assertEquals(0,cell.getMinimumHeight());stop();
    }
  }
}
