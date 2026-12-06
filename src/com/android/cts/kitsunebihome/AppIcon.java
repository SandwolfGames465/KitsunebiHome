package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.util.TypedValue;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Worker-only best-source selection and density-neutral, target-pixel rendering. */
final class AppIcon {
  static final String ANDROID = "http://schemas.android.com/apk/res/android";
  static int quality(Drawable d) {
    if (d == null) return -1;
    if (d instanceof BitmapDrawable) {
      Bitmap b = ((BitmapDrawable)d).getBitmap(); return b == null ? -1 : Math.min(b.getWidth(),b.getHeight());
    }
    if (Build.VERSION.SDK_INT >= 26) return Api26.quality(d);
    return 1000000; // Vector, color and framework drawables render directly at the requested bounds.
  }
  static boolean densityOnlyDirectory(String path) {
    int slash=path.lastIndexOf('/');if(slash<4)return false;
    String[] qualifiers=path.substring(4,slash).split("-");
    if(!"mipmap".equals(qualifiers[0])&&!"drawable".equals(qualifiers[0]))return false;
    for(int n=1;n<qualifiers.length;n++){
      String q=qualifiers[n];
      if(q.matches("v[0-9]+")){try{if(Integer.parseInt(q.substring(1))>Build.VERSION.SDK_INT)return false;}catch(NumberFormatException bad){return false;}}
      else if(!Arrays.asList("ldpi","mdpi","tvdpi","hdpi","xhdpi","xxhdpi","xxxhdpi","nodpi","anydpi").contains(q))return false;
    }
    return true;
  }
  static Drawable better(Drawable best, Drawable next) { return quality(next) > quality(best) ? next : best; }
  static int[] densities(int target, int device) { return new int[]{device, Math.max(device,(int)Math.ceil(target*160.0/48)),640,480,320,240,160,120}; }
  static Drawable resource(Resources r, ApplicationInfo app, int id, int target, int density) {
    return resource(r,app,id,target,density,0);
  }
  static Drawable resource(Resources r, ApplicationInfo app, int id, int target, int density,int depth) {
    if(depth>8)return null;
    Drawable best = null;
    if (Build.VERSION.SDK_INT >= 26 && xmlResource(r,id)) try {
      Drawable adaptive = Api26.resource(r,app,id,target,density,depth);
      if (adaptive != null) return adaptive;
    } catch (Exception notAdaptive) {}
    best = densityResources(r,app,id,target,density);
    return alternateResources(r,app,id,best);
  }
  static boolean xmlResource(Resources r,int id) {
    try {
      TypedValue value = new TypedValue(); r.getValue(id,value,true);
      return value.string != null && value.string.toString().endsWith(".xml");
    } catch (RuntimeException absent) { return false; }
  }
  static Drawable densityResources(Resources r,ApplicationInfo app,int id,int target,int density) {
    Drawable best = null;
    for (int dpi : densities(target,density)) try {
      TypedValue value = new TypedValue(); r.getValueForDensity(id,dpi,value,true);
      Drawable d = raw(app, value.string == null ? null : value.string.toString());
      // Never accept a density-upscaled framework intermediate when raw bitmap bytes are available.
      if (d == null) {
        d = r.getDrawableForDensity(id,dpi,null);
        if(d instanceof BitmapDrawable) {
          // Split/resource providers may not expose readable source APK paths. Never trust a density-scaled bitmap.
          d = unscaled(r,id);
        }
      }
      best = better(best,d);
    } catch (RuntimeException absent) {}
    return best;
  }
  static Drawable alternateResources(Resources r,ApplicationInfo app,int id,Drawable best) {
    // Alternate qualified mipmap/drawable files with this resource name, including nodpi/anydpi.
    try {
      String name = r.getResourceEntryName(id);
      for (String apk : apks(app)) if (apk != null) try (ZipFile zip = new ZipFile(apk)) {
        Enumeration<? extends ZipEntry> entries=zip.entries();
        while(entries.hasMoreElements()) {
          String path=entries.nextElement().getName(); int slash=path.lastIndexOf('/'), dot=path.lastIndexOf('.');
          if (path.startsWith("res/") && densityOnlyDirectory(path) && slash>=0 && dot>slash && name.equals(path.substring(slash+1,dot)))
            best=better(best,raw(app,path));
        }
      } catch(IOException absent) {}
    } catch(RuntimeException absent) {}
    return best;
  }
  static String[] apks(ApplicationInfo app) {
    ArrayList<String> paths=new ArrayList<String>(); paths.add(app.sourceDir);
    if(app.splitSourceDirs!=null)Collections.addAll(paths,app.splitSourceDirs);return paths.toArray(new String[0]);
  }
  static Drawable unscaled(Resources r,int id) { return unscaled(r,id,0); }
  static Drawable unscaled(Resources r,int id,int depth) {
    if(depth>8)return null;
    // A <bitmap> wrapper opens as binary XML, not encoded bitmap bytes. Resolve its
    // referenced source before decoding so framework density scaling is never baked in.
    if(xmlResource(r,id))try(XmlResourceParser xml=r.getXml(id)){
      for(int event=xml.next();event!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;event=xml.next())
        if(event==org.xmlpull.v1.XmlPullParser.START_TAG){
          if(!"bitmap".equals(xml.getName()))return null;
          int src=xml.getAttributeResourceValue(ANDROID,"src",0);
          return src==0||src==id?null:unscaled(r,src,depth+1);
        }
      return null;
    }catch(Exception absent){return null;}
    try(InputStream in=r.openRawResource(id);ByteArrayOutputStream out=new ByteArrayOutputStream()){
      byte[] chunk=new byte[8192];int n,total=0;while((n=in.read(chunk))!=-1){total+=n;if(total>8*1024*1024)return null;out.write(chunk,0,n);}
      byte[] bytes=out.toByteArray();BitmapFactory.Options o=new BitmapFactory.Options();o.inScaled=false;o.inJustDecodeBounds=true;
      BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
      if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>16*1024*1024)return null;
      o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(b==null)return null;
      b.setDensity(Bitmap.DENSITY_NONE);return new BitmapDrawable(null,b);
    }catch(IOException|RuntimeException absent){return null;}
  }
  static Drawable raw(ApplicationInfo app,String path) {
    if(path==null || !(path.endsWith(".png")||path.endsWith(".webp")||path.endsWith(".jpg")||path.endsWith(".jpeg")))return null;
    for(String apk:apks(app))if(apk!=null)try(ZipFile zip=new ZipFile(apk)) {
      ZipEntry e=zip.getEntry(path);if(e==null||e.getSize()<0||e.getSize()>8*1024*1024)continue;
      BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;o.inScaled=false;
      try(InputStream in=zip.getInputStream(e)){BitmapFactory.decodeStream(in,null,o);}
      if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>16*1024*1024)continue;
      o.inJustDecodeBounds=false;Bitmap b;
      try(InputStream in=zip.getInputStream(e)){b=BitmapFactory.decodeStream(in,null,o);}
      if(b!=null){b.setDensity(Bitmap.DENSITY_NONE);return new BitmapDrawable(null,b);}
    }catch(IOException|RuntimeException absent){}
    return null;
  }
  static Drawable load(Context c, ApplicationInfo app,int target) {
    PackageManager pm=c.getPackageManager();int dpi=c.getResources().getDisplayMetrics().densityDpi;
    if(HomeShortcuts.key(app.packageName))return HomeShortcuts.icon(c,app.packageName,target);
    Drawable best=null;
    try {
      Resources r=pm.getResourcesForApplication(app);Set<Integer> ids=new LinkedHashSet<Integer>();if(app.icon!=0)ids.add(app.icon);
      // The round icon is a manifest attribute, not a public ApplicationInfo field.
      try(XmlResourceParser xml=r.getAssets().openXmlResourceParser("AndroidManifest.xml")){
        for(int event=xml.next();event!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;event=xml.next())
          if(event==org.xmlpull.v1.XmlPullParser.START_TAG&&"application".equals(xml.getName())){int id=xml.getAttributeResourceValue(ANDROID,"roundIcon",0);if(id!=0)ids.add(id);break;}
      }catch(Exception absent){}
      for(String category:new String[]{Intent.CATEGORY_LAUNCHER,Intent.CATEGORY_LEANBACK_LAUNCHER}){
        List<ResolveInfo> list=pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(app.packageName),0);
        if(list!=null)for(ResolveInfo info:list)if(info.activityInfo!=null&&app.packageName.equals(info.activityInfo.packageName)&&info.activityInfo.icon!=0)ids.add(info.activityInfo.icon);
      }
      for(int id:ids)best=better(best,resource(r,app,id,target,dpi));
    }catch(PackageManager.NameNotFoundException|RuntimeException absent){}
    if(Build.VERSION.SDK_INT>=21)try{
      LauncherApps la=(LauncherApps)c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
      if(la!=null)for(LauncherActivityInfo activity:la.getActivityList(app.packageName,android.os.Process.myUserHandle()))
        for(int density:densities(target,dpi)) {
          Drawable candidate=activity.getIcon(density);
          // Resource paths above are authoritative for raster pixels, not a framework-resampled bitmap.
          if(!(candidate instanceof BitmapDrawable))best=better(best,candidate);
        }
    }catch(RuntimeException unavailable){}
    // A default-density bitmap cannot supersede a larger raw source or vector/adaptive source.
    try{Drawable fallback=app.loadIcon(pm);if(best==null||!(fallback instanceof BitmapDrawable))best=better(best,fallback);}catch(RuntimeException absent){}
    return best;
  }
  /** Worker-only recovery. A successful allocation is not proof an icon has visible content. */
  static Bitmap loadRendered(Context c,ApplicationInfo app,int pixels) {
    // User-supplied shortcut artwork can intentionally be transparent. Keep that
    // separate namespace's rendering contract unchanged by app-icon recovery.
    if(HomeShortcuts.key(app.packageName))return render(load(c,app,pixels),pixels);
    Bitmap result=null;
    try{result=renderVisible(load(c,app,pixels),pixels);}catch(RuntimeException unavailable){}
    return result!=null?result:recoverRendered(c,app,pixels);
  }
  static Bitmap recoverRendered(Context c,ApplicationInfo app,int pixels) {
    if(HomeShortcuts.key(app.packageName))return null;
    // The normal path still favors raw high-resolution resources. Framework raster
    // fallbacks are used only if that result is invisible or could not be drawn.
    try{
      Bitmap fallback=renderVisible(app.loadIcon(c.getPackageManager()),pixels);
      if(fallback!=null)return fallback;
    }catch(RuntimeException unavailable){}
    try{
      LauncherApps launcher=(LauncherApps)c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
      if(launcher!=null)for(LauncherActivityInfo activity:launcher.getActivityList(app.packageName,android.os.Process.myUserHandle()))
        for(int density:densities(pixels,c.getResources().getDisplayMetrics().densityDpi))try{
          Bitmap fallback=renderVisible(activity.getIcon(density),pixels);
          if(fallback!=null)return fallback;
        }catch(RuntimeException unavailable){}
    }catch(RuntimeException unavailable){}
    return null; // No drawable worked. Do not cache an all-transparent success.
  }
  static Bitmap renderVisible(Drawable source,int pixels) {
    try{
      if(quality(source)<0)return null;
      Bitmap result=render(source,pixels);
      if(result==null)return null;
      int[] row=new int[result.getWidth()];
      for(int y=0;y<result.getHeight();y++){
        result.getPixels(row,0,row.length,0,y,row.length,1);
        for(int color:row)if((color>>>24)!=0)return result;
      }
      result.recycle();
    }catch(RuntimeException undrawable){}
    return null;
  }
  static Bitmap render(Drawable source,int pixels) {
    if(source==null)return null;
    Bitmap result=Bitmap.createBitmap(pixels,pixels,Bitmap.Config.ARGB_8888);result.setDensity(Bitmap.DENSITY_NONE);
    draw(source,new Canvas(result),new Rect(0,0,pixels,pixels));return result;
  }
  static void draw(Drawable source,Canvas canvas,Rect slot) {
    if(source instanceof BitmapDrawable){
      Bitmap bitmap=((BitmapDrawable)source).getBitmap();if(bitmap==null)return;
      float scale=Math.min(1f,Math.min(slot.width()/(float)bitmap.getWidth(),slot.height()/(float)bitmap.getHeight()));
      float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
      RectF dest=new RectF(slot.exactCenterX()-w/2,slot.exactCenterY()-h/2,slot.exactCenterX()+w/2,slot.exactCenterY()+h/2);
      Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);canvas.drawBitmap(bitmap,null,dest,paint);return;
    }
    if(Build.VERSION.SDK_INT>=26)source=Api26.clamped(source);
    source.setBounds(slot);source.draw(canvas);
  }
  static Drawable clamp(final Drawable source) {
    if(!(source instanceof BitmapDrawable))return source;
    return new Drawable(){public void draw(Canvas c){AppIcon.draw(source,c,getBounds());}public void setAlpha(int a){source.setAlpha(a);}public void setColorFilter(ColorFilter f){source.setColorFilter(f);}public int getOpacity(){return PixelFormat.TRANSLUCENT;}};
  }
  // Keep newer framework types out of the outer class. ART 7 verifies guarded bytecode too.
  @android.annotation.TargetApi(26)
  private static final class Api26 {
    static int quality(Drawable source) {
      if (source instanceof AdaptiveIconDrawable) {
        AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable)source;
        int bg=AppIcon.quality(adaptive.getBackground()),fg=AppIcon.quality(adaptive.getForeground());
        return bg<0?fg:fg<0?bg:Math.min(bg,fg);
      }
      return 1000000;
    }
    static Drawable resource(Resources r,ApplicationInfo app,int id,int target,int density,int depth) throws Exception {
      // Decode referenced bitmap layers at their raw density, just as for ordinary resources.
      try (XmlResourceParser xml=r.getXml(id)) {
        int background=0,foreground=0,monochrome=0; boolean adaptive=false;
        for(int event=xml.next();event!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;event=xml.next())
          if(event==org.xmlpull.v1.XmlPullParser.START_TAG) {
            if("adaptive-icon".equals(xml.getName()))adaptive=true;
            if("background".equals(xml.getName()))background=xml.getAttributeResourceValue(ANDROID,"drawable",0);
            if("foreground".equals(xml.getName()))foreground=xml.getAttributeResourceValue(ANDROID,"drawable",0);
            if("monochrome".equals(xml.getName()))monochrome=xml.getAttributeResourceValue(ANDROID,"drawable",0);
          }
        if(!adaptive||background==0||foreground==0||background==id||foreground==id)return null;
        Drawable bg=AppIcon.resource(r,app,background,target,density,depth+1);
        Drawable fg=AppIcon.resource(r,app,foreground,target,density,depth+1);
        if(Build.VERSION.SDK_INT>=33&&monochrome!=0&&monochrome!=id)
          return Api33.create(bg,fg,AppIcon.resource(r,app,monochrome,target,density,depth+1));
        return new AdaptiveIconDrawable(bg,fg);
      }
    }
    static Drawable clamped(Drawable source) {
      if(!(source instanceof AdaptiveIconDrawable))return source;
      if(Build.VERSION.SDK_INT>=33)return Api33.clamped(source);
      AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)source;
      return new AdaptiveIconDrawable(clamp(adaptive.getBackground()),clamp(adaptive.getForeground()));
    }
  }
  @android.annotation.TargetApi(33)
  private static final class Api33 {
    static Drawable create(Drawable background,Drawable foreground,Drawable monochrome) {
      return new AdaptiveIconDrawable(background,foreground,monochrome);
    }
    static Drawable clamped(Drawable source) {
      AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)source;
      return create(clamp(adaptive.getBackground()),clamp(adaptive.getForeground()),clamp(adaptive.getMonochrome()));
    }
  }

}
