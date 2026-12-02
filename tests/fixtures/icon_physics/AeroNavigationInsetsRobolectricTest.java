package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import java.util.*;

/** Real launcher/dock/overlay. Insets are delivered to the existing fitted root, not faked in the glass. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class AeroNavigationInsetsRobolectricTest {
  ActivityController<MainActivity> controller; MainActivity a;
  @Before public void before() throws Exception {
    ShadowSettings.setCanDrawOverlays(true);
    Context app=RuntimeEnvironment.getApplication();
    Bitmap wallpaper=Bitmap.createBitmap(32,64,Bitmap.Config.ARGB_8888);wallpaper.eraseColor(0xff206090);
    try(java.io.OutputStream out=new java.io.FileOutputStream(new java.io.File(app.getFilesDir(),"launcher-wallpaper"))){wallpaper.compress(Bitmap.CompressFormat.PNG,100,out);}wallpaper.recycle();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
      .putBoolean("wallForce",true).putLong("wallVersion",1).putBoolean("dataHidden",true).putString("homeApps","").putString("dock",",,,,,,").commit();
    new UpdaterStore(app).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    AeroWallpaperCache.resetForTest();
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
    layout();
  }
  @After public void after(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();AeroWallpaperCache.resetForTest();}
  void layout(){android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();View d=a.getWindow().getDecorView();d.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(m.heightPixels,View.MeasureSpec.EXACTLY));d.layout(0,0,m.widthPixels,m.heightPixels);}
  AeroDockBackground glass(){return (AeroDockBackground)(a.dockGlassHost()).getBackground();}
  void insets(int l,int r,int b){a.insetRoot().dispatchApplyWindowInsets(new WindowInsets(new Rect(l,0,r,b)));layout();assertEquals(l,a.insetRoot().getPaddingLeft());assertEquals(r,a.insetRoot().getPaddingRight());assertEquals(b,a.insetRoot().getPaddingBottom());glass().insets.onPreDraw();}
  Rect screen(View v){int[] p=new int[2];v.getLocationOnScreen(p);return new Rect(p[0],p[1],p[0]+v.getWidth(),p[1]+v.getHeight());}
  ArrayList<Rect> cells(){ArrayList<Rect> v=new ArrayList<>();for(int i=0;i<a.dockRow1.getChildCount();i++)v.add(screen(a.dockRow1.getChildAt(i)));return v;}
  void settle()throws Exception{for(int i=0;i<3;i++){assertTrue(AeroWallpaperCache.get().awaitIdle(10000));Shadows.shadowOf(Looper.getMainLooper()).idle();}}

  @Test public void bottomThreeButtonAndGestureInsetsReachEdgeWithoutMovingCells(){
    for(int b:new int[]{48,16}) {
      insets(0,0,b);AeroDockInsets extension=glass().insets;
      assertEquals(new Rect(0,a.insetRoot().getHeight()-b,a.insetRoot().getWidth(),a.insetRoot().getHeight()),extension.bottom);
      assertTrue(extension.left.isEmpty());assertTrue(extension.right.isEmpty());
      ArrayList<Rect> before=cells();Rect row=screen(a.dockRow1);
      for(int n=0;n<5;n++)extension.onPreDraw();
      assertEquals(before,cells());assertEquals(row,screen(a.dockRow1));
      assertTrue("icons stay above the reserved inset",row.bottom<=a.insetRoot().getHeight()-b);
      assertFalse(a.insetRoot().hasOnClickListeners());
    }
  }
  @Test @Config(qualifiers="w360dp-h640dp-port-mdpi") public void portraitBottomNavigationUsesSameReservedContentBounds(){bottomThreeButtonAndGestureInsetsReachEdgeWithoutMovingCells();}
  @Test public void landscapeRightAndLeftNavigationUseSameDockTopAndNeverTouchContent(){
    for(boolean right:new boolean[]{true,false}) {
      insets(right?0:48,right?48:0,0);AeroDockInsets extension=glass().insets;
      Rect strip=right?extension.right:extension.left;
      int[] p=new int[2];a.insetRoot().getLocationOnScreen(p);
      assertEquals(new Rect(right?a.insetRoot().getWidth()-48:0,screen(a.dockGlassHost()).top-p[1],right?a.insetRoot().getWidth():48,a.insetRoot().getHeight()),strip);
      assertTrue(extension.bottom.isEmpty());assertTrue((right?extension.left:extension.right).isEmpty());
      Rect row=screen(a.dockRow1);assertTrue(row.left>=p[0]+a.insetRoot().getPaddingLeft());assertTrue(row.right<=p[0]+a.insetRoot().getWidth()-a.insetRoot().getPaddingRight());
    }
  }
  @Implements(android.app.WallpaperManager.class)
  public static class ReadableWallpaper extends ShadowWallpaperManager {
    @Implementation protected android.graphics.drawable.Drawable getDrawable(){return new android.graphics.drawable.ColorDrawable(0xff206090);}
  }
  @Test @Config(shadows=ReadableWallpaper.class) public void cachedCropUsesActualInsetScreenRectAndNeverReblurs()throws Exception {
    a.sp.edit().putBoolean("wallForce",false).commit();a.wallpaper.refresh(true);glass().ensure();
    insets(0,0,48);settle();AeroDockBackground g=glass();int runs=AeroWallpaperCache.get().blurRuns.get();
    assertNotNull("same published wallpaper as the dock",AeroWallpaperCache.get().snapshot(g.key()));
    Bitmap bitmap=Bitmap.createBitmap(360,640,Bitmap.Config.ARGB_8888);g.insets.draw(new Canvas(bitmap));
    int[] loc=new int[2];a.insetRoot().getLocationOnScreen(loc);Rect r=g.insets.bottom;
    android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();
    assertArrayEquals(AeroMath.source(loc[0]+r.left,loc[1]+r.top,loc[0]+r.right,loc[1]+r.bottom,m.widthPixels,m.heightPixels),g.lastInsetSource);
    for(int i=0;i<5;i++){g.insets.onPreDraw();g.insets.draw(new Canvas(bitmap));}
    assertEquals(runs,AeroWallpaperCache.get().blurRuns.get());
    insets(0,48,0);g.insets.draw(new Canvas(bitmap));assertEquals(runs,AeroWallpaperCache.get().blurRuns.get());bitmap.recycle();
  }
  // This sandbox cannot execute the native graphics library from tmpfs. Check the real
  // root/overlay draw commands here rather than pretending LEGACY Canvas renders pixels.
  @Test @Config(shadows=ReadableWallpaper.class)
  public void rootOverlayActuallyDrawsInsetWithSameCachedCropAndNoExtraHighlight()throws Exception {
    a.sp.edit().putBoolean("wallForce",false).commit();a.wallpaper.refresh(true);glass().ensure();insets(0,0,48);settle();
    AeroDockBackground g=glass();assertNotNull(AeroWallpaperCache.get().snapshot(g.key()));
    Bitmap bitmap=Bitmap.createBitmap(a.insetRoot().getWidth(),a.insetRoot().getHeight(),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);
    a.insetRoot().draw(canvas);Rect r=g.insets.bottom;ShadowCanvas shadow=Shadows.shadowOf(canvas);int tint=0;
    for(int i=0;i<shadow.getRectPaintHistoryCount();i++){
      ShadowCanvas.RectPaintHistoryEvent event=shadow.getDrawnRect(i);
      if(event.paint.getColor()==AeroDockBackground.EDGE_LIGHT)assertFalse("no duplicate highlight in navigation padding",RectF.intersects(event.rect,new RectF(r)));
      if(event.rect.equals(new RectF(r))){assertEquals("only cached crop tint, no extra top highlight",AeroDockBackground.TINT,event.paint.getColor());tint++;}
    }
    assertEquals("root draws the inset overlay exactly once",1,tint);assertNotNull("cached bitmap blit accompanies tint",g.lastInsetSource);bitmap.recycle();
  }
  @Test public void pagingTranslationAndClosedRowsKeepExtensionAlignedAndOldPagesDetach(){
    insets(0,0,48);AeroDockInsets old=glass().insets;Rect row=screen(a.dockRow1);
    a.page.view.setTranslationX(-120);old.onPreDraw();assertEquals(Math.min(a.insetRoot().getWidth(),screen(a.dockGlassHost()).right-screen(a.root).left),old.bottom.right);assertEquals(0,old.bottom.left);
    a.page.view.setTranslationX(0);old.onPreDraw();assertEquals(a.insetRoot().getWidth(),old.bottom.right);
    assertEquals(row,screen(a.dockRow1));
    a.select("apps");assertTrue("detached pages remove overlay",old.bottom.isEmpty());assertTrue(old.left.isEmpty());assertTrue(old.right.isEmpty());
  }
  @Test public void immersiveZeroInsetsAndHiddenOrDisabledGlassDrawNothing(){
    insets(0,0,48);AeroDockInsets old=glass().insets;
    insets(0,0,0);assertTrue(old.bottom.isEmpty());assertTrue(old.left.isEmpty());assertTrue(old.right.isEmpty());
    insets(0,0,48);a.sp.edit().putBoolean(AeroDockBackground.KEY,false).commit();old.onPreDraw();assertTrue(old.bottom.isEmpty());
    a.sp.edit().putBoolean(AeroDockBackground.KEY,true).commit();old.onPreDraw();assertFalse(old.bottom.isEmpty());
    (a.dockGlassHost()).setVisibility(View.INVISIBLE);old.onPreDraw();assertTrue(old.bottom.isEmpty());
  }
  @Test public void combinedSideAndBottomInsetsNeverDoubleTintCorners(){
    insets(48,48,24);AeroDockInsets extension=glass().insets;
    assertEquals(0,extension.bottom.left);assertEquals(a.insetRoot().getWidth(),extension.bottom.right);
    assertEquals(extension.bottom.top,extension.left.bottom);assertEquals(extension.bottom.top,extension.right.bottom);
    assertFalse(Rect.intersects(extension.bottom,extension.left));assertFalse(Rect.intersects(extension.bottom,extension.right));
    assertEquals(48,extension.left.width());assertEquals(48,extension.right.width());
  }
  @Test public void overlayAddsNoViewsAndLeavesDockCellsExactlyAtFlatBaseline(){
    insets(0,48,0);ArrayList<Rect> withGlass=cells();int children=((ViewGroup)a.insetRoot()).getChildCount();
    for(int i=0;i<4;i++)glass().insets.onPreDraw();assertEquals(children,((ViewGroup)a.insetRoot()).getChildCount());
    a.sp.edit().putBoolean(AeroDockBackground.KEY,false).commit();a.select("home");layout();
    assertEquals(withGlass,cells());assertEquals(children,((ViewGroup)a.insetRoot()).getChildCount());
  }
}
