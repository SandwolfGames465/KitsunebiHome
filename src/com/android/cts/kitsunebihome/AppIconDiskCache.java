package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.*;
import android.graphics.*;
import android.os.*;
import android.system.*;
import java.io.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicLong;

/** Process-shared disposable native pixels. UI calls only retain exact, already-drawn bitmaps.
 * All filesystem, pixel transfer, hashing and synced replacement work is worker-only. */
class AppIconDiskCache {
  static final long MAX_BYTES=96L*1024*1024,MAX_PENDING_BYTES=8L*1024*1024;
  static final int MAX_ENTRIES=1048576,MAX_PIXELS=1024,MAX_FILE_BYTES=8*1024*1024;
  static final String DIRECTORY="app-icons-raw-v1",RENDERER="AppIcon-raw-v1-no-upscale-recovery";
  static final long COALESCE_MS=250,REPLACE_INTERVAL_MS=5000;
  private static AppIconDiskCache shared;
  static synchronized AppIconDiskCache shared(Context context) {
    if(shared==null)shared=new AppIconDiskCache(context,MAX_BYTES,MAX_ENTRIES);return shared;
  }
  final Context context;final long maxBytes;final int maxEntries;
  final String filename;
  final Handler main=new Handler(Looper.getMainLooper());
  final Set<Runnable> retries=Collections.newSetFromMap(new WeakHashMap<Runnable,Boolean>());
  final ScheduledThreadPoolExecutor writer=new ScheduledThreadPoolExecutor(1,r->new Thread(r,"launcher-icon-disk"));
  static final class Revision {
    final long value;final boolean dirty;
    Revision(long value,boolean dirty){this.value=value;this.dirty=dirty;}
  }
  /** One immutable atomic snapshot avoids torn package/global revision reads.
   * allowed=0 accepts an on-disk startup generation; -1 accepts no file. */
  static final class State {
    final Revision all;final Map<String,Revision> packages;final long allowed;
    State(Revision all,Map<String,Revision> packages,long allowed){this.all=all;this.packages=packages;this.allowed=allowed;}
    Revision revision(String namespace){Revision r=packages.get(namespace);return r==null?new Revision(0,false):r;}
    State allowed(long generation){return new State(all,packages,generation);}
    State cleaned(long generation) {
      Map<String,Revision> clean=new HashMap<String,Revision>();
      for(Map.Entry<String,Revision> e:packages.entrySet())clean.put(e.getKey(),new Revision(e.getValue().value,false));
      return new State(new Revision(all.value,false),Collections.unmodifiableMap(clean),generation);
    }
  }
  final AtomicReference<State> state=new AtomicReference<State>(new State(new Revision(0,false),Collections.<String,Revision>emptyMap(),0));
  final LinkedHashMap<String,Pending> pending=new LinkedHashMap<String,Pending>();
  final Map<Bitmap,Boolean> drawn=Collections.synchronizedMap(new WeakHashMap<Bitmap,Boolean>());
  final LinkedHashMap<String,Long> recency=new LinkedHashMap<String,Long>(16,.75f,true);
  final AtomicLong clock=new AtomicLong();
  long tick(){
    long old,next;
    do{old=clock.get();next=Math.max(old==Long.MAX_VALUE?old:old+1,System.currentTimeMillis());}while(!clock.compareAndSet(old,next));
    return next;
  }
  void advance(long value){
    long old;
    do{old=clock.get();if(old>=value)return;}while(!clock.compareAndSet(old,value));
  }
  long pendingBytes,lastCommit=Long.MIN_VALUE;int outstanding;
  ScheduledFuture<?> scheduled;
  File directory;
  byte[] probe;
  final int order=ByteOrder.nativeOrder()==ByteOrder.LITTLE_ENDIAN?1:2;
  AppIconDiskCache(Context context,long bytes,int entries) {
    this(context,bytes,entries,"Icons.db");
  }
  AppIconDiskCache(Context context,long bytes,int entries,String filename) {
    if(!filename.equals("Icons.db")&&!filename.equals("Channelogos.db"))throw new IllegalArgumentException("Unknown raw store");
    this.filename=filename;this.context=context.getApplicationContext();maxBytes=Math.min(bytes,MAX_BYTES);maxEntries=Math.min(entries,MAX_ENTRIES);
    writer.setRemoveOnCancelPolicy(true);writer.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
  }
  static void workerOnly(){if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Icon disk IO on main thread");}
  static String hash(String value) {
    try{return RawIconStore.hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8")));}
    catch(Exception unavailable){throw new IllegalStateException(unavailable);}
  }
  static void field(StringBuilder out,Object value){String s=String.valueOf(value);out.append(s.length()).append(':').append(s);}
  static final class Key {
    final String pkg,name,namespace;final int size;final long all,epoch;
    Key(String pkg,String name,int size,long all,long epoch){this.pkg=pkg;this.name=name;this.namespace=hash(pkg);this.size=size;this.all=all;this.epoch=epoch;}
  }
  boolean valid(Key key){return valid(key,state.get());}
  boolean valid(Key key,State s){return key!=null&&key.all==s.all.value&&key.epoch==s.revision(key.pkg).value;}
  Key key(ApplicationInfo app,int size,String config) {
    workerOnly();
    if(app==null||app.packageName==null||HomeShortcuts.key(app.packageName)||size<1||size>MAX_PIXELS)return null;
    State before=state.get();
    try {
      PackageInfo p=context.getPackageManager().getPackageInfo(app.packageName,0);StringBuilder identity=new StringBuilder();
      field(identity,RENDERER);field(identity,Build.FINGERPRINT);field(identity,Build.VERSION.SDK_INT);
      field(identity,app.packageName);field(identity,android.os.Process.myUid());field(identity,app.uid);
      field(identity,Build.VERSION.SDK_INT>=28?Api28.version(p):(long)p.versionCode);field(identity,p.versionName);field(identity,p.lastUpdateTime);field(identity,p.firstInstallTime);
      field(identity,size);field(identity,context.getResources().getDisplayMetrics().densityDpi);field(identity,config);field(identity,app.icon);field(identity,app.enabled);
      ArrayList<String> paths=new ArrayList<String>();for(String path:AppIcon.apks(app))if(path!=null)paths.add(path);Collections.sort(paths);
      for(String path:paths){File file=new File(path);field(identity,file.getCanonicalPath());field(identity,file.length());field(identity,file.lastModified());}
      String namespace=hash(app.packageName);
      return new Key(app.packageName,namespace+"_"+hash(identity.toString()),size,before.all.value,before.revision(app.packageName).value);
    }catch(PackageManager.NameNotFoundException|IOException|RuntimeException unavailable){return null;}
  }
  static final class Api28 {static long version(PackageInfo info){return info.getLongVersionCode();}}
  static boolean name(String value){return value!=null&&value.matches("[0-9a-f]{64}_[0-9a-f]{64}");}
  synchronized File root()throws IOException {
    workerOnly();
    if(directory==null) {
      File parent=context.getCacheDir().getCanonicalFile(),next=new File(parent,DIRECTORY);
      canonical(next);if(!next.isDirectory()&&!next.mkdirs())throw new IOException("Icon cache unavailable");
      File temporary=new File(next,filename+".tmp");canonical(temporary);if(temporary.exists()&&!temporary.delete())throw new IOException("Stale raw snapshot");
      if(filename.equals("Icons.db")) {
        File legacy=new File(next,"Thumbs.db"),icons=new File(next,filename),oldTemp=new File(next,"Thumbs.db.tmp");canonical(legacy);canonical(icons);canonical(oldTemp);
        if(oldTemp.exists()&&!oldTemp.delete())throw new IOException("Stale legacy raw snapshot");
        if(!icons.exists()&&legacy.isFile()&&!legacy.renameTo(icons))throw new IOException("Legacy raw snapshot");
        if(icons.exists()&&legacy.exists()&&!legacy.delete())throw new IOException("Duplicate legacy raw snapshot");
        migrate(new File(parent,"app-icons-png-v1"));
      }
      directory=next;
    }
    canonical(directory);return directory;
  }
  static void canonical(File file)throws IOException {if(!file.getCanonicalFile().equals(file.getAbsoluteFile()))throw new IOException("Noncanonical icon cache");}
  static void migrate(File old)throws IOException {
    // Never recurse into or follow a symlink. Only remove known entries in our exact old directory.
    if(!old.getCanonicalFile().equals(old.getAbsoluteFile()))return;
    File[] files=old.listFiles();if(files==null)return;
    for(File f:files) {
      String n=f.getName();if(n.matches("[0-9a-f]{64}_[0-9a-f]{64}\\.png(\\.bak|\\.new)?")) {
        if(!f.getCanonicalFile().equals(f.getAbsoluteFile())||f.isFile())f.delete();
      }
    }
    old.delete();
  }
  File file(String name)throws IOException {
    workerOnly();if(!name(name))throw new IOException("Invalid icon key");return container();
  }
  File container()throws IOException {File f=new File(root(),filename);canonical(f);return f;}
  File temporary()throws IOException {File f=new File(root(),filename+".tmp");canonical(f);return f;}
  synchronized byte[] probe() {
    workerOnly();
    if(probe==null) {
      Bitmap b=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);
      b.setPixel(0,0,0xff123456);b.setPixel(1,0,0x80abcdef);b.setPixel(0,1,0x01020408);b.setPixel(1,1,0xfffedcba);
      ByteBuffer bytes=ByteBuffer.allocate(b.getRowBytes()*2);b.copyPixelsToBuffer(bytes);
      byte[] raw=bytes.array();probe=new byte[16];System.arraycopy(raw,0,probe,0,8);System.arraycopy(raw,b.getRowBytes(),probe,8,8);
      b.recycle();
    }
    return probe;
  }
  boolean allowed(State s,long generation){return s.allowed==0||s.allowed==generation;}
  Bitmap read(Key key) {
    workerOnly();State before=state.get();
    if(!valid(key,before)||before.all.dirty||before.revision(key.pkg).dirty)return null;
    try(RawIconStore.Snapshot snapshot=new RawIconStore.Snapshot(container(),order,probe(),maxBytes)) {
      if(!allowed(before,snapshot.generation))return null;
      RawIconStore.Entry entry=snapshot.find(key.name);
      if(entry==null||key.size>0&&(entry.width!=key.size||entry.height!=key.size))return null;
      // Hash the bounded source payload before any Bitmap construction.
      byte[] pixels=snapshot.pixels(entry);
      Bitmap bitmap=Bitmap.createBitmap(entry.width,entry.height,Bitmap.Config.ARGB_8888);
      bitmap.setHasAlpha((entry.flags&RawIconStore.ALPHA)!=0);bitmap.setPremultiplied((entry.flags&RawIconStore.PREMULTIPLIED)!=0);
      int stride=bitmap.getRowBytes();
      if(stride!=entry.stride) {
        byte[] packed=new byte[stride*entry.height];
        for(int row=0;row<entry.height;row++)System.arraycopy(pixels,row*entry.stride,packed,row*stride,entry.width*4);
        pixels=packed;
      }
      bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels));bitmap.setDensity(Bitmap.DENSITY_NONE);
      if(state.get()!=before||!valid(key))return null;
      advance(snapshot.latest);
      synchronized(recency){recency.put(key.name,tick());while(recency.size()>4096)recency.remove(recency.keySet().iterator().next());}
      return bitmap;
    }catch(IOException|RuntimeException unavailable){return null;}
  }
  static final class Pending {
    final Key key;final Bitmap bitmap;final long bytes;
    Pending(Key key,Bitmap bitmap,long bytes){this.key=key;this.bitmap=bitmap;this.bytes=bytes;}
  }
  /** Called only by the catalog's exact-draw callback, never by publication or decoding. */
  boolean afterDraw(Key key,Bitmap bitmap) {
    // Invalid/unsupported work is terminal. Only bounded writer backpressure requests a retry.
    if(!valid(key)||bitmap==null||bitmap.isRecycled()||bitmap.getConfig()!=Bitmap.Config.ARGB_8888||bitmap.getDensity()!=Bitmap.DENSITY_NONE||bitmap.getWidth()>MAX_PIXELS||bitmap.getHeight()>MAX_PIXELS||key.size>0&&(bitmap.getWidth()!=key.size||bitmap.getHeight()!=key.size))return true;
    long bytes=bitmap.getAllocationByteCount();
    synchronized(this) {
      if(writer.isShutdown()||bytes>MAX_PENDING_BYTES)return true;
      Pending existing=pending.get(key.name);
      if(existing!=null&&!valid(existing.key)){pending.remove(key.name);pendingBytes-=existing.bytes;outstanding--;}
      if(drawn.containsKey(bitmap)||pending.containsKey(key.name))return true;
      if(outstanding>=8||bytes>MAX_PENDING_BYTES-pendingBytes)return false;
      pending.put(key.name,new Pending(key,bitmap,bytes));pendingBytes+=bytes;outstanding++;drawn.put(bitmap,true);schedule();return true;
    }
  }
  /** Weak callbacks retain neither offscreen views nor an unbounded bitmap backlog.
   * The completed-draw owner rechecks visibility, identity and generation when capacity opens. */
  synchronized void retry(Runnable owner) {
    if(writer.isShutdown())return;
    if(outstanding<8&&pendingBytes==0)main.post(owner);
    else retries.add(owner);
  }
  synchronized void schedule() {
    if(scheduled!=null&&!scheduled.isDone()||writer.isShutdown())return;
    long now=SystemClock.elapsedRealtime(),delay=COALESCE_MS;
    if(lastCommit!=Long.MIN_VALUE)delay=Math.max(delay,REPLACE_INTERVAL_MS-Math.max(0,now-lastCommit));
    scheduled=writer.schedule(this::flush,delay,TimeUnit.MILLISECONDS);
  }
  void invalidatePackage(String pkg) {
    String namespace=pkg;State old,next;
    do {
      old=state.get();Map<String,Revision> revisions=new HashMap<String,Revision>(old.packages);Revision all=old.all;
      if(namespace==null)all=new Revision(all.value+1,true);
      else{Revision r=old.revision(namespace);revisions.put(namespace,new Revision(r.value+1,true));}
      next=new State(all,Collections.unmodifiableMap(revisions),old.allowed);
    }while(!state.compareAndSet(old,next));
    synchronized(this){schedule();}
  }
  RawIconStore.Entry copy(Pending pending,State snapshot)throws IOException {
    if(!valid(pending.key,snapshot))return null;Bitmap b=pending.bitmap;
    if(b.isRecycled()||b.getConfig()!=Bitmap.Config.ARGB_8888||b.getDensity()!=Bitmap.DENSITY_NONE)return null;
    RawIconStore.Entry entry=new RawIconStore.Entry();entry.namespace=RawIconStore.unhex(pending.key.namespace);entry.identity=RawIconStore.unhex(pending.key.name.substring(65));
    entry.width=b.getWidth();entry.height=b.getHeight();entry.stride=b.getRowBytes();entry.config=RawIconStore.ARGB8888;
    entry.flags=(b.hasAlpha()?RawIconStore.ALPHA:0)|(b.isPremultiplied()?RawIconStore.PREMULTIPLIED:0);entry.length=(long)entry.stride*entry.height;
    entry.recency=tick();entry.checksum=new byte[32];entry.validate();
    ByteBuffer bytes=ByteBuffer.allocate((int)entry.length);b.copyPixelsToBuffer(bytes);entry.pixels=bytes.array();entry.checksum=RawIconStore.digest().digest(entry.pixels);
    return entry;
  }
  /** Single scheduled writer; reads retain their own descriptor and never acquire this lane. */
  void flush() {
    workerOnly();List<Pending> batch;
    synchronized(this){
      scheduled=null;
      if(lastCommit!=Long.MIN_VALUE&&SystemClock.elapsedRealtime()-lastCommit<REPLACE_INTERVAL_MS){schedule();return;}
      batch=new ArrayList<Pending>(pending.values());pending.clear();
    }
    State before=state.get();RawIconStore.Snapshot old=null;
    try {
      List<RawIconStore.Entry> additions=new ArrayList<RawIconStore.Entry>();
      checkpoint("copy");
      for(Pending p:batch){RawIconStore.Entry e=copy(p,before);if(e!=null)additions.add(e);}
      boolean dirty=before.all.dirty;
      for(Revision r:before.packages.values())dirty|=r.dirty;
      if(additions.isEmpty()&&!dirty)return;
      File target=container(),temp=temporary();
      try{old=new RawIconStore.Snapshot(target,order,probe(),maxBytes);}catch(IOException invalid){}
      if(old!=null&&!allowed(before,old.generation)){old.close();old=null;}
      if(old!=null)advance(old.latest);
      for(RawIconStore.Entry e:additions)e.recency=tick();
      final Map<String,Long> recencies; synchronized(recency){recencies=new HashMap<String,Long>(recency);}
      final Set<String> dirtyNamespaces=new HashSet<String>();
      for(Map.Entry<String,Revision> revision:before.packages.entrySet())if(revision.getValue().dirty)dirtyNamespaces.add(hash(revision.getKey()));
      RawIconStore.Filter filter=e->{
        Long recent=recencies.get(e.name());if(recent!=null)e.recency=recent;
        return e.pixels!=null||!before.all.dirty&&!dirtyNamespaces.contains(RawIconStore.hex(e.namespace));
      };
      long previousGeneration=old==null?-1:old.generation;
      long generation=(System.nanoTime()&Long.MAX_VALUE);if(generation==0||generation==previousGeneration)generation=Math.max(1,previousGeneration+1);
      RawIconStore.replace(temp,old,additions,filter,maxBytes,maxEntries,generation,order,probe());
      State staging=before.allowed(previousGeneration);
      // Once staging is installed, no reader may accept the new name until the final CAS.
      if(!state.compareAndSet(before,staging))return;
      checkpoint("beforeRename");
      if(state.get()!=staging)return;
      Os.rename(temp.getPath(),target.getPath());
      synchronized(this){lastCommit=SystemClock.elapsedRealtime();}
      checkpoint("afterRename");
      // An invalidation racing rename keeps the old permitted generation and dirty revisions.
      if(state.compareAndSet(staging,staging.cleaned(generation))) {
        syncDirectory(root());
      }
    }catch(IOException|RuntimeException|ErrnoException unavailable){/* Disposable miss, old committed bytes stay or new generation stays rejected. */}
    finally {
      if(old!=null)try{old.close();}catch(IOException ignored){}
      try{File temp=temporary();if(temp.exists())temp.delete();}catch(IOException|RuntimeException ignored){}
      List<Runnable> retry;
      synchronized(this){for(Pending p:batch){pendingBytes-=p.bytes;outstanding--;}if(!pending.isEmpty())schedule();retry=new ArrayList<Runnable>(retries);retries.clear();}
      for(Runnable owner:retry)main.post(owner);
    }
  }
  void checkpoint(String phase){}
  static void syncDirectory(File directory) {
    FileDescriptor fd=null;
    try{fd=Os.open(directory.getPath(),OsConstants.O_RDONLY,0);Os.fsync(fd);}
    catch(ErrnoException|RuntimeException unsupported){}
    finally{if(fd!=null)try{Os.close(fd);}catch(ErrnoException ignored){}}
  }
}
