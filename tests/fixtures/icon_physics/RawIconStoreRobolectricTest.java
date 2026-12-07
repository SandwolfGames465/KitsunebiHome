package com.android.cts.kitsunebihome;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,shadows=IconDiskCacheRobolectricTest.RealRename.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class RawIconStoreRobolectricTest {
  IconDiskCacheRobolectricTest h;
  byte[] probe=new byte[16];File target,tmp;
  @Before public void init()throws Exception {
    h=new IconDiskCacheRobolectricTest();h.init();
    target=new File(h.cache,"format.db");tmp=new File(h.cache,"format.tmp");
    for(int n=0;n<16;n++)probe[n]=(byte)(n*13);
  }
  @After public void done()throws Exception {h.done();}
  RawIconStore.Entry entry(String name,int size,long time) {
    RawIconStore.Entry e=new RawIconStore.Entry();e.namespace=RawIconStore.digest().digest("namespace".getBytes(java.nio.charset.StandardCharsets.UTF_8));e.identity=RawIconStore.digest().digest(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    e.width=e.height=size;e.stride=size*4;e.config=RawIconStore.ARGB8888;e.flags=3;e.length=(long)e.stride*size;e.recency=time;
    e.pixels=new byte[(int)e.length];for(int n=0;n<e.pixels.length;n++)e.pixels[n]=(byte)(n*17);
    e.checksum=RawIconStore.digest().digest(e.pixels);return e;
  }
  void commit(List<RawIconStore.Entry> additions,long bytes,int entries)throws Exception {
    h.bg(()->{
      RawIconStore.Snapshot old=target.exists()?new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES):null;
      try{RawIconStore.replace(tmp,old,additions,e->true,bytes,entries,old==null?1:old.generation+1,1,probe);}
      finally{if(old!=null)old.close();}
      java.nio.file.Files.move(tmp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);return null;
    });
  }
  void initial()throws Exception {h.bg(()->{target.delete();return null;});commit(Arrays.asList(entry("a",4,10),entry("b",8,20)),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);}
  void rehash(boolean index)throws Exception {
    try(RandomAccessFile f=new RandomAccessFile(target,"rw")) {
      byte[] bytes=new byte[RawIconStore.HEADER];f.readFully(bytes);
      if(index) {
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);int count=b.getInt(20);
        java.security.MessageDigest hash=RawIconStore.digest();byte[] record=new byte[RawIconStore.DESCRIPTOR];
        for(int n=0;n<count;n++){f.readFully(record);hash.update(record);}System.arraycopy(hash.digest(),0,bytes,96,32);
      }
      System.arraycopy(RawIconStore.digest().digest(Arrays.copyOf(bytes,128)),0,bytes,128,32);f.seek(0);f.write(bytes);
    }
  }
  void setLong(long offset,long value,boolean index)throws Exception {
    h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.seek(offset);f.writeLong(value);}rehash(index);return null;});
  }
  void setInt(long offset,int value,boolean index)throws Exception {
    h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.seek(offset);f.writeInt(value);}rehash(index);return null;});
  }
  void invalid()throws Exception {
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){fail("Accepted malformed snapshot");}catch(IOException expected){}return null;});
  }
  @Test public void rawBytesRoundTripWithoutCodecAndSortedCanonicalIndex()throws Exception {
    RawIconStore.Entry a=entry("a",16,1),b=entry("b",32,2);commit(Arrays.asList(b,a),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){
      assertEquals(2,s.count);assertTrue(RawIconStore.compare(s.entry(0),s.entry(1))<0);
      assertArrayEquals(a.pixels,s.pixels(s.find(a.name())));assertArrayEquals(b.pixels,s.pixels(s.find(b.name())));
      assertEquals(RawIconStore.HEADER+2L*RawIconStore.DESCRIPTOR+a.length+b.length,s.total);
      assertNull(s.find(entry("missing",4,1).name()));
    }return null;});
  }
  @Test public void nativePaddingAndFlagsAreStoredWithoutConversion()throws Exception {
    RawIconStore.Entry e=entry("padded",3,1);e.stride=16;e.length=48;e.pixels=new byte[48];Arrays.fill(e.pixels,(byte)0xee);e.flags=RawIconStore.ALPHA;e.checksum=RawIconStore.digest().digest(e.pixels);
    commit(Arrays.asList(e),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){
      RawIconStore.Entry found=s.find(e.name());assertEquals(16,found.stride);assertEquals(RawIconStore.ALPHA,found.flags);assertArrayEquals(e.pixels,s.pixels(found));
    }return null;});
  }
  @Test public void emptySnapshotHasValidChecksumsAndNoAllocatedEntrySlots()throws Exception {
    commit(Collections.emptyList(),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);assertEquals(RawIconStore.HEADER,target.length());
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){assertEquals(0,s.count);}return null;});
  }
  @Test public void headerChecksumRejectsBitFlip()throws Exception {
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.seek(7);f.write(0);}return null;});invalid();
  }
  @Test public void indexChecksumRejectsBitFlip()throws Exception {
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.seek(RawIconStore.HEADER);f.write(0);}return null;});invalid();
  }
  @Test public void payloadChecksumIsCheckedBeforeReturnedPixels()throws Exception {
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.seek(f.length()-1);f.write(99);}
      try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){
        try{s.pixels(s.entry(1));fail();}catch(IOException expected){}
      }return null;});
  }
  @Test public void unsupportedVersionAndNativeProbeMiss()throws Exception {
    initial();h.bg(()->{byte[] other=probe.clone();other[0]++;
      try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,other,RawIconStore.MAX_BYTES)){fail();}catch(IOException expected){}
      try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,2,probe,RawIconStore.MAX_BYTES)){fail();}catch(IOException expected){}
      return null;});
    setInt(8,2,false);invalid();
  }
  @Test public void forgedHugeCountIsRejectedWithoutCountBasedAllocation()throws Exception {
    initial();setInt(20,Integer.MAX_VALUE,false);invalid();
  }
  @Test public void defensiveEntryCeilingCannotReplaceFileLengthBounds()throws Exception {
    initial();setInt(20,RawIconStore.MAX_ENTRIES,false);invalid();
  }
  @Test public void negativeAndOverflowedOffsetsAreRejected()throws Exception {
    initial();setLong(RawIconStore.HEADER+64,-1,true);invalid();
    initial();setLong(RawIconStore.HEADER+64,Long.MAX_VALUE,true);invalid();
  }
  @Test public void overlappingAndGappedPayloadsAreRejected()throws Exception {
    initial();setLong(RawIconStore.HEADER+RawIconStore.DESCRIPTOR+64,RawIconStore.HEADER+2L*RawIconStore.DESCRIPTOR,true);invalid();
    initial();setLong(RawIconStore.HEADER+64,RawIconStore.HEADER+2L*RawIconStore.DESCRIPTOR+1,true);invalid();
  }
  @Test public void trailingBytesAndTruncationAreRejected()throws Exception {
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.setLength(f.length()+1);}return null;});invalid();
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.setLength(f.length()-1);}return null;});invalid();
  }
  @Test public void strideDimensionsConfigAndFlagsAreValidated()throws Exception {
    initial();setInt(RawIconStore.HEADER+88,1,true);invalid();
    initial();setInt(RawIconStore.HEADER+80,0,true);invalid();
    initial();setInt(RawIconStore.HEADER+84,Integer.MAX_VALUE,true);invalid();
    initial();setInt(RawIconStore.HEADER+92,99,true);invalid();
    initial();setInt(RawIconStore.HEADER+96,8,true);invalid();
  }
  @Test public void duplicateAndUnsortedKeysAreRejected()throws Exception {
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){
      byte[] first=new byte[64];f.seek(RawIconStore.HEADER);f.readFully(first);f.seek(RawIconStore.HEADER+RawIconStore.DESCRIPTOR);f.write(first);
    }rehash(true);return null;});invalid();
    initial();h.bg(()->{try(RandomAccessFile f=new RandomAccessFile(target,"rw")){
      byte[] a=new byte[64],b=new byte[64];f.seek(RawIconStore.HEADER);f.readFully(a);f.seek(RawIconStore.HEADER+RawIconStore.DESCRIPTOR);f.readFully(b);f.seek(RawIconStore.HEADER);f.write(b);f.seek(RawIconStore.HEADER+RawIconStore.DESCRIPTOR);f.write(a);
    }rehash(true);return null;});invalid();
  }
  @Test public void reservedBytesAndIndexOffsetMustBeCanonical()throws Exception {
    initial();setInt(RawIconStore.HEADER+148,1,true);invalid();initial();setLong(40,1,false);invalid();
  }
  @Test public void boundedStreamingRewritePreservesUnchangedPayloads()throws Exception {
    RawIconStore.Entry a=entry("a",4,1),b=entry("b",8,2);commit(Arrays.asList(a,b),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    RawIconStore.Entry replacement=entry("a",4,3);Arrays.fill(replacement.pixels,(byte)22);replacement.checksum=RawIconStore.digest().digest(replacement.pixels);
    commit(Arrays.asList(replacement),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){
      assertEquals(2,s.count);assertArrayEquals(replacement.pixels,s.pixels(s.find(a.name())));assertArrayEquals(b.pixels,s.pixels(s.find(b.name())));
    }return null;});
  }
  @Test public void safetyQuotaEvictsOnlyWhenNeededAndUsesRecency()throws Exception {
    RawIconStore.Entry a=entry("a",8,1),b=entry("b",8,2),c=entry("c",8,3);
    commit(Arrays.asList(a,b,c),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    long two=RawIconStore.HEADER+2*(RawIconStore.DESCRIPTOR+a.length);
    commit(Collections.emptyList(),two,RawIconStore.MAX_ENTRIES);assertEquals(two,target.length());
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){assertNull(s.find(a.name()));assertNotNull(s.find(b.name()));assertNotNull(s.find(c.name()));}return null;});
  }
  @Test public void corruptPayloadIsDroppedOnNextRewriteWithoutDroppingHealthyNeighbor()throws Exception {
    initial();RawIconStore.Entry[] damaged=new RawIconStore.Entry[1],healthy=new RawIconStore.Entry[1];
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){damaged[0]=s.entry(0);healthy[0]=s.entry(1);}
      try(RandomAccessFile f=new RandomAccessFile(target,"rw")){f.seek(damaged[0].offset);f.write(99);}return null;});
    commit(Arrays.asList(entry("new",4,30)),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){assertNull(s.find(damaged[0].name()));assertNotNull(s.find(healthy[0].name()));}return null;});
  }
  @Test public void failedTempWriteLeavesCommittedSnapshotUntouched()throws Exception {
    initial();byte[] original=h.bg(()->java.nio.file.Files.readAllBytes(target.toPath()));
    h.bg(()->{try(RawIconStore.Snapshot s=new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES)){
      RawIconStore.Entry bad=entry("bad",8,100);bad.checksum[0]++;
      try{RawIconStore.replace(tmp,s,Arrays.asList(bad),e->true,RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES,2,1,probe);fail();}catch(IOException expected){}
    }return null;});assertArrayEquals(original,h.bg(()->java.nio.file.Files.readAllBytes(target.toPath())));
  }
  @Test public void singletonContainerSafetyBoundsAreTheApprovedBounds() {
    assertEquals(96L*1024*1024,RawIconStore.MAX_BYTES);assertEquals(RawIconStore.MAX_BYTES,AppIconDiskCache.MAX_BYTES);assertEquals(1048576,RawIconStore.MAX_ENTRIES);
    assertEquals(250,AppIconDiskCache.COALESCE_MS);assertEquals(5000,AppIconDiskCache.REPLACE_INTERVAL_MS);assertEquals(8L*1024*1024,AppIconDiskCache.MAX_PENDING_BYTES);
  }
  @Test public void publicationAndDetachedDrawDoNotPersistUntilExactAttachedDraw()throws Exception {
    IconDiskCacheRobolectricTest.Fake f=h.app("drawgate");h.catalog=new AppCatalog(h.context,()->{});ImageView view=h.image(64);h.catalog.bind(view,f);h.drain();
    assertNotNull(view.getDrawable());assertEquals(0,h.disk.pendingBytes);assertTrue(view.getDrawable() instanceof AppCatalog.DrawnIcon);
    h.draw(view);assertEquals(0,h.disk.pendingBytes);h.attach(view);h.draw(view);assertTrue(h.disk.pendingBytes>0);assertSame(((BitmapDrawable)view.getDrawable()).getBitmap(),h.disk.pending.values().iterator().next().bitmap);
    h.flush();AppIconDiskCache.Key key=h.bg(()->h.disk.key(f,64,h.context.getResources().getConfiguration().toString()));assertNotNull(h.read(key));
  }
  @Test public void hiddenTransparentClippedAndReboundDrawsCannotPersistOldBitmap()throws Exception {
    IconDiskCacheRobolectricTest.Fake f=h.app("hidden"),other=h.app("rebound");h.catalog=new AppCatalog(h.context,()->{});ImageView view=h.image(64);h.attach(view);h.catalog.bind(view,f);h.drain();Drawable original=view.getDrawable();
    view.setAlpha(0);h.draw(view);assertEquals(0,h.disk.pendingBytes);view.setAlpha(1);
    ((View)view.getParent()).setAlpha(0);h.draw(view);assertEquals(0,h.disk.pendingBytes);((View)view.getParent()).setAlpha(1);
    Canvas clip=new Canvas(h.bitmap(64,Color.TRANSPARENT));clip.clipRect(0,0,0,0);view.draw(clip);assertEquals(0,h.disk.pendingBytes);
    view.setVisibility(View.INVISIBLE);h.draw(view);assertEquals(0,h.disk.pendingBytes);view.setVisibility(View.VISIBLE);
    h.catalog.bind(view,other);original.draw(new Canvas(h.bitmap(64,Color.TRANSPARENT)));assertEquals(0,h.disk.pendingBytes);h.drain();h.draw(view);assertTrue(h.disk.pendingBytes>0);
    h.flush();assertNull(h.read(h.bg(()->h.disk.key(f,64,h.context.getResources().getConfiguration().toString()))));
  }
  @Test public void obsoleteSizeGenerationAndClosedCatalogDrawsCannotPersist()throws Exception {
    IconDiskCacheRobolectricTest.Fake f=h.app("staledraw");h.catalog=new AppCatalog(h.context,()->{});ImageView view=h.image(64);h.attach(view);h.catalog.bind(view,f);h.drain();Drawable old=view.getDrawable();
    view.setLayoutParams(new FrameLayout.LayoutParams(32,32));old.draw(new Canvas(h.bitmap(64,Color.TRANSPARENT)));assertEquals(0,h.disk.pendingBytes);
    view.setLayoutParams(new FrameLayout.LayoutParams(64,64));h.catalog.invalidate();old.draw(new Canvas(h.bitmap(64,Color.TRANSPARENT)));assertEquals(0,h.disk.pendingBytes);
    h.catalog.bind(view,f);h.drain();Drawable last=view.getDrawable();h.catalog.close();last.draw(new Canvas(h.bitmap(64,Color.TRANSPARENT)));assertEquals(0,h.disk.pendingBytes);
  }
  @Test public void sharedBitmapIsNotRecycledWhenRamEntryIsEvictedBeforeWrite()throws Exception {
    IconDiskCacheRobolectricTest.Fake f=h.app("lifetime");h.catalog=new AppCatalog(h.context,()->{});ImageView view=h.image(64);h.attach(view);h.catalog.bind(view,f);h.drain();Bitmap original=((BitmapDrawable)view.getDrawable()).getBitmap();h.draw(view);
    h.catalog.icons.evictAll();h.catalog.close();assertFalse(original.isRecycled());h.flush();Bitmap restored=h.read(h.bg(()->h.disk.key(f,64,h.context.getResources().getConfiguration().toString())));assertNotNull(restored);assertTrue(original.sameAs(restored));
  }
  @Test public void unsupportedBitmapConfigsAndMutabilityContractsSkipRatherThanConvert()throws Exception {
    AppIconDiskCache.Key key=h.key(h.app("config"),32);Bitmap rgb=Bitmap.createBitmap(32,32,Bitmap.Config.RGB_565);rgb.setDensity(Bitmap.DENSITY_NONE);h.disk.afterDraw(key,rgb);assertEquals(0,h.disk.pendingBytes);
    Bitmap alpha=Bitmap.createBitmap(32,32,Bitmap.Config.ALPHA_8);alpha.setDensity(Bitmap.DENSITY_NONE);h.disk.afterDraw(key,alpha);assertEquals(0,h.disk.pendingBytes);
  }
  @Test public void opaqueAndUnpremultipliedNativeFlagsRoundTripExactly()throws Exception {
    IconDiskCacheRobolectricTest.Fake f=h.app("flags");AppIconDiskCache.Key key=h.key(f,32);
    Bitmap raw=h.bitmap(32,Color.GREEN);raw.setPremultiplied(false);raw.setPixel(1,2,0x40123456);h.write(key,raw);Bitmap restored=h.read(key);assertNotNull(restored);assertFalse(restored.isPremultiplied());assertEquals(raw.getPixel(1,2),restored.getPixel(1,2));
    Bitmap opaque=h.bitmap(32,Color.BLUE);opaque.setHasAlpha(false);h.write(key,opaque);restored=h.read(key);assertNotNull(restored);assertFalse(restored.hasAlpha());assertEquals(opaque.getPixel(3,3),restored.getPixel(3,3));
  }
  @Test public void legacyPngDirectoryIsRemovedWithoutReadingOrConvertingIcons()throws Exception {
    File legacy=new File(h.cache,"app-icons-png-v1");String filename=AppIconDiskCache.hash("namespace")+"_"+AppIconDiskCache.hash("identity")+".png";
    h.bg(()->{assertTrue(legacy.mkdir());try(OutputStream out=new FileOutputStream(new File(legacy,filename))){out.write(new byte[]{1,2,3,4});}return null;});
    h.bg(()->h.disk.root());assertFalse(legacy.exists());assertArrayEquals(new String[0],h.bg(()->h.disk.root().list()));
  }
  @Test public void coalescesDrawsAndEnforcesFiveSecondReplacementInterval()throws Exception {
    AppIconDiskCache.Key a=h.key(h.app("batch1"),32),b=h.key(h.app("batch2"),32);h.disk.afterDraw(a,h.bitmap(32,Color.RED));h.disk.afterDraw(b,h.bitmap(32,Color.BLUE));
    assertEquals(2,h.disk.pending.size());assertEquals(1,h.disk.writer.getQueue().size());assertTrue(h.disk.scheduled.getDelay(TimeUnit.MILLISECONDS)<=250);h.flush();
    h.disk.afterDraw(h.key(h.app("later"),32),h.bitmap(32,Color.GREEN));assertTrue(h.disk.scheduled.getDelay(TimeUnit.MILLISECONDS)>4500);
    h.disk.writer.submit(()->{h.disk.scheduled.cancel(false);h.disk.flush();}).get(15,TimeUnit.SECONDS);
    assertEquals(1,h.disk.pending.size());assertTrue(h.disk.scheduled.getDelay(TimeUnit.MILLISECONDS)>4500);h.flush();
  }
  static class Paused extends AppIconDiskCache {
    volatile String phase;final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
    Paused(Context c){super(c,MAX_BYTES,MAX_ENTRIES);}
    @Override void checkpoint(String where) {
      if(where.equals(phase)){entered.countDown();try{if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Timed out");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}}
    }
  }
  void invalidationAt(String phase)throws Exception {
    h.disk.writer.shutdownNow();Paused service=new Paused(h.context);h.disk=service;h.releases.add(service.release);
    IconDiskCacheRobolectricTest.Fake f=h.app("race"+phase);AppIconDiskCache.Key old=h.key(f,32);h.write(old,h.bitmap(32,Color.RED));
    service.phase=phase;service.afterDraw(old,h.bitmap(32,Color.BLUE));
    Future<?> task=h.work.submit(()->{try{h.flush(service);}catch(Exception e){throw new RuntimeException(e);}});
    assertTrue(service.entered.await(10,TimeUnit.SECONDS));
    // The UI invalidation has no IO or writer lock. A separate reader owns its own FD.
    service.invalidatePackage(f.packageName);
    ExecutorService reader=Executors.newSingleThreadExecutor();
    try{assertNull(reader.submit(()->service.read(old)).get(2,TimeUnit.SECONDS));}finally{reader.shutdownNow();}
    service.phase=null;service.release.countDown();task.get(15,TimeUnit.SECONDS);
    assertNull(h.read(old));AppIconDiskCache.Key fresh=h.key(f,32);h.flush();assertNull(h.read(fresh));
    h.write(fresh,h.bitmap(32,Color.GREEN));assertEquals(Color.GREEN,h.read(fresh).getPixel(0,0));
  }
  @Test public void invalidationDuringBitmapCopyCannotPublishStalePixels()throws Exception{invalidationAt("copy");}
  @Test public void invalidationImmediatelyBeforeRenameCannotPublishStalePixels()throws Exception{invalidationAt("beforeRename");}
  @Test public void invalidationImmediatelyAfterRenameCannotPublishStalePixels()throws Exception{invalidationAt("afterRename");}
  @Test public void fdBoundReaderKeepsOldSnapshotAcrossAtomicReplacement()throws Exception {
    RawIconStore.Entry old=entry("same",16,1);commit(Arrays.asList(old),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);
    RawIconStore.Snapshot held=h.bg(()->new RawIconStore.Snapshot(target,1,probe,RawIconStore.MAX_BYTES));RawIconStore.Entry changed=entry("same",16,2);changed.pixels[0]++;changed.checksum=RawIconStore.digest().digest(changed.pixels);
    try{commit(Arrays.asList(changed),RawIconStore.MAX_BYTES,RawIconStore.MAX_ENTRIES);assertArrayEquals(old.pixels,h.bg(()->held.pixels(held.find(old.name()))));}finally{h.bg(()->{held.close();return null;});}
  }
}
