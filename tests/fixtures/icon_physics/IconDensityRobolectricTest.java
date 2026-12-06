package com.android.cts.kitsunebihome;
import android.app.*;import android.content.pm.*;import android.content.res.*;import android.graphics.*;import android.graphics.drawable.*;import android.os.*;import android.widget.*;import android.view.*;
import java.io.*;import java.util.concurrent.*;
import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;
import org.robolectric.*;import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TabletTestApplication.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconDensityRobolectricTest {
 Application c;Resources r; ApplicationInfo app;
 @Before public void init(){c=RuntimeEnvironment.getApplication();r=c.getResources();app=new ApplicationInfo();app.packageName="fixture.icons";app.sourceDir=System.getProperty("tablet.resourceArchive");}
 int id(String name,String type){int id=r.getIdentifier(name,type,"com.android.cts.kitsunebihome");assertTrue(name,id!=0);return id;}
 Drawable resource(String name,String type,int target,int dpi){return AppIcon.resource(r,app,id(name,type),target,dpi);}
 double contrast(Bitmap b,int y,int from,int to){double sum=0;for(int x=from+1;x<to;x++)sum+=Math.abs(Color.red(b.getPixel(x,y))-Color.red(b.getPixel(x-1,y)));return sum/(to-from-1);}
 void save(Bitmap b,String name)throws Exception{String dir=System.getenv("ICON_EVIDENCE_DIR");if(dir==null)return;File d=new File(dir);assertTrue(d.isDirectory()||d.mkdirs());try(FileOutputStream out=new FileOutputStream(new File(d,name+".png"))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}}
 @Test public void highestResourceBeatsDefaultDensityAndHasMeasuredPixelSharpness()throws Exception{
   Drawable source=resource("fixture_icon_density","mipmap",192,160);assertTrue(source instanceof BitmapDrawable);
   Bitmap raw=((BitmapDrawable)source).getBitmap();assertEquals(192,raw.getWidth());
   Bitmap actual=AppIcon.render(source,192);assertEquals(192,actual.getWidth());assertEquals(Bitmap.DENSITY_NONE,actual.getDensity());
   double sharp=contrast(actual,96,0,192);assertTrue(sharp>250);
   Bitmap low=((BitmapDrawable)AppIcon.raw(app,"res/mipmap-mdpi-v4/fixture_icon_density.png")).getBitmap();
   Bitmap old=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888);new Canvas(old).drawBitmap(low,null,new Rect(0,0,192,192),new Paint(Paint.FILTER_BITMAP_FLAG));
   double oldSharp=contrast(old,96,0,192);assertTrue(oldSharp<sharp/2);
   System.out.println("ICON_EVIDENCE fixture.icons density 160 target192 source192 xxxhdpi640 adjacentContrast="+sharp+" oldUpscale="+oldSharp);
   save(actual,"density-192");save(old,"old-upscale-48-to192");
 }
 @Test public void tinyNodpiBitmapStaysIntrinsicAndCenteredInUnchangedSlot()throws Exception{
   Drawable source=resource("fixture_icon_tiny","drawable",192,480);assertEquals(24,((BitmapDrawable)source).getBitmap().getWidth());
   Bitmap b=AppIcon.render(source,192);assertEquals(192,b.getWidth());assertEquals(0,Color.alpha(b.getPixel(83,96)));assertEquals(255,Color.alpha(b.getPixel(84,96)));assertEquals(255,Color.alpha(b.getPixel(107,96)));assertEquals(0,Color.alpha(b.getPixel(108,96)));
   assertTrue(contrast(b,96,84,108)>250);System.out.println("ICON_EVIDENCE fixture.icons tiny nodpi target192 source24 drawn24 centered84 no-upscale contrast="+contrast(b,96,84,108));save(b,"tiny-centered");
 }
 @Test public void vectorAndAdaptiveRenderDirectlyAtTargetPixels()throws Exception{
   for(int size:new int[]{144,288}){
     Drawable v=resource("fixture_icon_vector","drawable",size,480);assertTrue(v instanceof VectorDrawable);Bitmap b=AppIcon.render(v,size);assertEquals(Color.WHITE,b.getPixel(size/2-1,size/2));assertEquals(Color.BLACK,b.getPixel(size/2,size/2));save(b,"vector-"+size);
     Drawable a=resource("fixture_icon_adaptive","drawable",size,480);assertTrue(a instanceof AdaptiveIconDrawable);Bitmap rendered=AppIcon.render(a,size);assertEquals(size,rendered.getWidth());assertEquals(Color.WHITE,rendered.getPixel(size/2-1,size/2));assertEquals(Color.BLACK,rendered.getPixel(size/2,size/2));save(rendered,"adaptive-"+size);
     System.out.println("ICON_EVIDENCE fixture.icons vector+adaptive target="+size+" direct raster, centerEdge=255");
   }
 }
 @Test public void adaptiveBitmapForegroundIsNotUpscaled()throws Exception{
   Drawable source=resource("fixture_icon_adaptive_tiny","drawable",192,480);assertTrue(source instanceof AdaptiveIconDrawable);
   assertEquals(24,((BitmapDrawable)((AdaptiveIconDrawable)source).getForeground()).getBitmap().getWidth());
   Bitmap b=AppIcon.render(source,192);
   System.out.println("adaptive bg="+Integer.toHexString(b.getPixel(50,96))+" first="+Integer.toHexString(b.getPixel(84,96))+" last="+Integer.toHexString(b.getPixel(107,96)));
   assertEquals(Color.GREEN,b.getPixel(83,96));assertEquals(Color.GREEN,b.getPixel(108,96));
   Bitmap raw=((BitmapDrawable)((AdaptiveIconDrawable)source).getForeground()).getBitmap();
   for(int y=0;y<24;y++)for(int x=0;x<24;x++)assertEquals(raw.getPixel(x,y),b.getPixel(84+x,84+y));
   save(b,"adaptive-tiny-centered");
 }
 @Test public void nodpiAndDensitySelectionDoNotUpscaleAtHigherPhysicalDpi()throws Exception{
   for(int dpi:new int[]{160,320,480,640}){
     Drawable d=resource("fixture_icon_density","mipmap",288,dpi);assertEquals(192,((BitmapDrawable)d).getBitmap().getWidth());
     Bitmap b=AppIcon.render(d,288);assertEquals(0,Color.alpha(b.getPixel(47,144)));assertEquals(255,Color.alpha(b.getPixel(48,144)));assertEquals(255,Color.alpha(b.getPixel(239,144)));assertEquals(0,Color.alpha(b.getPixel(240,144)));
   }
 }
 @Test public void alternateDensityScanDoesNotSelectIncompatibleResourceQualifiers(){
   assertTrue(AppIcon.densityOnlyDirectory("res/mipmap-xxxhdpi-v26/icon.png"));assertTrue(AppIcon.densityOnlyDirectory("res/drawable-nodpi/icon.png"));
   assertFalse(AppIcon.densityOnlyDirectory("res/mipmap-night-xxxhdpi/icon.png"));assertFalse(AppIcon.densityOnlyDirectory("res/mipmap-land/icon.png"));
   assertFalse(AppIcon.densityOnlyDirectory("res/drawable-fr/icon.png"));assertFalse(AppIcon.densityOnlyDirectory("res/drawable-anydpi-v99/icon.png"));
 }
 @Test public void layoutChangesRebindTargetWithoutAnotherMetadataScan()throws Exception{
   AppCatalog cache=new AppCatalog(c,()->{});ApplicationInfo info=new ApplicationInfo();info.packageName="synthetic.resize";
   ImageView image=new ImageView(c);image.setLayoutParams(new android.widget.LinearLayout.LayoutParams(288,288));cache.bind(image,info);image.layout(0,0,288,288);
   image.setLayoutParams(new android.widget.LinearLayout.LayoutParams(144,144));image.layout(0,0,144,144);
   cache.worker.submit(()->{}).get(10,TimeUnit.SECONDS);cache.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals(2,cache.iconLoads);assertEquals(0,cache.scans);assertEquals(144,((BitmapDrawable)image.getDrawable()).getBitmap().getWidth());cache.close();
 }
 @Test public void cacheKeysUseActualSlotPixelsAndResizeCannotPublishStaleRaster()throws Exception{
   AppCatalog cache=new AppCatalog(c,()->{});ApplicationInfo info=new ApplicationInfo();info.packageName="synthetic.test";
   ImageView image=new ImageView(c);image.setLayoutParams(new android.widget.LinearLayout.LayoutParams(288,288));cache.bind(image,info);assertEquals(288,cache.iconSize(image));
   image.setLayoutParams(new android.widget.LinearLayout.LayoutParams(144,144));cache.bind(image,info);
   cache.worker.submit(()->{}).get(10,TimeUnit.SECONDS);cache.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals(144,((BitmapDrawable)image.getDrawable()).getBitmap().getWidth());assertEquals(ImageView.ScaleType.CENTER,image.getScaleType());assertEquals(2,cache.iconLoads);
   cache.bind(image,info);assertEquals(2,cache.iconLoads);assertNotEquals(cache.iconKey(info.packageName,144),cache.iconKey(info.packageName,288));cache.close();
 }
 @Test public void newPhoneSlotsKeepTinyArtworkIntrinsicAtEveryPreviewSize() throws Exception {
   Drawable source=resource("fixture_icon_tiny","drawable",165,440);
   for(int size:new int[]{90,105,165}){
     Bitmap b=AppIcon.render(source,size);int first=(size-24)/2;
     assertEquals(size,b.getWidth());int min=size,max=-1;
     for(int x=0;x<size;x++)if(Color.alpha(b.getPixel(x,size/2))>0){min=Math.min(min,x);max=x;}
     double coverage=0;for(int x=0;x<size;x++)coverage+=Color.alpha(b.getPixel(x,size/2))/255.0;
     assertEquals("intrinsic 24px coverage, odd centers have two half-alpha edges",24,coverage,.02);
     assertEquals(24+size%2,max-min+1);
     assertEquals(first,min);
   }
 }
}
