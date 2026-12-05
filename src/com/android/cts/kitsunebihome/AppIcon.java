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
    if (Build.VERSION.SDK_INT >= 26 && d instanceof AdaptiveIconDrawable) {
      AdaptiveIconDrawable a = (AdaptiveIconDrawable)d;
      return Math.min(quality(a.getBackground()), quality(a.getForeground()));
    }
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
    boolean xmlResource=false;
    try{TypedValue v=new TypedValue();r.getValue(id,v,true);xmlResource=v.string!=null&&v.string.toString().endsWith(".xml");}catch(RuntimeException absent){}
    // Resolve adaptive layer references separately so bitmap layers are decoded without density scaling.
    if(Build.VERSION.SDK_INT>=26&&xmlResource)try(XmlResourceParser xml=r.getXml(id)) {
      int bg=0,fg=0,mono=0;boolean adaptive=false;
      for(int e=xml.next();e!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;e=xml.next())if(e==org.xmlpull.v1.XmlPullParser.START_TAG){
        if("adaptive-icon".equals(xml.getName()))adaptive=true;
        if("background".equals(xml.getName()))bg=xml.getAttributeResourceValue(ANDROID,"drawable",0);
        if("foreground".equals(xml.getName()))fg=xml.getAttributeResourceValue(ANDROID,"drawable",0);
        if("monochrome".equals(xml.getName()))mono=xml.getAttributeResourceValue(ANDROID,"drawable",0);
      }
      if(adaptive&&bg!=0&&fg!=0&&bg!=id&&fg!=id){
        Drawable background=resource(r,app,bg,target,density,depth+1),foreground=resource(r,app,fg,target,density,depth+1);
        if(Build.VERSION.SDK_INT>=33&&mono!=0&&mono!=id)return new AdaptiveIconDrawable(background,foreground,resource(r,app,mono,target,density,depth+1));
        return new AdaptiveIconDrawable(background,foreground);
      }
    }catch(Exception notAdaptive){}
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
  static Drawable unscaled(Resources r,int id) {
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
    if(Build.VERSION.SDK_INT>=26&&source instanceof AdaptiveIconDrawable){
      AdaptiveIconDrawable a=(AdaptiveIconDrawable)source;
      source=Build.VERSION.SDK_INT>=33?new AdaptiveIconDrawable(clamp(a.getBackground()),clamp(a.getForeground()),clamp(a.getMonochrome())):
          new AdaptiveIconDrawable(clamp(a.getBackground()),clamp(a.getForeground()));
    }
    source.setBounds(slot);source.draw(canvas);
  }
  static Drawable clamp(final Drawable source) {
    if(!(source instanceof BitmapDrawable))return source;
    return new Drawable(){public void draw(Canvas c){AppIcon.draw(source,c,getBounds());}public void setAlpha(int a){source.setAlpha(a);}public void setColorFilter(ColorFilter f){source.setColorFilter(f);}public int getOpacity(){return PixelFormat.TRANSLUCENT;}};
  }
}
