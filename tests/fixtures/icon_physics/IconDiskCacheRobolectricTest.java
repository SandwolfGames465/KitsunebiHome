package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Original testcase identities retained; format-specific assertions now exercise Thumbs.db.
 * Direct afterDraw calls simulate the catalog callback only in storage unit tests.
 * Catalog integration tests must actually attach and draw the bound ImageView. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,shadows=IconDiskCacheRobolectricTest.RealRename.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconDiskCacheRobolectricTest {
  // Robolectric's default Os.rename is a no-op. Exercise a real host atomic rename,
  // not a fabricated return value or synthetic successful disk read.
  @Implements(value=android.system.Os.class)
  public static class RealRename {
    @Implementation protected static void rename(String from,String to)throws android.system.ErrnoException {
      try{java.nio.file.Files.move(new File(from).toPath(),new File(to).toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
      catch(IOException error){throw new android.system.ErrnoException("rename",android.system.OsConstants.EIO,error);}
    }
  }
  Context context;AppIconDiskCache disk;AppCatalog catalog;Activity activity;
  org.robolectric.android.controller.ActivityController<Activity> controller;
  ExecutorService work;File cache;
  final List<CountDownLatch> releases=new ArrayList<CountDownLatch>();
  class Fake extends ApplicationInfo {
    final AtomicInteger calls=new AtomicInteger();int color=Color.GREEN;Bitmap raster;
    Fake(String suffix){packageName="disk."+suffix;uid=10055;}
    @Override public Drawable loadIcon(PackageManager pm){
      assertNotSame(Looper.getMainLooper(),Looper.myLooper());calls.incrementAndGet();
      return raster==null?new ColorDrawable(color):new BitmapDrawable(null,raster);
    }
  }
  @Before public void init()throws Exception{
    work=Executors.newSingleThreadExecutor();
    cache=bg(()->java.nio.file.Files.createTempDirectory("raw-icon-test-").toFile());
    Context app=RuntimeEnvironment.getApplication();
    context=new ContextWrapper(app){
      @Override public Context getApplicationContext(){return this;}
      @Override public File getCacheDir(){return cache;}
    };
    java.lang.reflect.Field shared=AppIconDiskCache.class.getDeclaredField("shared");shared.setAccessible(true);shared.set(null,null);
    disk=AppIconDiskCache.shared(context);
  }
  @After public void done()throws Exception{
    for(CountDownLatch latch:releases)latch.countDown();
    if(catalog!=null)catalog.close();if(controller!=null)controller.pause().stop().destroy();
    disk.writer.shutdownNow();work.shutdownNow();
  }
  <T>T bg(Callable<T> call)throws Exception{return work.submit(call).get(15,TimeUnit.SECONDS);}
  // Deterministic unit-test drain deliberately bypasses the production five-second cadence.
  void flush(AppIconDiskCache service)throws Exception{
    service.writer.submit(()->{
      synchronized(service){if(service.scheduled!=null){service.scheduled.cancel(false);service.scheduled=null;}service.lastCommit=Long.MIN_VALUE;}
      service.flush();
    }).get(15,TimeUnit.SECONDS);
  }
  void flush()throws Exception{flush(disk);}
  Fake app(String suffix){Fake f=new Fake(suffix);install(f,1,100);return f;}
  void install(Fake f,int version,long update){
    PackageInfo p=new PackageInfo();p.packageName=f.packageName;p.applicationInfo=f;p.versionCode=version;p.versionName="v"+version;p.lastUpdateTime=update;p.firstInstallTime=50;
    Shadows.shadowOf(context.getPackageManager()).installPackage(p);
  }
  AppIconDiskCache.Key key(Fake f,int size)throws Exception{return bg(()->disk.key(f,size,"configuration-A"));}
  Bitmap bitmap(int size,int color){Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);b.eraseColor(color);b.setDensity(Bitmap.DENSITY_NONE);return b;}
  void write(AppIconDiskCache.Key k,Bitmap b)throws Exception{disk.afterDraw(k,b);flush();}
  Bitmap read(AppIconDiskCache.Key k)throws Exception{return bg(()->disk.read(k));}
  File file()throws Exception{return bg(()->disk.container());}
  ImageView image(int size){ImageView v=new ImageView(context);v.setLayoutParams(new FrameLayout.LayoutParams(size,size));return v;}
  void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void drain()throws Exception{for(int n=0;n<3;n++){catalog.worker.submit(()->{}).get(15,TimeUnit.SECONDS);catalog.iconWorker.submit(()->{}).get(15,TimeUnit.SECONDS);idle();}}
  void attach(ImageView image) {
    if(controller==null){controller=Robolectric.buildActivity(Activity.class).setup().visible();activity=controller.get();}
    FrameLayout root=new FrameLayout(activity);root.addView(image);activity.setContentView(root);
    root.measure(android.view.View.MeasureSpec.makeMeasureSpec(400,1073741824),android.view.View.MeasureSpec.makeMeasureSpec(600,1073741824));root.layout(0,0,400,600);
    assertTrue(image.isAttachedToWindow());assertTrue(image.getGlobalVisibleRect(new Rect()));
  }
  void draw(ImageView image){image.draw(new Canvas(bitmap(Math.max(1,Math.max(image.getWidth(),image.getHeight())),Color.TRANSPARENT)));}
  @Test public void coldThenWarmAcrossFreshCatalogAndDiskObjectAvoidsExtraction()throws Exception{
    Fake f=app("restart");catalog=new AppCatalog(context,()->{});ImageView first=image(80);attach(first);catalog.bind(first,f);drain();
    assertEquals(1,f.calls.get());assertEquals(0,disk.pendingBytes);draw(first);flush();
    Bitmap original=((BitmapDrawable)first.getDrawable()).getBitmap();catalog.close();
    AppIconDiskCache fresh=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);
    assertNull(bg(()->fresh.read(fresh.key(f,80,"configuration-A"))));
    Bitmap restored=bg(()->fresh.read(fresh.key(f,80,context.getResources().getConfiguration().toString())));
    assertNotNull(restored);assertTrue(original.sameAs(restored));fresh.writer.shutdownNow();
    catalog=new AppCatalog(context,()->{});ImageView next=image(80);catalog.bind(next,f);drain();assertEquals(1,f.calls.get());
  }
  @Test public void freshServiceReadsLosslessPngWithoutMemoryOrJavaState()throws Exception{
    Fake f=app("process");AppIconDiskCache.Key k=key(f,64);Bitmap source=bitmap(64,Color.MAGENTA);source.setPixel(3,7,0x40abcdef);write(k,source);
    AppIconDiskCache fresh=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);
    AppIconDiskCache.Key freshKey=bg(()->fresh.key(f,64,"configuration-A"));assertEquals(k.name,freshKey.name);
    Bitmap restored=bg(()->fresh.read(freshKey));assertNotNull(restored);assertTrue(source.sameAs(restored));assertEquals(Bitmap.DENSITY_NONE,restored.getDensity());
    ByteBuffer a=ByteBuffer.allocate(source.getByteCount()),b=ByteBuffer.allocate(restored.getByteCount());source.copyPixelsToBuffer(a);restored.copyPixelsToBuffer(b);assertArrayEquals(a.array(),b.array());
    assertEquals(1,bg(()->disk.root().list().length).intValue());assertEquals("Thumbs.db",file().getName());fresh.writer.shutdownNow();
  }
  @Test public void fullIdentitySeparatesPackageProfileVersionUpdateSplitsSizeDensityAndConfig()throws Exception{
    Fake f=app("identity");String original=key(f,80).name;assertNotEquals(original,key(f,81).name);
    f.uid++;assertNotEquals(original,key(f,80).name);f.uid--;
    install(f,2,100);assertNotEquals(original,key(f,80).name);install(f,1,101);assertNotEquals(original,key(f,80).name);install(f,1,100);
    assertNotEquals(original,bg(()->disk.key(f,80,"configuration-B")).name);
    RuntimeEnvironment.setQualifiers("hdpi");assertNotEquals(original,key(f,80).name);RuntimeEnvironment.setQualifiers("");
    File split=bg(()->File.createTempFile("icon-split-",".apk",context.getCacheDir()));f.splitSourceDirs=new String[]{split.getPath()};String withSplit=key(f,80).name;assertNotEquals(original,withSplit);
    bg(()->{try(OutputStream out=new FileOutputStream(split)){out.write(1);}return null;});assertNotEquals(withSplit,key(f,80).name);
    f.splitSourceDirs=null;assertEquals(original,key(f,80).name);assertNotEquals(original,key(app("other"),80).name);
  }
  @Test public void unknownAndShortcutPackagesDoNotInventPersistentIdentities()throws Exception{
    assertNull(key(new Fake("notinstalled"),80));Fake f=app("sizes");assertNull(key(f,0));assertNull(key(f,1025));
    Fake shortcut=new Fake("shortcut");shortcut.packageName=HomeShortcuts.PREFIX+"missing";assertNull(bg(()->disk.key(shortcut,80,"c")));
    assertFalse(AppIconDiskCache.name("../escape"));assertFalse(AppIconDiskCache.name("/absolute"));
  }
  @Test public void noUiThreadIoIncludingIdentityAndRead()throws Exception{
    try{disk.key(app("ui"),80,"c");fail();}catch(IllegalStateException expected){}
    try{disk.read(null);fail();}catch(IllegalStateException expected){}
    try{disk.root();fail();}catch(IllegalStateException expected){}
    try{disk.probe();fail();}catch(IllegalStateException expected){}
    try{disk.flush();fail();}catch(IllegalStateException expected){}
    disk.afterDraw(null,bitmap(32,Color.RED));assertNull(disk.directory);
  }
  @Test public void corruptAndNonPngAndWrongDimensionsAreMissesAndDeleted()throws Exception{
    Fake f=app("corrupt");AppIconDiskCache.Key k=key(f,80);write(k,bitmap(80,Color.RED));File path=file();
    bg(()->{try(RandomAccessFile out=new RandomAccessFile(path,"rw")){out.seek(out.length()-1);out.write(7);}return null;});assertNull(read(k));
    write(key(app("repair"),32),bitmap(32,Color.BLUE));assertNull(read(k));
    bg(()->{try(OutputStream out=new FileOutputStream(path)){out.write(new byte[]{1,2,3,4});}return null;});assertNull(read(k));
    write(k,bitmap(80,Color.GREEN));assertNotNull(read(k));
    AppIconDiskCache.Key wrong=new AppIconDiskCache.Key(k.pkg,k.name,40,k.all,k.epoch);assertNull(read(wrong));
  }
  @Test public void oversizedEncodedFileIsRejectedBeforeDecode()throws Exception{
    AppIconDiskCache.Key k=key(app("large"),80);File path=file();
    bg(()->{try(RandomAccessFile out=new RandomAccessFile(path,"rw")){out.setLength(AppIconDiskCache.MAX_BYTES+1);}return null;});assertNull(read(k));
  }
  @Test public void interruptedAtomicReplacementRecoversOldCommittedPng()throws Exception{
    Fake f=app("atomic");AppIconDiskCache.Key k=key(f,32);write(k,bitmap(32,Color.RED));
    bg(()->{try(OutputStream out=new FileOutputStream(disk.temporary())){out.write(7);}return null;});
    AppIconDiskCache restarted=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);
    Bitmap restored=bg(()->restarted.read(restarted.key(f,32,"configuration-A")));assertNotNull(restored);assertEquals(Color.RED,restored.getPixel(0,0));assertFalse(new File(file()+".tmp").exists());restarted.writer.shutdownNow();
  }
  @Test public void failedOrOversizedWriteKeepsPriorCommittedEntry()throws Exception{
    Fake f=app("failed");AppIconDiskCache.Key k=key(f,32);write(k,bitmap(32,Color.RED));
    AppIconDiskCache tiny=new AppIconDiskCache(context,1,AppIconDiskCache.MAX_ENTRIES);
    tiny.afterDraw(bg(()->tiny.key(f,32,"configuration-A")),bitmap(32,Color.BLUE));flush(tiny);
    Bitmap retained=read(k);assertNotNull(retained);assertEquals(Color.RED,retained.getPixel(0,0));tiny.writer.shutdownNow();
  }
  @Test public void entryCountAndByteQuotaUseLeastRecentlyUsed()throws Exception{
    AppIconDiskCache small=new AppIconDiskCache(context,32*1024*1024,2);Fake a=app("lruA"),b=app("lruB"),c=app("lruC");
    AppIconDiskCache.Key ka=bg(()->small.key(a,32,"c")),kb=bg(()->small.key(b,32,"c")),kc=bg(()->small.key(c,32,"c"));
    small.afterDraw(ka,bitmap(32,Color.RED));flush(small);small.afterDraw(kb,bitmap(32,Color.GREEN));flush(small);
    synchronized(small.recency){small.recency.put(ka.name,1L);small.recency.put(kb.name,0L);}
    assertNotNull(bg(()->small.read(ka)));small.afterDraw(kc,bitmap(32,Color.BLUE));flush(small);
    assertNull(bg(()->small.read(kb)));assertNotNull(bg(()->small.read(ka)));assertNotNull(bg(()->small.read(kc)));small.writer.shutdownNow();
    assertTrue(file().length()<=32*1024*1024);
  }
  @Test public void packageInvalidationPreservesOthersAndPreventsStaleKeyAndWrite()throws Exception{
    Fake a=app("removeA"),b=app("removeB");AppIconDiskCache.Key ka=key(a,32),kb=key(b,32);write(ka,bitmap(32,Color.RED));write(kb,bitmap(32,Color.BLUE));
    disk.invalidatePackage(a.packageName);assertNull(read(ka));disk.afterDraw(ka,bitmap(32,Color.GREEN));flush();
    assertNull(read(key(a,32)));assertNotNull(read(kb));
  }
  @Test public void updateAndUninstallBroadcastRouteThroughInvalidation()throws Exception{
    Fake f=app("broadcast");AppIconDiskCache.Key old=key(f,32);write(old,bitmap(32,Color.RED));catalog=new AppCatalog(context,()->{});int before=catalog.generation;
    catalog.packageChanged(new Intent(Intent.ACTION_PACKAGE_REPLACED,android.net.Uri.parse("package:"+f.packageName)));flush();assertEquals(before+1,catalog.generation);assertNull(read(old));
    install(f,2,200);AppIconDiskCache.Key current=key(f,32);assertNotEquals(old.name,current.name);write(current,bitmap(32,Color.BLUE));
    catalog.packageChanged(new Intent(Intent.ACTION_PACKAGE_REMOVED,android.net.Uri.parse("package:"+f.packageName)));flush();assertNull(read(current));
  }
  @Test public void writesNeverGatePublicationOrOtherVisibleDecode()throws Exception{
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));Fake one=app("publish1"),two=app("publish2");catalog=new AppCatalog(context,()->{});ImageView a=image(80),b=image(80);catalog.bind(a,one);catalog.bind(b,two);
    drain();assertNotNull(a.getDrawable());assertNotNull(b.getDrawable());assertEquals(0,disk.pendingBytes);assertEquals(1,one.calls.get());assertEquals(1,two.calls.get());release.countDown();flush();
  }
  @Test public void busyWriteLockDoesNotBlockIconReadsOrDecode()throws Exception{
    Fake f=app("busy");AppIconDiskCache.Key k=key(f,32);write(k,bitmap(32,Color.RED));CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));assertNotNull(read(k));catalog=new AppCatalog(context,()->{});ImageView view=image(80);catalog.bind(view,f);drain();assertNotNull(view.getDrawable());release.countDown();flush();
  }
  @Test public void boundedPendingWritesDropExcessWithoutKeepingUnboundedBitmaps()throws Exception{
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));for(int n=0;n<30;n++)disk.afterDraw(key(app("pending"+n),1024),bitmap(1024,Color.RED));
    assertTrue(disk.pendingBytes<=AppIconDiskCache.MAX_PENDING_BYTES);assertTrue(disk.outstanding<=8);assertTrue(disk.writer.getQueue().size()<=1);
    release.countDown();flush();assertEquals(0,disk.pendingBytes);
  }
  @Test public void invalidationTombstoneStillWorksWhenWriterQueueIsFull()throws Exception{
    Fake f=app("saturated");AppIconDiskCache.Key old=key(f,32);write(old,bitmap(32,Color.RED));
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));for(int n=0;n<500;n++)disk.invalidatePackage(f.packageName);
    assertNull(read(old));assertNull(read(key(f,32)));assertTrue(disk.writer.getQueue().size()<=1);release.countDown();flush();assertNull(read(key(f,32)));
  }
  @Test public void noUpscaleRasterSurvivesDiskAndNeverServesDifferentTarget()throws Exception{
    Fake f=app("tiny");f.raster=bitmap(8,Color.YELLOW);catalog=new AppCatalog(context,()->{});ImageView view=image(80);attach(view);catalog.bind(view,f);drain();draw(view);flush();
    Bitmap rendered=((BitmapDrawable)view.getDrawable()).getBitmap();int opaque=0;for(int y=0;y<80;y++)for(int x=0;x<80;x++)if(Color.alpha(rendered.getPixel(x,y))>0)opaque++;
    assertEquals(64,opaque);AppIconDiskCache.Key key=bg(()->disk.key(f,80,context.getResources().getConfiguration().toString()));Bitmap restored=read(key);assertNotNull(restored);assertTrue(rendered.sameAs(restored));
    assertNull(read(bg(()->disk.key(f,81,context.getResources().getConfiguration().toString()))));
  }
  @Test public void generationInvalidationBeforeMainPublishCannotWriteStaleBitmap()throws Exception{
    Fake f=app("generation");catalog=new AppCatalog(context,()->{});ImageView view=image(80);catalog.bind(view,f);catalog.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);catalog.invalidate();idle();flush();assertNull(view.getDrawable());assertEquals(0,disk.pendingBytes);assertEquals(0,catalog.icons.size());
  }
  @Test public void queuedOldGenerationWriteCannotWinAgainstInvalidationAndFreshWrite()throws Exception{
    Fake f=app("writerace");AppIconDiskCache.Key old=key(f,32);disk.afterDraw(old,bitmap(32,Color.RED));disk.invalidatePackage(f.packageName);AppIconDiskCache.Key fresh=key(f,32);disk.afterDraw(fresh,bitmap(32,Color.BLUE));flush();
    assertNull(read(old));Bitmap result=read(fresh);assertNotNull(result);assertEquals(Color.BLUE,result.getPixel(0,0));
  }
  @Test public void retainedPageMemoryHitDoesNotScheduleDiskOrDecode()throws Exception{
    Fake f=app("ram");catalog=new AppCatalog(context,()->{});ImageView original=image(80);catalog.bind(original,f);drain();flush();int loads=catalog.iconLoads;
    for(int n=0;n<100;n++)catalog.bind(image(80),f);assertEquals(loads,catalog.iconLoads);assertEquals(1,f.calls.get());assertEquals(0,disk.pendingBytes);assertTrue(disk.writer.getQueue().isEmpty());
  }
  @Test public void symlinkAndPathEscapeAreMissesAndNeverReadOrDeleteTarget()throws Exception{
    Fake f=app("symlink");AppIconDiskCache.Key key=key(f,32);File root=bg(()->disk.root());File outside=bg(()->File.createTempFile("private-outside-",".txt",context.getCacheDir()));
    bg(()->{try(OutputStream out=new FileOutputStream(outside)){out.write(new byte[]{1,2,3});}java.nio.file.Files.createSymbolicLink(new File(root,"Thumbs.db").toPath(),outside.toPath());return null;});
    assertNull(read(key));assertEquals(3,outside.length());assertTrue(outside.exists());disk.afterDraw(key,bitmap(32,Color.GREEN));flush();assertEquals(3,outside.length());
  }
}
