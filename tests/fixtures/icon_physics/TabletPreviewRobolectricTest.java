package com.android.cts.kitsunebihome;

import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.io.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.robolectric.annotation.*;

/** Production hierarchy and native Skia, matched fixture/window sizes, no device-compositor claims. */
@Config(sdk=30)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TabletPreviewRobolectricTest extends TabletSizingRobolectricTest {
  /** Credible natural panel: pixels from the (portrait-normalised) config and dpi from diagonal tenths of an inch. */
  void physicalDiagonal(int[] x){
    int w=Math.min(x[2],x[3]),h=Math.max(x[2],x[3]);
    if(x[5]<=0){phys(0,w,h);return;}
    phys((float)(Math.hypot(w,h)/(x[5]/10.0)),w,h);
  }
  void icons() {
    for(int n=0;n<50;n++){
      Bitmap b=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint paint=new Paint(3);
      paint.setColor(Color.HSVToColor(new float[]{n*37%360,0.66f,0.82f}));c.drawRoundRect(0,0,96,96,17,17,paint);
      paint.setColor(Color.WHITE);paint.setTextSize(36);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextAlign(Paint.Align.CENTER);
      c.drawText(String.valueOf(n+1),48,61,paint);
      int pixels=a.compact()?a.dp(32):a.tablet!=null?a.tablet.icon:a.dp(a.land?56:48);
      Bitmap raster=AppIcon.render(new android.graphics.drawable.BitmapDrawable(null,b),pixels);
      a.catalog().icons.put(a.catalog().iconKey(String.format(java.util.Locale.ROOT,"tablet.app%02d",n),pixels),raster);
    }
    a.select("apps");
  }
  void checkGeometry(int row) {
    RecyclerView rv=grid();LinearLayout cell=firstCell();TextView text=(TextView)cell.getChildAt(1);
    assertTrue(cell.getHeight()>=text.getBottom()+cell.getPaddingBottom());
    assertTrue(cell.getWidth()>=cell.getChildAt(0).getRight()+cell.getPaddingRight());
    assertTrue(text.getHeight()>=text.getLayout().getHeight());
    assertEquals(1,text.getLayout().getLineCount());
    View first=rv.getLayoutManager().findViewByPosition(0),next=rv.getLayoutManager().findViewByPosition(a.homeAppsCols());
    assertNotNull(next);assertEquals(row,next.getTop()-first.getTop());
    int[] root=new int[2],grid=new int[2];a.root.getLocationOnScreen(root);rv.getLocationOnScreen(grid);
    assertTrue(grid[1]>=root[1]+a.root.getPaddingTop());
    assertTrue(grid[1]+rv.getHeight()<=root[1]+a.root.getHeight()-a.root.getPaddingBottom());
  }
  @Test public void matchedBeforeAfterTabletPreviewsAndInsets() throws Exception {
    File folder=new File(System.getProperty("tablet.previewDir"));assertTrue(folder.isDirectory()||folder.mkdirs());
    // sw, logical dpi, width, height, expected profile, physical diagonal inches (0 means no physical reading)
    String[] names={"smalltablet-sw476-213dpi","fire7-sw520-160dpi","fire7-sw600-160dpi","hd8-sw600-213dpi","onn-stock-sw713-180dpi-hd10","hd10-sw800-160dpi","hd10-sw800-mdpi","hd10-sw800-240dpi"};
    int[][] configs={{476,213,634,1067,1,68},{520,160,520,1024,1,70},{600,160,600,1024,1,70},{600,213,800,1280,2,80},{713,180,800,1280,3,80},{800,160,800,1280,3,100},{800,160,800,1280,3,0},{800,240,1200,1920,3,100}};
    for(int i=0;i<configs.length;i++)for(boolean before:new boolean[]{true,false}){
      int[] x=configs[i];physicalDiagonal(x);start(x[0],x[1],false,x[2],x[3],before);icons();if(!before)assertEquals(names[i],x[4],a.tablet.profile);
      // Model the same conventional status/navigation insets for both captures.
      a.root.setPadding(0,a.dp(24),0,a.dp(48));layout(x[2],x[3]);
      if(!before)checkGeometry(a.tablet.row);
      Bitmap b=Bitmap.createBitmap(x[2],x[3],Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);canvas.drawColor(0xff243547);(a.shell!=null?a.shell:a.root).draw(canvas);
      try(FileOutputStream out=new FileOutputStream(new File(folder,names[i]+(before?"-before.png":"-after.png")))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}finally{b.recycle();}
      stop();
    }
  }
  @Test public void phoneAndTvPixelsAreUnchanged() throws Exception {
    int[][] configs={{464,213,632,1067,0},{464,213,1067,632,1},{320,240,480,854,0},{411,240,617,1096,0},{320,240,854,480,1},{411,240,1096,617,1},{713,180,800,1280,2},{600,213,800,1280,2},{713,180,1280,800,3}};
    for(int[] x:configs){
      Bitmap old=null;
      for(boolean before:new boolean[]{true,false}){
        org.robolectric.Shadows.shadowOf(app.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEVISION,x[4]>=2);
        start(x[0],x[1],(x[4]==1||x[4]==3),x[2],x[3],before);assertNull(a.tablet);icons();
        a.root.setPadding(0,a.dp(24),0,a.dp(48));layout(x[2],x[3]);
        Bitmap bitmap=Bitmap.createBitmap(x[2],x[3],Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xff243547);(a.shell!=null?a.shell:a.root).draw(canvas);
        if(before)old=bitmap;
        else {assertTrue("unchanged baseline pixels at sw"+x[0]+" mode "+x[4],old.sameAs(bitmap));old.recycle();bitmap.recycle();}
        stop();
      }
    }
  }
  @Test public void matchedLandscapeTabletPreviewsAndHomeBounds() throws Exception {
    File folder=new File(System.getProperty("tablet.previewDir"));assertTrue(folder.isDirectory()||folder.mkdirs());
    String[] names={"smalltablet-land-sw476-213dpi","fire7-land-sw520-160dpi","fire7-land-sw600-160dpi","hd8-land-sw600-213dpi","onn-land-sw713-180dpi","samsung-land-sw836-240dpi"};
    int[][] configs={{476,213,1067,634,1,68},{520,160,1024,520,1,70},{600,160,1024,600,1,70},{600,213,1280,800,2,80},{713,180,1280,800,3,80},{836,240,2000,1254,3,0}};
    for(int i=0;i<configs.length;i++)for(boolean before:new boolean[]{true,false}){
      int[] x=configs[i];physicalDiagonal(x);start(x[0],x[1],true,x[2],x[3],before);icons();if(!before)assertEquals(names[i],x[4],a.tablet.profile);a.root.setPadding(0,a.dp(24),a.dp(48),0);layout(x[2],x[3]);
      if(!before){assertEquals(8,a.homeAppsCols());checkGeometry(a.tablet.row);}
      writePreview(folder,names[i]+(before?"-before.png":"-after.png"),x[2],x[3]);
      // Home fixture has a real header and five populated dock slots, not fabricated app density.
      a.sp.edit().putBoolean("dataHidden",false).putString("homeApps","tablet.app00,tablet.app01,tablet.app02,tablet.app03")
        .putString("dock","tablet.app04,tablet.app05,tablet.app06,tablet.app07,tablet.app08").commit();
      a.select("home");layout(x[2],x[3]);
      assertNotNull(a.page.favGrid.header);assertNotNull(a.page.dockRow1);
      int[] grid=new int[2],dock=new int[2];a.page.favGrid.rv.getLocationOnScreen(grid);a.page.dockRow1.getLocationOnScreen(dock);
      assertTrue(a.page.dockVertical);assertTrue("side dock beside grid",grid[0]+a.page.favGrid.rv.getWidth()<=dock[0]+1);assertTrue(a.dockHost.getHeight()>=a.root.getHeight());
      assertTrue(a.page.dockRow1.getWidth()<=a.dockHost.getWidth());
      for(int n=0;n<5;n++){
        LinearLayout cell=(LinearLayout)a.page.dockRow1.getChildAt(n);assertTrue(cell.getChildAt(1).getBottom()<=cell.getHeight()-cell.getPaddingBottom());
        assertTrue(cell.getChildAt(0).getRight()<=cell.getWidth()-cell.getPaddingRight());
      }
      writePreview(folder,names[i]+"-home"+(before?"-before.png":"-after.png"),x[2],x[3]);stop();
    }
  }
  void writePreview(File folder,String name,int width,int height) throws Exception {
    Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);canvas.drawColor(0xff243547);(a.shell!=null?a.shell:a.root).draw(canvas);
    try(FileOutputStream out=new FileOutputStream(new File(folder,name))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}finally{b.recycle();}
  }
  @Test public void increasedFontScaleKeepsCellLabelsAndInsetsInsideRows() throws Exception {
    phys(188.7f,800,1280);start(600,213,false,800,1280,false);
    a.testResources=resources(600,213,false,800,1280,1.3f);a.onConfigurationChanged(a.testResources.getConfiguration());drain();icons();a.root.setPadding(0,a.dp(24),0,a.dp(48));layout(800,1280);
    checkGeometry(a.tablet.row);
  }
}
