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
import android.content.res.Configuration;
import androidx.recyclerview.widget.RecyclerView;

/** Matched baseline/HEAD native previews. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={30},manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SideDockPreviewRobolectricTest {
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
  @After public void after(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();AeroWallpaperCache.resetForTest();}
  void layout(){android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();View d=a.getWindow().getDecorView();d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(m.heightPixels,View.MeasureSpec.EXACTLY));d.layout(0,0,m.widthPixels,m.heightPixels);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
  Rect screen(View v){int[] p=new Frame().p;v.getLocationOnScreen(p);return new Rect(p[0],p[1],p[0]+v.getWidth(),p[1]+v.getHeight());}
  static class Frame{int[] p=new int[2];}
  Object fld(String n){try{java.lang.reflect.Field f=MainActivity.class.getDeclaredField(n);f.setAccessible(true);return f.get(a);}catch(Exception e){return null;}}
  @SuppressWarnings("unchecked") void shoot(String name,String side,String tag)throws Exception{
    if(controller!=null){controller.pause().stop().destroy();controller=null;}
    start(side);
    int expected=name.equals("onn713")?TabletLayout.HD10:name.equals("small476")?TabletLayout.FIRE7:TabletLayout.NONE;
    assertEquals("preview fixture must exercise its named size class",expected,a.tablet==null?TabletLayout.NONE:a.tablet.profile);
    a.sp.edit().putString("dock","x.app4,x.app5,x.app6,x.app7,x.app8,x.app9,x.app10,x.app11,x.app12").commit();a.reloadFromPrefs();layout();
    android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();View sh=(View)fld("shell");View src=sh!=null?sh:a.root;
    Bitmap b=Bitmap.createBitmap(m.widthPixels,m.heightPixels,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff243547);src.draw(c);
    java.io.File fallback=new java.io.File(System.getProperty("tablet.previewDir",System.getProperty("java.io.tmpdir")),"side-dock");
    java.io.File dir=new java.io.File(System.getProperty("preview.dir",fallback.getPath()));assertTrue(dir.isDirectory()||dir.mkdirs());
    try(java.io.FileOutputStream o=new java.io.FileOutputStream(new java.io.File(dir,name+"-"+side+"-"+tag+".png"))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,o));}b.recycle();
    String info=name+" "+side+" "+tag+" dm="+m.widthPixels+"x"+m.heightPixels+" uiMode="+(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)+"";
    try{java.lang.reflect.Field df=PageRecord.class.getDeclaredField("dock");df.setAccessible(true);Object dk=df.get(a.page);java.util.List<View> sl=(java.util.List<View>)dk.getClass().getDeclaredField("slots").get(dk);View s0=sl.get(0);Rect r=screen(s0);
      java.lang.reflect.Field sf=PageRecord.class.getDeclaredField("dockScroll");sf.setAccessible(true);android.widget.ScrollView sc=(android.widget.ScrollView)sf.get(a.page);info+=" slot0="+r+" scrollY="+(sc!=null?sc.getScrollY():-1)+" transY="+s0.getTranslationY()+" focused="+s0.isFocused()+" shellPad="+(sh!=null?sh.getPaddingTop():-1);}catch(Exception e){info+=" (no side dock: "+e.getClass().getSimpleName()+")";}
    java.nio.file.Files.write(new java.io.File(dir,"info.txt").toPath(),(info+"\n").getBytes(),java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
  }
  void both(String n,String t)throws Exception{shoot(n,"right",t);shoot(n,"left",t);}
  @Test @Config(qualifiers="w569dp-h320dp-land-hdpi") public void phone320()throws Exception{both("phone320","p");}
  @Test @Config(qualifiers="w960dp-h540dp-land-television-xhdpi") public void tv()throws Exception{both("tv","t");}
  @Test @Config(qualifiers="sw713dp-w1138dp-h711dp-land-180dpi") public void onn713()throws Exception{both("onn713","o");}
  @Test @Config(qualifiers="sw476dp-w760dp-h476dp-land-213dpi") public void small476()throws Exception{both("small476","s");}
}
