package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.util.LruCache;
import android.widget.ImageView;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

/** Activity-owned metadata snapshot and bounded raster cache. No package IO during cell binding.
 * Only explicit package/configuration changes rescan. A stale worker cannot publish after invalidation. */
final class AppCatalog {
  interface Changed { void run(); }
  final Context context;
  final PackageManager pm;
  final AppIconDiskCache disk;
  final Handler main = new Handler(Looper.getMainLooper());
  final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
      new LinkedBlockingQueue<Runnable>(), r -> new Thread(r, "launcher-apps"));
  // Metadata never waits behind resource decoding. Only the icon lane is priority ordered.
  final ThreadPoolExecutor iconWorker = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS,
      new PriorityBlockingQueue<Runnable>(11, (x,y) -> {
        int a=x instanceof IconJob?((IconJob)x).priority:2;
        int b=y instanceof IconJob?((IconJob)y).priority:2;
        if(a!=b)return Integer.compare(a,b);
        return x instanceof IconJob && y instanceof IconJob
            ? Long.compare(((IconJob)x).sequence,((IconJob)y).sequence):0;
      }), r -> new Thread(r, "launcher-icons"));
  final Map<String,IconJob> jobs = new HashMap<String,IconJob>();
  final Set<ImageView> observed = Collections.newSetFromMap(new WeakHashMap<ImageView,Boolean>());
  final Set<ImageView> detached = Collections.newSetFromMap(new WeakHashMap<ImageView,Boolean>());
  long sequence;
  final Changed changed;
  final Set<String> missing = new HashSet<String>();
  final Map<String,ApplicationInfo> pins = new HashMap<String,ApplicationInfo>();
  final Map<String,ApplicationInfo> infos = new HashMap<String,ApplicationInfo>();
  final Map<String,String> labels = new HashMap<String,String>();
  final List<ApplicationInfo> sorted = new ArrayList<ApplicationInfo>();
  final LruCache<String,Bitmap> icons = new LruCache<String,Bitmap>(4 * 1024 * 1024) {
    protected int sizeOf(String key, Bitmap b) { return b.getAllocationByteCount(); }
  };
  final Map<String,List<WeakReference<ImageView>>> waiting = new HashMap<String,List<WeakReference<ImageView>>>();
  final LruCache<String,AppIconDiskCache.Key> diskKeys = new LruCache<String,AppIconDiskCache.Key>(256);
  final Map<ImageView,ApplicationInfo> bound = new WeakHashMap<ImageView,ApplicationInfo>();
  final Map<ImageView,String> requests = new WeakHashMap<ImageView,String>();
  String iconKey(String pkg, int pixels) { return pkg + "@" + pixels + ":" + context.getResources().getDisplayMetrics().densityDpi; }
  int iconSize(ImageView view) {
    android.view.ViewGroup.LayoutParams p=view.getLayoutParams();
    if(p!=null&&p.width>0&&p.height>0)return Math.min(p.width,p.height);
    if(view.getWidth()>0&&view.getHeight()>0)return Math.min(view.getWidth(),view.getHeight());
    return Math.max(1,Math.round(48*context.getResources().getDisplayMetrics().density));
  }
  int generation, scans, iconLoads;
  boolean loaded, scanning, closed;
  String configuration;
  AppCatalog(Context c, Changed changed) {
    context = c.getApplicationContext(); pm = context.getPackageManager(); this.changed = changed;
    disk=AppIconDiskCache.shared(context);
    configuration = config();
  }
  String config() {
    android.content.res.Configuration c = context.getResources().getConfiguration();
    return c.locale + ":" + c.densityDpi + ":" + (c.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK);
  }
  void configurationChanged() { String next = config(); if (!next.equals(configuration)) { configuration = next; invalidate(); } }
  void ensure() { if (!closed && !loaded && !scanning) scan(); }
  void invalidate() {
    if (closed) return;
    generation++; loaded = false; missing.clear(); pins.clear(); icons.evictAll(); diskKeys.evictAll(); cancelJobs();
    ensure();
  }
  void packageChanged(Intent intent) {
    String pkg=intent==null||intent.getData()==null?null:intent.getData().getSchemeSpecificPart();
    String[] packages=intent==null?null:intent.getStringArrayExtra(Intent.EXTRA_CHANGED_PACKAGE_LIST);
    if(pkg!=null)disk.invalidatePackage(pkg);
    else if(packages!=null){for(String name:packages)if(name!=null)disk.invalidatePackage(name);}
    else disk.invalidatePackage(null);
    invalidate();
  }
  void scan() {
    scanning = true; scans++; final int token = generation;
    worker.execute(() -> {
      final Map<String,ApplicationInfo> next = new LinkedHashMap<String,ApplicationInfo>();
      final Map<String,String> names = new HashMap<String,String>();
      boolean ok = false;
      try {
        for (String category : new String[] {Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER}) {
          List<ResolveInfo> result = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0);
          if (result == null) continue;
          for (ResolveInfo r : result) {
            if (r.activityInfo == null || r.activityInfo.applicationInfo == null) continue;
            ApplicationInfo i = r.activityInfo.applicationInfo;
            if (!context.getPackageName().equals(i.packageName)) next.put(i.packageName, i);
          }
        }
        for (ApplicationInfo i : next.values()) {
          CharSequence label = i.loadLabel(pm); names.put(i.packageName, label == null ? i.packageName : label.toString());
        }
        ok = true;
      } catch (RuntimeException unavailable) { /* Keep the last usable snapshot. */ }
      final List<ApplicationInfo> order = new ArrayList<ApplicationInfo>(next.values());
      if (ok) Collections.sort(order, (x,y) -> names.get(x.packageName).compareToIgnoreCase(names.get(y.packageName)));
      final boolean success = ok;
      main.post(() -> {
        if (closed) return;
        scanning = false;
        if (token != generation) { ensure(); return; }
        loaded = true;
        if (success) {
          infos.clear(); infos.putAll(next); labels.clear(); labels.putAll(names);
          sorted.clear(); sorted.addAll(order); changed.run();
        }
      });
    });
  }
  String label(ApplicationInfo i) { String s = labels.get(i.packageName); return s == null ? (i.nonLocalizedLabel == null ? i.packageName : i.nonLocalizedLabel.toString()) : s; }
  ApplicationInfo info(String pkg) throws PackageManager.NameNotFoundException {
    if (HomeShortcuts.key(pkg)) return HomeShortcuts.info(context,pkg);
    ApplicationInfo i = infos.get(pkg);
    if (i != null) return i;
    // Pins can name non-launchable packages. Resolve each such pin once, not on every bind.
    i = pins.get(pkg); if (i != null) return i;
    if (missing.contains(pkg)) throw new PackageManager.NameNotFoundException(pkg);
    try {
      i = pm.getApplicationInfo(pkg, 0); pins.put(pkg, i);
      final ApplicationInfo pin = i; final int token = generation;
      worker.execute(() -> {
        CharSequence value;
        try { value = pin.loadLabel(pm); } catch (RuntimeException gone) { return; }
        final String name = value == null ? pkg : value.toString();
        main.post(() -> { if (!closed && token == generation && !name.equals(labels.get(pkg))) { labels.put(pkg,name); changed.run(); } });
      });
      return i;
    }
    catch (PackageManager.NameNotFoundException gone) { missing.add(pkg); throw gone; }
  }
  /** All subscriber/queue bookkeeping belongs to the main thread; workers see cancellation only. */
  boolean visible(ImageView view) {
    return view.isAttachedToWindow() && view.isShown() && view.getGlobalVisibleRect(new Rect());
  }
  void refresh(ImageView view) {
    ApplicationInfo info=bound.get(view);
    if(info==null||closed||detached.contains(view))return;
    String key=iconKey(info.packageName,iconSize(view));
    if(!key.equals(requests.get(view)))bind(view,info);
    else if(visible(view))refreshPriorities();
    else reprioritize(jobs.get(key));
  }
  void refreshPriorities() {
    for(IconJob job:new ArrayList<IconJob>(jobs.values()))reprioritize(job);
  }
  void reprioritize(IconJob job) {
    if(job==null||job.cancelled)return;
    List<WeakReference<ImageView>> targets=waiting.get(job.key);
    boolean foreground=false;
    if(targets!=null)for(Iterator<WeakReference<ImageView>> it=targets.iterator();it.hasNext();) {
      ImageView target=it.next().get();
      if(target==null||!job.key.equals(requests.get(target)))it.remove();
      else if(visible(target))foreground=true;
    }
    if(targets==null||targets.isEmpty()){cancelJob(job);return;}
    int priority=foreground?0:1;
    if(priority!=job.priority) {
      boolean queued=iconWorker.remove(job);job.priority=priority;
      if(queued)iconWorker.execute(job);
    }
  }
  void cancelJob(IconJob job) {
    job.cancelled=true;iconWorker.remove(job);
    if(jobs.get(job.key)==job){jobs.remove(job.key);waiting.remove(job.key);}
  }
  void cancelJobs() {
    for(IconJob job:new ArrayList<IconJob>(jobs.values()))cancelJob(job);
  }
  void cancel(ImageView view) {
    String key=requests.remove(view);
    if(key!=null)reprioritize(jobs.get(key));
  }
  void unbindTree(View view) {
    if(view instanceof ImageView) {
      ImageView image=(ImageView)view;cancel(image);bound.remove(image);detached.remove(image);
    } else if(view instanceof ViewGroup) {
      ViewGroup group=(ViewGroup)view;
      for(int n=0;n<group.getChildCount();n++)unbindTree(group.getChildAt(n));
    }
  }
  void bind(ImageView view, ApplicationInfo info) {
    if(closed)return;
    if(observed.add(view)) {
      view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->refresh((ImageView)v));
      view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
        public void onViewAttachedToWindow(View v){detached.remove((ImageView)v);refresh((ImageView)v);}
        public void onViewDetachedFromWindow(View v){detached.add((ImageView)v);cancel((ImageView)v);}
      });
    }
    final String pkg=info.packageName;final int size=iconSize(view);final String key=iconKey(pkg,size);
    if(!key.equals(requests.get(view)))cancel(view);
    bound.put(view,info);view.setTag(pkg);requests.put(view,key);view.setScaleType(ImageView.ScaleType.CENTER);
    if(visible(view))refreshPriorities();
    Bitmap cached=icons.get(key);
    publish(view,cached,diskKeys.get(key),key,generation);
    if(cached!=null||closed||detached.contains(view))return;
    List<WeakReference<ImageView>> targets=waiting.get(key);
    if(targets!=null) {
      for(WeakReference<ImageView> ref:targets)if(ref.get()==view){reprioritize(jobs.get(key));return;}
      targets.add(new WeakReference<ImageView>(view));reprioritize(jobs.get(key));return;
    }
    targets=new ArrayList<WeakReference<ImageView>>();targets.add(new WeakReference<ImageView>(view));waiting.put(key,targets);
    IconJob job=new IconJob(info,size,key);jobs.put(key,job);iconLoads++;
    job.priority=visible(view)?0:1;iconWorker.execute(job);
  }
  void publish(ImageView target,Bitmap bitmap,AppIconDiskCache.Key diskKey,String key,int token) {
    target.setImageDrawable(bitmap==null?null:diskKey==null?new BitmapDrawable(context.getResources(),bitmap):new DrawnIcon(target,bitmap,diskKey,key,token));
  }
  /** Holds the same catalog-owned immutable-after-render bitmap, never a converted copy.
   * BitmapDrawable.draw returning is a completed software draw/recording, not GPU scanout. */
  final class DrawnIcon extends BitmapDrawable implements Runnable {
    final WeakReference<ImageView> target;
    final AppIconDiskCache.Key diskKey;
    final String key;final int token;
    boolean accepted;
    DrawnIcon(ImageView view,Bitmap bitmap,AppIconDiskCache.Key diskKey,String key,int token) {
      super(context.getResources(),bitmap);target=new WeakReference<ImageView>(view);this.diskKey=diskKey;this.key=key;this.token=token;
    }
    boolean current(ImageView view) {
      if(view==null||closed||token!=generation||view.getDrawable()!=this||!key.equals(requests.get(view))||!key.equals(iconKey(diskKey.pkg,iconSize(view)))||!visible(view))return false;
      View ancestor=view;
      while(ancestor!=null) {
        if(ancestor.getAlpha()<=0)return false;
        android.view.ViewParent parent=ancestor.getParent();ancestor=parent instanceof View?(View)parent:null;
      }
      return true;
    }
    public void run() {
      if(!accepted&&current(target.get())){accepted=disk.afterDraw(diskKey,getBitmap());if(!accepted)disk.retry(this);}
    }
    @Override public void draw(Canvas canvas) {
      ImageView view=target.get();Rect clip=new Rect();
      boolean eligible=!accepted&&current(view)&&canvas.getClipBounds(clip)&&Rect.intersects(clip,getBounds())&&getAlpha()>0;
      super.draw(canvas);
      if(eligible&&current(view))run();
    }
  }
  final class IconJob implements Runnable {
    final ApplicationInfo info;final int size,token;final String key,renderConfig;final long sequence;
    volatile boolean cancelled;volatile int priority;
    IconJob(ApplicationInfo info,int size,String key) {
      this.info=info;this.size=size;this.key=key;this.token=generation;this.renderConfig=context.getResources().getConfiguration().toString();this.sequence=AppCatalog.this.sequence++;
    }
    public void run() {
      if(cancelled)return;
      // Identity/PackageManager/filesystem work stays in this priority lane, never in bind().
      final AppIconDiskCache.Key diskKey=disk.key(info,size,renderConfig);
      Bitmap bitmap=disk.read(diskKey);
      final boolean diskHit=bitmap!=null;
      if(cancelled)return;
      if(bitmap==null)try{bitmap=AppIcon.loadRendered(context,info,size);}catch(RuntimeException unavailable){}
      final Bitmap result=bitmap;
      if(cancelled)return; // Native resource decoding is not safely interruptible; discard its obsolete result.
      main.post(()->{
        if(closed||cancelled||token!=generation||jobs.get(key)!=this)return;
        jobs.remove(key);List<WeakReference<ImageView>> pending=waiting.remove(key);
        if(result!=null){icons.put(key,result);if(diskKey!=null&&!diskHit)diskKeys.put(key,diskKey);}
        if(pending!=null)for(WeakReference<ImageView> ref:pending){ImageView target=ref.get();
          if(target!=null&&info.packageName.equals(target.getTag())&&key.equals(requests.get(target))&&key.equals(iconKey(info.packageName,iconSize(target))))
            publish(target,result,diskHit?null:diskKey,key,token);
        }
        // Persistence is triggered only after this exact drawable's completed draw.
      });
    }
  }
  void close() {
    closed=true;generation++;cancelJobs();bound.clear();requests.clear();observed.clear();detached.clear();
    icons.evictAll();diskKeys.evictAll();main.removeCallbacksAndMessages(null);worker.shutdownNow();iconWorker.shutdownNow();
  }
}
