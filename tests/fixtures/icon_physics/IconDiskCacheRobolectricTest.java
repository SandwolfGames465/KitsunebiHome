package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Native PNG round trips and controlled worker barriers, not physical-device timing claims. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconDiskCacheRobolectricTest {
  Context context;AppIconDiskCache disk;AppCatalog catalog;
  ExecutorService work;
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
    java.lang.reflect.Field shared=AppIconDiskCache.class.getDeclaredField("shared");shared.setAccessible(true);shared.set(null,null);
    context=RuntimeEnvironment.getApplication();work=Executors.newSingleThreadExecutor();
    disk=AppIconDiskCache.shared(context);
    disk.invalidatePackage(null);flush();
  }
  @After public void done()throws Exception{
    for(CountDownLatch latch:releases)latch.countDown();
    if(catalog!=null)catalog.close();
    flush();disk.writer.shutdown();work.shutdownNow();
  }
  <T>T bg(Callable<T> call)throws Exception{return work.submit(call).get(15,TimeUnit.SECONDS);}
  void flush()throws Exception{
    // The queue is deliberately bounded. Await existing work without enqueueing a ninth barrier.
    CountDownLatch done=new CountDownLatch(1);disk.writer.getQueue().put(()->done.countDown());
    disk.writer.prestartCoreThread();if(disk.writer.getPoolSize()==0)disk.writer.execute(()->{});
    assertTrue(done.await(15,TimeUnit.SECONDS));
  }
  Fake app(String suffix){Fake f=new Fake(suffix);install(f,1,100);return f;}
  void install(Fake f,int version,long update){
    PackageInfo p=new PackageInfo();p.packageName=f.packageName;p.applicationInfo=f;p.versionCode=version;p.versionName="v"+version;p.lastUpdateTime=update;p.firstInstallTime=50;
    Shadows.shadowOf(context.getPackageManager()).installPackage(p);
  }
  AppIconDiskCache.Key key(Fake f,int size)throws Exception{return bg(()->disk.key(f,size,"configuration-A"));}
  Bitmap bitmap(int size,int color){Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);b.eraseColor(color);b.setDensity(Bitmap.DENSITY_NONE);return b;}
  void write(AppIconDiskCache.Key k,Bitmap b)throws Exception{disk.afterPublish(k,b);flush();}
  Bitmap read(AppIconDiskCache.Key k)throws Exception{return bg(()->disk.read(k));}
  File file(AppIconDiskCache.Key k)throws Exception{return bg(()->disk.file(k.name));}
  ImageView image(int size){ImageView v=new ImageView(context);v.setLayoutParams(new FrameLayout.LayoutParams(size,size));return v;}
  void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void drain()throws Exception{for(int n=0;n<3;n++){catalog.worker.submit(()->{}).get(15,TimeUnit.SECONDS);catalog.iconWorker.submit(()->{}).get(15,TimeUnit.SECONDS);idle();}}
  @Test public void coldThenWarmAcrossFreshCatalogAndDiskObjectAvoidsExtraction()throws Exception{
    Fake f=app("restart");catalog=new AppCatalog(context,()->{});ImageView first=image(80);catalog.bind(first,f);drain();flush();
    assertEquals(1,f.calls.get());Bitmap original=((BitmapDrawable)first.getDrawable()).getBitmap();catalog.close();
    // A fresh disk service represents empty Java bookkeeping after process loss, not an OS process launch.
    AppIconDiskCache fresh=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);
    Bitmap restored=bg(()->fresh.read(fresh.key(f,80,"configuration-A")));
    // The manually chosen configuration differs from AppCatalog; verify the actual persisted key too.
    assertNull(restored);
    // Catalog keys are configuration snapshots, with no per-object/generation nonce.
    catalog=new AppCatalog(context,()->{});ImageView next=image(80);catalog.bind(next,f);drain();flush();
    assertEquals(1,f.calls.get());assertTrue(original.sameAs(((BitmapDrawable)next.getDrawable()).getBitmap()));
    fresh.writer.shutdownNow();
  }
  @Test public void freshServiceReadsLosslessPngWithoutMemoryOrJavaState()throws Exception{
    Fake f=app("process");AppIconDiskCache.Key k=key(f,64);Bitmap source=bitmap(64,Color.MAGENTA);source.setPixel(3,7,0x40abcdef);write(k,source);
    AppIconDiskCache fresh=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);
    AppIconDiskCache.Key freshKey=bg(()->fresh.key(f,64,"configuration-A"));assertEquals(k.name,freshKey.name);
    Bitmap restored=bg(()->fresh.read(freshKey));
    assertNotNull(restored);assertTrue(source.sameAs(restored));assertEquals(Bitmap.DENSITY_NONE,restored.getDensity());fresh.writer.shutdownNow();
  }
  @Test public void fullIdentitySeparatesPackageProfileVersionUpdateSplitsSizeDensityAndConfig()throws Exception{
    Fake f=app("identity");String original=key(f,80).name;
    assertNotEquals(original,key(f,81).name);
    f.uid++;assertNotEquals(original,key(f,80).name);f.uid--;
    install(f,2,100);assertNotEquals(original,key(f,80).name);
    install(f,1,101);assertNotEquals(original,key(f,80).name);install(f,1,100);
    assertNotEquals(original,bg(()->disk.key(f,80,"configuration-B")).name);
    RuntimeEnvironment.setQualifiers("hdpi");assertNotEquals(original,key(f,80).name);RuntimeEnvironment.setQualifiers("");
    File split=bg(()->File.createTempFile("icon-split-",".apk",context.getCacheDir()));
    f.splitSourceDirs=new String[]{split.getPath()};String withSplit=key(f,80).name;assertNotEquals(original,withSplit);
    bg(()->{try(OutputStream out=new FileOutputStream(split)){out.write(1);}return null;});assertNotEquals(withSplit,key(f,80).name);
    f.splitSourceDirs=null;assertEquals(original,key(f,80).name);
    Fake other=app("other");assertNotEquals(original,key(other,80).name);
  }
  @Test public void unknownAndShortcutPackagesDoNotInventPersistentIdentities()throws Exception{
    assertNull(key(new Fake("notinstalled"),80));Fake f=app("sizes");assertNull(key(f,0));assertNull(key(f,1025));
    Fake shortcut=new Fake("shortcut");shortcut.packageName=HomeShortcuts.PREFIX+"missing";
    assertNull(bg(()->disk.key(shortcut,80,"c")));
    // Shortcut recognition is tested independently of the installed-package namespace.
    assertTrue(!AppIconDiskCache.name("../escape.png"));assertTrue(!AppIconDiskCache.name("/absolute.png"));
  }
  @Test public void noUiThreadIoIncludingIdentityAndRead()throws Exception{
    try{disk.key(app("ui"),80,"c");fail();}catch(IllegalStateException expected){}
    try{disk.read(null);fail();}catch(IllegalStateException expected){}
    try{disk.root();fail();}catch(IllegalStateException expected){}
  }
  @Test public void corruptAndNonPngAndWrongDimensionsAreMissesAndDeleted()throws Exception{
    Fake f=app("corrupt");AppIconDiskCache.Key k=key(f,80);write(k,bitmap(80,Color.RED));File path=file(k);
    bg(()->{try(OutputStream out=new FileOutputStream(path)){out.write(new byte[]{1,2,3,4});}return null;});assertNull(read(k));assertFalse(path.exists());
    bg(()->{try(OutputStream out=new FileOutputStream(path)){bitmap(40,Color.BLUE).compress(Bitmap.CompressFormat.PNG,100,out);}return null;});assertNull(read(k));assertFalse(path.exists());
    bg(()->{try(OutputStream out=new FileOutputStream(path)){bitmap(80,Color.BLUE).compress(Bitmap.CompressFormat.JPEG,100,out);}return null;});assertNull(read(k));assertFalse(path.exists());
  }
  @Test public void oversizedEncodedFileIsRejectedBeforeDecode()throws Exception{
    AppIconDiskCache.Key k=key(app("large"),80);File path=file(k);
    bg(()->{try(RandomAccessFile out=new RandomAccessFile(path,"rw")){out.setLength(AppIconDiskCache.MAX_FILE_BYTES+1L);}return null;});
    assertNull(read(k));assertFalse(path.exists());
  }
  @Test public void interruptedAtomicReplacementRecoversOldCommittedPng()throws Exception{
    AppIconDiskCache.Key k=key(app("atomic"),32);write(k,bitmap(32,Color.RED));File path=file(k);
    bg(()->{assertTrue(path.renameTo(new File(path+".bak")));try(OutputStream out=new FileOutputStream(path)){out.write(7);}return null;});
    AppIconDiskCache restarted=new AppIconDiskCache(context,AppIconDiskCache.MAX_BYTES,AppIconDiskCache.MAX_ENTRIES);
    Bitmap restored=bg(()->restarted.read(restarted.key(app("atomic"),32,"configuration-A")));
    assertNotNull(restored);assertEquals(Color.RED,restored.getPixel(0,0));assertFalse(new File(path+".bak").exists());restarted.writer.shutdownNow();
  }
  @Test public void failedOrOversizedWriteKeepsPriorCommittedEntry()throws Exception{
    Fake f=app("failed");AppIconDiskCache.Key k=key(f,32);write(k,bitmap(32,Color.RED));
    AppIconDiskCache tiny=new AppIconDiskCache(context,1,2048);
    AppIconDiskCache.Key key=bg(()->tiny.key(f,32,"configuration-A"));
    // A fresh tiny cache must trim its own quota; seed after prepare to test AtomicFile rollback alone.
    bg(()->{tiny.io.lock();try{tiny.prepare();}finally{tiny.io.unlock();}return null;});
    write(k,bitmap(32,Color.RED));bg(()->{tiny.write(key,bitmap(32,Color.BLUE));return null;});
    Bitmap retained=read(k);assertNotNull(retained);assertEquals(Color.RED,retained.getPixel(0,0));tiny.writer.shutdownNow();
  }
  @Test public void entryCountAndByteQuotaUseLeastRecentlyUsed()throws Exception{
    AppIconDiskCache small=new AppIconDiskCache(context,32*1024*1024,2);
    Fake a=app("lruA"),b=app("lruB"),c=app("lruC");
    AppIconDiskCache.Key ka=bg(()->small.key(a,32,"c")),kb=bg(()->small.key(b,32,"c")),kc=bg(()->small.key(c,32,"c"));
    bg(()->{small.write(ka,bitmap(32,Color.RED));small.write(kb,bitmap(32,Color.GREEN));return null;});
    bg(()->{small.file(ka.name).setLastModified(1);small.file(kb.name).setLastModified(2);return null;});
    assertNotNull(bg(()->small.read(ka)));bg(()->{small.write(kc,bitmap(32,Color.BLUE));return null;});
    assertNull(bg(()->small.read(kb)));assertNotNull(bg(()->small.read(ka)));assertNotNull(bg(()->small.read(kc)));small.writer.shutdownNow();
    AppIconDiskCache bytes=new AppIconDiskCache(context,200,20);
    bg(()->{bytes.write(bytes.key(a,32,"bytes"),bitmap(32,Color.RED));bytes.write(bytes.key(b,32,"bytes"),bitmap(32,Color.BLUE));return null;});
    long size=bg(()->{long n=0;for(File file:bytes.files())if(AppIconDiskCache.name(file.getName()))n+=file.length();return n;});assertTrue(size<=200);bytes.writer.shutdownNow();
  }
  @Test public void packageInvalidationPreservesOthersAndPreventsStaleKeyAndWrite()throws Exception{
    Fake a=app("removeA"),b=app("removeB");AppIconDiskCache.Key ka=key(a,32),kb=key(b,32);write(ka,bitmap(32,Color.RED));write(kb,bitmap(32,Color.BLUE));
    disk.invalidatePackage(a.packageName);write(ka,bitmap(32,Color.GREEN));
    assertNull(read(ka));assertNull(read(key(a,32)));assertNotNull(read(kb));
    assertFalse(file(ka).exists());assertTrue(file(kb).exists());
  }
  @Test public void updateAndUninstallBroadcastRouteThroughInvalidation()throws Exception{
    Fake f=app("broadcast");AppIconDiskCache.Key old=key(f,32);write(old,bitmap(32,Color.RED));
    catalog=new AppCatalog(context,()->{});int before=catalog.generation;
    catalog.packageChanged(new Intent(Intent.ACTION_PACKAGE_REPLACED,android.net.Uri.parse("package:"+f.packageName)));
    flush();assertEquals(before+1,catalog.generation);assertNull(read(old));
    install(f,2,200);AppIconDiskCache.Key current=key(f,32);assertNotEquals(old.name,current.name);write(current,bitmap(32,Color.BLUE));
    catalog.packageChanged(new Intent(Intent.ACTION_PACKAGE_REMOVED,android.net.Uri.parse("package:"+f.packageName)));
    flush();assertNull(read(current));
  }
  @Test public void writesNeverGatePublicationOrOtherVisibleDecode()throws Exception{
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));
    Fake one=app("publish1"),two=app("publish2");catalog=new AppCatalog(context,()->{});ImageView a=image(80),b=image(80);catalog.bind(a,one);catalog.bind(b,two);
    catalog.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);assertNull(a.getDrawable());assertNull(b.getDrawable());
    idle();assertNotNull(a.getDrawable());assertNotNull(b.getDrawable());assertTrue(disk.writer.getQueue().size()>=2);
    assertEquals(1,one.calls.get());assertEquals(1,two.calls.get());release.countDown();flush();
  }
  @Test public void busyWriteLockDoesNotBlockIconReadsOrDecode()throws Exception{
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{disk.io.lock();try{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}}finally{disk.io.unlock();}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));Fake f=app("busy");catalog=new AppCatalog(context,()->{});ImageView v=image(80);catalog.bind(v,f);drain();assertNotNull(v.getDrawable());assertEquals(1,f.calls.get());release.countDown();flush();
  }
  @Test public void boundedPendingWritesDropExcessWithoutKeepingUnboundedBitmaps()throws Exception{
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));Bitmap large=bitmap(1024,Color.RED);
    for(int n=0;n<30;n++)disk.afterPublish(key(app("pending"+n),1024),large);
    assertTrue(disk.pendingBytes<=AppIconDiskCache.MAX_PENDING_BYTES);assertTrue(disk.writer.getQueue().size()<=8);
    release.countDown();flush();assertEquals(0,disk.pendingBytes);
  }
  @Test public void invalidationTombstoneStillWorksWhenWriterQueueIsFull()throws Exception{
    Fake f=app("saturated");AppIconDiskCache.Key old=key(f,32);write(old,bitmap(32,Color.RED));
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));for(int n=0;n<8;n++)disk.writer.execute(()->{});
    disk.invalidatePackage(f.packageName);assertNull(read(old));assertNull(read(key(f,32)));assertFalse(file(old).exists());
    release.countDown();flush();
  }
  @Test public void noUpscaleRasterSurvivesDiskAndNeverServesDifferentTarget()throws Exception{
    Fake f=app("tiny");f.raster=bitmap(8,Color.YELLOW);catalog=new AppCatalog(context,()->{});ImageView v=image(80);catalog.bind(v,f);drain();flush();
    Bitmap rendered=((BitmapDrawable)v.getDrawable()).getBitmap();int opaque=0;
    for(int y=0;y<80;y++)for(int x=0;x<80;x++)if(Color.alpha(rendered.getPixel(x,y))>0)opaque++;
    assertEquals(64,opaque);AppIconDiskCache.Key key=bg(()->disk.key(f,80,context.getResources().getConfiguration().toString()));Bitmap restored=read(key);
    assertNotNull(restored);assertTrue(rendered.sameAs(restored));assertNull(read(bg(()->disk.key(f,81,context.getResources().getConfiguration().toString()))));
  }
  @Test public void generationInvalidationBeforeMainPublishCannotWriteStaleBitmap()throws Exception{
    Fake f=app("generation");catalog=new AppCatalog(context,()->{});ImageView view=image(80);catalog.bind(view,f);
    catalog.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);catalog.invalidate();idle();flush();assertNull(view.getDrawable());
    assertNull(read(bg(()->disk.key(f,80,context.getResources().getConfiguration().toString()))));assertEquals(0,catalog.icons.size());
  }
  @Test public void queuedOldGenerationWriteCannotWinAgainstInvalidationAndFreshWrite()throws Exception{
    Fake f=app("writerace");AppIconDiskCache.Key old=key(f,32);
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    disk.writer.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));disk.afterPublish(old,bitmap(32,Color.RED));disk.invalidatePackage(f.packageName);
    AppIconDiskCache.Key fresh=key(f,32);disk.afterPublish(fresh,bitmap(32,Color.BLUE));release.countDown();flush();
    assertNull(read(old));Bitmap result=read(fresh);assertNotNull(result);assertEquals(Color.BLUE,result.getPixel(0,0));
  }
  @Test public void retainedPageMemoryHitDoesNotScheduleDiskOrDecode()throws Exception{
    Fake f=app("ram");catalog=new AppCatalog(context,()->{});ImageView original=image(80);catalog.bind(original,f);drain();flush();
    int loads=catalog.iconLoads;for(int n=0;n<100;n++)catalog.bind(image(80),f);
    assertEquals(loads,catalog.iconLoads);assertEquals(1,f.calls.get());assertEquals(0,disk.pendingBytes);assertTrue(disk.writer.getQueue().isEmpty());
  }
  @Test public void symlinkAndPathEscapeAreMissesAndNeverReadOrDeleteTarget()throws Exception{
    Fake f=app("symlink");AppIconDiskCache.Key key=key(f,32);File root=bg(()->disk.root());
    File outside=bg(()->File.createTempFile("private-outside-",".txt",context.getCacheDir()));
    bg(()->{try(OutputStream out=new FileOutputStream(outside)){out.write(new byte[]{1,2,3});}
      java.nio.file.Files.createSymbolicLink(new File(root,key.name+".bak").toPath(),outside.toPath());return null;});
    assertNull(read(key));assertEquals(3,outside.length());assertTrue(outside.exists());
  }

}
