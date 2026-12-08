package com.android.cts.kitsunebihome;

import android.graphics.*;
import android.graphics.drawable.*;
import android.widget.*;
import android.view.*;
import android.app.Activity;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.*;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Actual native draws and atomic files, not a device timing/performance claim. */
@Config(sdk=28,qualifiers="w240dp-h320dp-mdpi",manifest=Config.NONE,shadows=IconDiskCacheRobolectricTest.RealRename.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CachePersistenceRobolectricTest extends IconDiskCacheRobolectricTest {
 final List<ChannelLogoDiskCache> logoStores=new ArrayList<ChannelLogoDiskCache>();
 ChannelLogoDiskCache logo(long bytes,int entries){ChannelLogoDiskCache s=new ChannelLogoDiskCache(context,bytes,entries);logoStores.add(s);return s;}
 @After public void logoCleanup(){for(ChannelLogoDiskCache s:logoStores)s.writer.shutdownNow();LiveGuide.logos.evictAll();try{java.lang.reflect.Field f=ChannelLogoDiskCache.class.getDeclaredField("shared");f.setAccessible(true);f.set(null,null);}catch(Exception ex){throw new AssertionError(ex);}}
 void shareLogo(ChannelLogoDiskCache s)throws Exception{java.lang.reflect.Field f=ChannelLogoDiskCache.class.getDeclaredField("shared");f.setAccessible(true);f.set(null,s);}
 void shareIcon(AppIconDiskCache s)throws Exception{java.lang.reflect.Field f=AppIconDiskCache.class.getDeclaredField("shared");f.setAccessible(true);f.set(null,s);}
 AppIconDiskCache.Key lk(ChannelLogoDiskCache s,String url)throws Exception{return bg(()->s.key(url));}
 void logoFlush(ChannelLogoDiskCache s)throws Exception{flush(s);idle();}
 byte[] pixels(Bitmap b){ByteBuffer bytes=ByteBuffer.allocate(b.getByteCount());b.copyPixelsToBuffer(bytes);return bytes.array();}
 @Test public void nineDrawn48pxIconsSurviveBackpressureAndFreshCatalogOn240x320()throws Exception{
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
  disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}});assertTrue(entered.await(10,TimeUnit.SECONDS));
  catalog=new AppCatalog(context,()->{});ImageView[] views=new ImageView[9];Fake[] apps=new Fake[9];
  controller=Robolectric.buildActivity(Activity.class).setup().visible();activity=controller.get();FrameLayout root=new FrameLayout(activity);activity.setContentView(root);
  for(int n=0;n<9;n++){apps[n]=app("nine"+n);views[n]=image(48);FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)views[n].getLayoutParams();lp.leftMargin=(n%3)*80;lp.topMargin=(n/3)*80;root.addView(views[n]);}
  root.measure(View.MeasureSpec.makeMeasureSpec(240,1073741824),View.MeasureSpec.makeMeasureSpec(320,1073741824));root.layout(0,0,240,320);
  for(int n=0;n<9;n++)catalog.bind(views[n],apps[n]);drain();for(ImageView v:views){assertTrue(catalog.visible(v));draw(v);}
  assertEquals(8,disk.outstanding);assertFalse(((AppCatalog.DrawnIcon)views[8].getDrawable()).accepted);assertEquals(1,disk.retries.size());
  release.countDown();flush();idle();assertTrue(((AppCatalog.DrawnIcon)views[8].getDrawable()).accepted);flush();
  catalog.close();disk.writer.shutdownNow();AppIconDiskCache fresh=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);disk=fresh;shareIcon(fresh);catalog=new AppCatalog(context,()->{});
  for(int n=0;n<9;n++)catalog.bind(views[n],apps[n]);drain();
  for(int n=0;n<9;n++){assertEquals("no second extraction for icon "+n,1,apps[n].calls.get());assertNotNull(views[n].getDrawable());assertNotNull(bg(()->fresh.read(fresh.key(apps[0],48,context.getResources().getConfiguration().toString()))));}
 }
 @Test public void deferredIconCannotPersistAfterViewReuseOrGenerationChange()throws Exception{
  catalog=new AppCatalog(context,()->{});Fake f=app("staleRetry");ImageView v=image(48);attach(v);catalog.bind(v,f);drain();
  synchronized(disk){disk.outstanding=8;}draw(v);AppCatalog.DrawnIcon drawable=(AppCatalog.DrawnIcon)v.getDrawable();assertFalse(drawable.accepted);
  catalog.invalidate();synchronized(disk){disk.outstanding=0;}drawable.run();flush();assertNull(read(drawable.diskKey));assertFalse(drawable.accepted);
 }
 @Test public void independentFilesQuotasAndEvictionNeverSpendIconBudget()throws Exception{
  assertEquals(96L*1024*1024,AppIconDiskCache.MAX_BYTES);assertEquals(16L*1024*1024,ChannelLogoDiskCache.LOGO_MAX_BYTES);
  ChannelLogoDiskCache logos=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,1);AppIconDiskCache.Key icon=key(app("separate"),48);write(icon,bitmap(48,Color.RED));
  AppIconDiskCache.Key a=lk(logos,"https://example.test/a"),b=lk(logos,"https://example.test/b");logos.afterDraw(a,bitmap(48,Color.BLUE));logoFlush(logos);logos.afterDraw(b,bitmap(48,Color.GREEN));logoFlush(logos);
  assertEquals("Icons.db",file().getName());assertEquals("Channelogos.db",bg(()->logos.container()).getName());assertNotEquals(file(),bg(()->logos.container()));assertEquals(file().getParentFile(),bg(()->logos.container()).getParentFile());
  assertNull(bg(()->logos.read(a)));assertNotNull(bg(()->logos.read(b)));assertNotNull(read(icon));assertEquals(16L*1024*1024,logos.maxBytes);
  assertTrue(bg(()->logos.container()).length()<=logos.maxBytes);assertTrue(file().length()<=disk.maxBytes);
 }
 @Test public void byteQuotaEvictionIsLocalToLogoStore()throws Exception{
  long one=RawIconStore.HEADER+RawIconStore.DESCRIPTOR+48L*48*4;
  ChannelLogoDiskCache logos=logo(one,AppIconDiskCache.MAX_ENTRIES);AppIconDiskCache.Key icon=key(app("byteQuota"),48);write(icon,bitmap(48,Color.RED));
  AppIconDiskCache.Key first=lk(logos,"https://example.test/quota1"),second=lk(logos,"https://example.test/quota2");
  logos.afterDraw(first,bitmap(48,Color.BLUE));logoFlush(logos);logos.afterDraw(second,bitmap(48,Color.GREEN));logoFlush(logos);
  assertNull(bg(()->logos.read(first)));assertNotNull(bg(()->logos.read(second)));assertTrue(bg(()->logos.container()).length()<=one);assertNotNull(read(icon));
 }
 @Test public void rectangularLogoIsExactAndOnlyPersistsAfterCompletedVisibleDraw()throws Exception{
  ChannelLogoDiskCache logos=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);shareLogo(logos);
  Bitmap source=Bitmap.createBitmap(48,24,Bitmap.Config.ARGB_8888);source.setDensity(Bitmap.DENSITY_NONE);source.eraseColor(0x804080c0);source.setPixel(7,5,0x40abcdef);
  ImageView view=image(48);attach(view);view.setTag("logo");AppIconDiskCache.Key k=lk(logos,"https://example.test/rect");logos.publish(activity,view,"logo",source,k);logoFlush(logos);assertNull(bg(()->logos.read(k)));
  draw(view);logoFlush(logos);ChannelLogoDiskCache fresh=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);Bitmap restored=bg(()->fresh.read(lkWorker(fresh,"https://example.test/rect")));
  assertNotNull(restored);assertEquals(48,restored.getWidth());assertEquals(24,restored.getHeight());assertEquals(Bitmap.DENSITY_NONE,restored.getDensity());assertEquals(source.hasAlpha(),restored.hasAlpha());assertEquals(source.isPremultiplied(),restored.isPremultiplied());assertArrayEquals(pixels(source),pixels(restored));
 }
 AppIconDiskCache.Key lkWorker(ChannelLogoDiskCache s,String url){return s.key(url);}
 @Test public void hiddenOrReusedLogoNeverWritesAndWrongStoreNeverReadsIt()throws Exception{
  ChannelLogoDiskCache logos=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);ImageView v=image(48);attach(v);v.setTag("one");AppIconDiskCache.Key k=lk(logos,"https://example.test/hidden");logos.publish(activity,v,"one",bitmap(48,Color.RED),k);
  v.setAlpha(0);draw(v);logoFlush(logos);assertNull(bg(()->logos.read(k)));v.setAlpha(1);v.setTag("other");draw(v);logoFlush(logos);assertNull(bg(()->logos.read(k)));assertNull(read(k));
 }
 @Test public void legacyThumbsDbMigratesOnlyToIconsNotLogoDatabase()throws Exception{
  AppIconDiskCache.Key k=key(app("legacy"),48);write(k,bitmap(48,Color.MAGENTA));File original=file(),legacy=new File(original.getParentFile(),"Thumbs.db");assertTrue(bg(()->original.renameTo(legacy)));disk.writer.shutdownNow();
  ChannelLogoDiskCache logos=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);assertNull(bg(()->logos.read(lkWorker(logos,"https://example.test/legacy"))));assertTrue(legacy.exists());
  disk=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);assertNotNull(read(key(app("legacy"),48)));assertFalse(legacy.exists());assertTrue(file().exists());
 }
 @Test public void corruptLogoDoesNotInvalidateIconsAndOversizedOwnFileIsRejected()throws Exception{
  AppIconDiskCache.Key icon=key(app("validIcon"),48);write(icon,bitmap(48,Color.RED));ChannelLogoDiskCache logos=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);AppIconDiskCache.Key k=lk(logos,"https://example.test/corrupt");logos.afterDraw(k,bitmap(48,Color.BLUE));logoFlush(logos);
  bg(()->{try(RandomAccessFile out=new RandomAccessFile(logos.container(),"rw")){out.seek(out.length()-1);out.write(7);}return null;});assertNull(bg(()->logos.read(k)));assertNotNull(read(icon));
  bg(()->{try(RandomAccessFile out=new RandomAccessFile(logos.container(),"rw")){out.setLength(logos.maxBytes+1);}return null;});assertNull(bg(()->logos.read(k)));assertNotNull(read(icon));
 }
 @Test public void realLogoLoaderReadsFreshDiskBeforeNetworkAndRetainsExactPixels()throws Exception{
  ChannelLogoDiskCache logos=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);shareLogo(logos);AtomicInteger requests=new AtomicInteger();ByteArrayOutputStream bytes=new ByteArrayOutputStream();bitmap(48,0x8040a0f0).compress(Bitmap.CompressFormat.PNG,100,bytes);byte[] png=bytes.toByteArray();
  HttpServer server=HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);server.createContext("/logo",exchange->{requests.incrementAndGet();exchange.sendResponseHeaders(200,png.length);exchange.getResponseBody().write(png);exchange.close();});server.start();
  try{
   ImageView v=image(48);attach(v);String url="http://127.0.0.1:"+server.getAddress().getPort()+"/logo";LiveGuide.loadLogo(activity,url,v);drainLogos();assertNotNull(v.getDrawable());Bitmap first=((BitmapDrawable)v.getDrawable()).getBitmap();draw(v);logoFlush(logos);assertEquals(1,requests.get());
   ChannelLogoDiskCache fresh=logo(ChannelLogoDiskCache.LOGO_MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);shareLogo(fresh);LiveGuide.logos.evictAll();v.setImageDrawable(null);LiveGuide.loadLogo(activity,url,v);drainLogos();assertEquals(1,requests.get());assertNotNull(v.getDrawable());assertArrayEquals(pixels(first),pixels(((BitmapDrawable)v.getDrawable()).getBitmap()));
  }finally{server.stop(0);}
 }
 void drainLogos()throws Exception{for(int i=0;i<3;i++){CyclicBarrier barrier=new CyclicBarrier(4);List<Future<?>> done=new ArrayList<Future<?>>();for(int n=0;n<4;n++)done.add(LiveGuide.logoWorker.submit(()->{try{barrier.await(15,TimeUnit.SECONDS);}catch(Exception ex){throw new AssertionError(ex);}}));for(Future<?> f:done)f.get(20,TimeUnit.SECONDS);idle();}}
}
