package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

/** Activity-owned metadata snapshot and bounded raster cache. No package IO during cell binding.
 * Only explicit package/configuration changes rescan. A stale worker cannot publish after invalidation. */
final class AppCatalog {
  interface Changed { void run(); }
  final Context context;
  final PackageManager pm;
  final Handler main = new Handler(Looper.getMainLooper());
  final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
      new LinkedBlockingQueue<Runnable>(), r -> new Thread(r, "launcher-apps"));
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
    generation++; loaded = false; missing.clear(); pins.clear(); icons.evictAll(); waiting.clear();
    ensure();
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
  void bind(ImageView view, ApplicationInfo info) {
    if(!bound.containsKey(view))view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
      ImageView image=(ImageView)v;ApplicationInfo current=bound.get(image);
      if(current!=null&&!closed&&!iconKey(current.packageName,iconSize(image)).equals(requests.get(image)))bind(image,current);
    });
    bound.put(view,info);
    final String pkg=info.packageName; final int size=iconSize(view); final String key=iconKey(pkg,size);
    view.setTag(pkg);requests.put(view,key);view.setScaleType(ImageView.ScaleType.CENTER);
    Bitmap cached=icons.get(key);
    view.setImageDrawable(cached==null?null:new BitmapDrawable(context.getResources(),cached));
    if(cached!=null||closed)return;
    List<WeakReference<ImageView>> targets=waiting.get(key);
    if(targets!=null){for(WeakReference<ImageView> ref:targets)if(ref.get()==view)return;targets.add(new WeakReference<ImageView>(view));return;}
    targets=new ArrayList<WeakReference<ImageView>>();targets.add(new WeakReference<ImageView>(view));waiting.put(key,targets);
    final int token=generation;iconLoads++;
    worker.execute(()->{
      Bitmap bitmap=null;
      try{bitmap=AppIcon.render(AppIcon.load(context,info,size),size);}catch(RuntimeException unavailable){}
      final Bitmap result=bitmap;
      main.post(()->{
        if(closed||token!=generation)return;
        List<WeakReference<ImageView>> pending=waiting.remove(key);
        if(result!=null)icons.put(key,result);
        if(pending!=null)for(WeakReference<ImageView> ref:pending){ImageView target=ref.get();
          if(target!=null&&pkg.equals(target.getTag())&&key.equals(requests.get(target))&&key.equals(iconKey(pkg,iconSize(target))))
            target.setImageDrawable(result==null?null:new BitmapDrawable(context.getResources(),result));
        }
      });
    });
  }
  void close() { bound.clear(); requests.clear(); closed = true; generation++; waiting.clear(); icons.evictAll(); main.removeCallbacksAndMessages(null); worker.shutdownNow(); }
}
