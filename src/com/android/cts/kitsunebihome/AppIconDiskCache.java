package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.*;
import android.graphics.*;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/** Disposable, process-shared private PNGs. Every filesystem operation is worker-only.
 * AtomicFile supplies crash-safe replacement; io protects its otherwise unsynchronized API.
 * Readers never wait for a writer: a busy disk lane is simply a cache miss. */
final class AppIconDiskCache {
  static final long MAX_BYTES=32L*1024*1024, MAX_PENDING_BYTES=8L*1024*1024;
  static final int MAX_ENTRIES=2048, MAX_PIXELS=1024, MAX_FILE_BYTES=8*1024*1024;
  static final String DIRECTORY="app-icons-png-v1", RENDERER="AppIcon-v2-visible-recovery-no-upscale";
  private static AppIconDiskCache shared;
  static synchronized AppIconDiskCache shared(Context context) {
    if(shared==null)shared=new AppIconDiskCache(context,MAX_BYTES,MAX_ENTRIES);
    return shared;
  }
  final Context context;
  final long maxBytes;
  final int maxEntries;
  final ReentrantLock io=new ReentrantLock();
  static final class Revision {
    final long value;final boolean dirty;
    Revision(long value,boolean dirty){this.value=value;this.dirty=dirty;}
  }
  final AtomicReference<Revision> allEpoch=new AtomicReference<Revision>(new Revision(0,false));
  final ConcurrentHashMap<String,AtomicReference<Revision>> epochs=new ConcurrentHashMap<String,AtomicReference<Revision>>();
  final ThreadPoolExecutor writer=new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,
      new ArrayBlockingQueue<Runnable>(8),r->new Thread(r,"launcher-icon-disk"),new ThreadPoolExecutor.AbortPolicy());
  long pendingBytes;
  File directory;
  boolean prepared;
  AppIconDiskCache(Context context,long bytes,int entries) {
    this.context=context.getApplicationContext();maxBytes=bytes;maxEntries=entries;
  }
  static void workerOnly() {
    if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Icon disk IO on main thread");
  }
  static String hash(String value) {
    try {
      byte[] data=MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));
      char[] text=new char[data.length*2],hex="0123456789abcdef".toCharArray();
      for(int n=0;n<data.length;n++){text[2*n]=hex[(data[n]>>>4)&15];text[2*n+1]=hex[data[n]&15];}
      return new String(text);
    }catch(Exception unavailable){throw new IllegalStateException(unavailable);}
  }
  static void field(StringBuilder out,Object value) {
    String s=String.valueOf(value);out.append(s.length()).append(':').append(s);
  }
  AtomicReference<Revision> epoch(String pkg) {
    AtomicReference<Revision> fresh=new AtomicReference<Revision>(new Revision(0,false)),old=epochs.putIfAbsent(pkg,fresh);
    return old==null?fresh:old;
  }
  static void invalidate(AtomicReference<Revision> slot) {
    Revision old;
    do{old=slot.get();}while(!slot.compareAndSet(old,new Revision(old.value+1,true)));
  }
  static final class Key {
    final String pkg,name;
    final int size;
    final long all,epoch;
    Key(String pkg,String name,int size,long all,long epoch){this.pkg=pkg;this.name=name;this.size=size;this.all=all;this.epoch=epoch;}
  }
  boolean valid(Key key) {return key!=null&&key.all==allEpoch.get().value&&key.epoch==epoch(key.pkg).get().value;}
  /** No persistence for shortcut pseudo-packages: their mutable artwork has a separate store. */
  Key key(ApplicationInfo app,int size,String config) {
    workerOnly();
    if(app==null||app.packageName==null||HomeShortcuts.key(app.packageName)||size<1||size>MAX_PIXELS)return null;
    long all=allEpoch.get().value,revision=epoch(app.packageName).get().value;
    try {
      PackageInfo p=context.getPackageManager().getPackageInfo(app.packageName,0);
      StringBuilder identity=new StringBuilder();
      field(identity,RENDERER);field(identity,Build.FINGERPRINT);field(identity,Build.VERSION.SDK_INT);
      field(identity,app.packageName);field(identity,android.os.Process.myUid());field(identity,app.uid);
      field(identity,Build.VERSION.SDK_INT>=28?Api28.version(p):(long)p.versionCode);field(identity,p.versionName);field(identity,p.lastUpdateTime);field(identity,p.firstInstallTime);
      field(identity,size);field(identity,context.getResources().getDisplayMetrics().densityDpi);field(identity,config);
      field(identity,app.icon);field(identity,app.enabled);
      ArrayList<String> paths=new ArrayList<String>();
      for(String path:AppIcon.apks(app))if(path!=null)paths.add(path);
      Collections.sort(paths);
      for(String path:paths){File file=new File(path);field(identity,file.getCanonicalPath());field(identity,file.length());field(identity,file.lastModified());}
      String namespace=hash(app.packageName);
      return new Key(app.packageName,namespace+"_"+hash(identity.toString())+".png",size,all,revision);
    }catch(PackageManager.NameNotFoundException|IOException|RuntimeException unavailable){return null;}
  }
  static final class Api28 {static long version(PackageInfo info){return info.getLongVersionCode();}}
  File root()throws IOException {
    workerOnly();
    if(directory==null)directory=new File(context.getCacheDir().getCanonicalFile(),DIRECTORY);
    if(!directory.getCanonicalFile().equals(directory))throw new IOException("Noncanonical icon cache");
    if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Icon cache unavailable");
    return directory;
  }
  static boolean name(String value) {return value.matches("[0-9a-f]{64}_[0-9a-f]{64}\\.png");}
  File file(String name)throws IOException {
    if(!name(name))throw new IOException("Invalid icon key");
    File result=new File(root(),name);
    for(String suffix:new String[]{"",".bak",".new"}) {
      File part=new File(result+suffix);
      if(!part.getCanonicalFile().equals(part.getAbsoluteFile()))throw new IOException("Noncanonical icon entry");
    }
    return result;
  }
  File[] files()throws IOException {
    File[] files=root().listFiles();if(files==null)throw new IOException("Unreadable icon cache");return files;
  }
  void prepare()throws IOException {
    if(prepared)return;
    // Recover old AtomicFile backups without ever accepting incomplete new-file bytes.
    for(File f:files()) {
      String n=f.getName();
      String base=n.endsWith(".bak")||n.endsWith(".new")?n.substring(0,n.length()-4):n;
      if(name(base)&&!f.getCanonicalFile().equals(f.getAbsoluteFile())){f.delete();continue;}
      if(n.endsWith(".bak")&&name(n.substring(0,n.length()-4))) {
        File target=file(n.substring(0,n.length()-4));
        try(InputStream ignored=new AtomicFile(target).openRead()){}catch(IOException bad){new AtomicFile(target).delete();}
      }else if(n.endsWith(".new")&&name(n.substring(0,n.length()-4))&&f.getCanonicalFile().equals(f.getAbsoluteFile()))f.delete();
    }
    trim(0,0,null);prepared=true;
  }
  Bitmap read(Key key) {
    workerOnly();
    if(!valid(key)||!io.tryLock())return null;
    try {
      prepare();purge();if(!valid(key)||allEpoch.get().dirty||epoch(key.pkg).get().dirty)return null;
      File f=file(key.name);AtomicFile atomic=new AtomicFile(f);
      BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;options.inScaled=false;
      // Stream two bounded passes instead of retaining duplicate multi-MiB encoded arrays on old phones.
      try(FileInputStream raw=atomic.openRead();BufferedInputStream in=new BufferedInputStream(raw,8192)) {
        if(raw.getChannel().size()>MAX_FILE_BYTES)throw new IOException("Oversized PNG");
        in.mark(8);byte[] signature=new byte[8];int got=0,n;
        while(got<8&&(n=in.read(signature,got,8-got))>0)got+=n;
        if(got!=8||signature[0]!=(byte)137||signature[1]!=80||signature[2]!=78||signature[3]!=71
            ||signature[4]!=13||signature[5]!=10||signature[6]!=26||signature[7]!=10)throw new IOException("Not a PNG");
        in.reset();BitmapFactory.decodeStream(in,null,options);
      }
      if(options.outWidth!=key.size||options.outHeight!=key.size||key.size>MAX_PIXELS)throw new IOException("Invalid icon bounds");
      options.inJustDecodeBounds=false;options.inPreferredConfig=Bitmap.Config.ARGB_8888;
      Bitmap result;
      try(FileInputStream in=atomic.openRead()) {
        if(in.getChannel().size()>MAX_FILE_BYTES)throw new IOException("Oversized PNG");
        result=BitmapFactory.decodeStream(in,null,options);
      }
      if(result==null)throw new IOException("Corrupt icon");
      if(!valid(key))return null;
      result.setDensity(Bitmap.DENSITY_NONE);f.setLastModified(System.currentTimeMillis());return result;
    }catch(IOException|RuntimeException bad) {
      try{new AtomicFile(file(key.name)).delete();}catch(IOException|RuntimeException ignored){}
      return null;
    }finally{io.unlock();}
  }
  /** Called only after the main-thread bitmap publication, never as a prerequisite to it.
   * Bound retained bitmaps as well as task count; overload is a harmless skipped write. */
  void afterPublish(Key key,Bitmap bitmap) {
    if(!valid(key)||bitmap==null||bitmap.isRecycled()||bitmap.getWidth()!=key.size||bitmap.getHeight()!=key.size)return;
    final long bytes=bitmap.getAllocationByteCount();
    synchronized(this){if(bytes>MAX_PENDING_BYTES-pendingBytes)return;pendingBytes+=bytes;}
    try{writer.execute(()->{try{write(key,bitmap);}finally{synchronized(this){pendingBytes-=bytes;}}});}
    catch(RejectedExecutionException full){synchronized(this){pendingBytes-=bytes;}}
  }
  void write(Key key,Bitmap bitmap) {
    workerOnly();if(!valid(key))return;
    io.lock();
    AtomicFile atomic=null;FileOutputStream stream=null;
    try {
      prepare();purge();if(!valid(key)||allEpoch.get().dirty||epoch(key.pkg).get().dirty)return;
      File target=file(key.name);atomic=new AtomicFile(target);stream=atomic.startWrite();
      final OutputStream destination=stream;
      OutputStream bounded=new FilterOutputStream(destination) {
        long written;
        public void write(int value)throws IOException{if(++written>MAX_FILE_BYTES)throw new IOException("Oversized icon");out.write(value);}
        public void write(byte[] b,int off,int len)throws IOException{written+=len;if(written>MAX_FILE_BYTES)throw new IOException("Oversized icon");out.write(b,off,len);}
      };
      if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,bounded)||!valid(key))throw new IOException("Obsolete icon");
      // A PNG must fit the total quota on its own. Include replacement/entry count in trimming.
      long length=stream.getChannel().size();
      if(length>maxBytes)throw new IOException("Icon exceeds cache quota");
      trim(length,1,key.name);
      if(!valid(key))throw new IOException("Invalidated icon");
      atomic.finishWrite(stream);stream=null;
      if(!valid(key))atomic.delete();
    }catch(IOException|RuntimeException bad){if(atomic!=null&&stream!=null)atomic.failWrite(stream);}
    finally{io.unlock();}
  }
  /** Exact PNG names only, never recurse or follow a volume/path supplied by a package. */
  void trim(long incoming,int count,String replacement)throws IOException {
    ArrayList<File> entries=new ArrayList<File>();long bytes=0;
    for(File f:files())if(name(f.getName())) {
      if(!f.getCanonicalFile().equals(f.getAbsoluteFile())){f.delete();continue;}
      if(f.getName().equals(replacement))continue;
      if(f.isFile()){entries.add(f);bytes+=f.length();}
    }
    Collections.sort(entries,(a,b)->Long.compare(a.lastModified(),b.lastModified()));
    int total=entries.size()+count;
    for(File f:entries) {
      if(bytes+incoming<=maxBytes&&total<=maxEntries)break;
      long size=f.length();new AtomicFile(f).delete();
      if(!f.exists()){bytes-=size;total--;}
    }
    if(bytes+incoming>maxBytes||total>maxEntries)throw new IOException("Cannot trim icon cache");
  }
  /** Epoch change is immediate and nonblocking; physical deletion runs later off the UI.
   * Even a currently compressing older task cannot republish this package into the cache. */
  void invalidatePackage(String pkg) {
    invalidate(pkg==null?allEpoch:epoch(pkg));
    try{writer.execute(()->{
      workerOnly();io.lock();
      try{purge();}catch(IOException|RuntimeException ignored){}finally{io.unlock();}
    });}catch(RejectedExecutionException full){/* The next read/write drains tombstones before using files. */}
  }
  void purge()throws IOException {
    purge(null,allEpoch);
    for(Map.Entry<String,AtomicReference<Revision>> entry:epochs.entrySet())purge(entry.getKey(),entry.getValue());
  }
  void purge(String pkg,AtomicReference<Revision> slot)throws IOException {
    Revision revision=slot.get();if(!revision.dirty)return;
    String prefix=pkg==null?null:hash(pkg)+"_";
    for(File f:files()) {
      String n=f.getName(),base=n.endsWith(".bak")||n.endsWith(".new")?n.substring(0,n.length()-4):n;
      if(name(base)&&(prefix==null||base.startsWith(prefix))) {
        File target=file(base);new AtomicFile(target).delete();
        if(target.exists()||new File(target+".bak").exists()||new File(target+".new").exists())throw new IOException("Icon invalidation incomplete");
      }
    }
    // A concurrent invalidation is not acknowledged by an older cleanup.
    slot.compareAndSet(revision,new Revision(revision.value,false));
  }
}
