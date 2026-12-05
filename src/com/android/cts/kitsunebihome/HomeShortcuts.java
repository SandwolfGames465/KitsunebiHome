package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.util.Base64;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.json.JSONObject;

/** Private, bounded shortcut records. Accepting a shortcut NEVER starts its target. */
final class HomeShortcuts {
  static final String PREFIX="~shortcut~", INSTALL="com.android.launcher.action.INSTALL_SHORTCUT";
  static boolean key(String s){return s!=null&&s.startsWith(PREFIX);}
  static SharedPreferences prefs(Context c){return c.getSharedPreferences("home-shortcuts",0);}
  static JSONObject read(Context c,String key){
    if(!key(key))return null;
    try{return new JSONObject(prefs(c).getString(key,""));}catch(Exception invalid){return null;}
  }
  static String label(JSONObject j){return j.optString("label","Shortcut");}
  static String label(CharSequence s){
    String value=s==null?"":s.toString().replaceAll("[\\p{Cntrl}]"," ").trim();
    return value.isEmpty()?"Shortcut":value.substring(0,Math.min(200,value.length()));
  }
  /** Never proxy URI grants, selectors, private launcher actions or permission-protected targets.
   * Only Intent URI's primitive extras survive the round trip. Resolve again on every click. */
  static Intent safeIntent(Context c,Intent supplied){
    if(supplied==null||supplied.getSelector()!=null)return null;
    try{
      Intent out=new Intent(supplied);out.setClipData(null);out.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      String text=out.toUri(Intent.URI_INTENT_SCHEME);if(text.length()>32768)return null;
      out=Intent.parseUri(text,Intent.URI_INTENT_SCHEME);out.setClipData(null);out.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      ResolveInfo r=c.getPackageManager().resolveActivity(out,0);
      ActivityInfo a=r==null?null:r.activityInfo;
      if(a==null||!a.exported||!a.enabled||a.applicationInfo==null||!a.applicationInfo.enabled
          ||c.getPackageName().equals(a.packageName)||a.permission!=null&&!a.permission.isEmpty())return null;
      out.setComponent(new ComponentName(a.packageName,a.name));return out;
    }catch(Exception malformed){return null;}
  }
  static JSONObject legacy(Context c,Intent result){
    try{
      Intent target=safeIntent(c,(Intent)result.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT));
      if(target==null)return null;
      JSONObject j=new JSONObject().put("label",label(result.getCharSequenceExtra(Intent.EXTRA_SHORTCUT_NAME)))
          .put("intent",target.toUri(Intent.URI_INTENT_SCHEME));
      Bitmap bitmap=result.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
      if(bitmap!=null&&!bitmap.isRecycled()){
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        float scale=Math.min(1f,256f/Math.max(w,h));
        Bitmap bounded=scale==1?bitmap:Bitmap.createScaledBitmap(bitmap,Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),true);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();bounded.compress(Bitmap.CompressFormat.PNG,100,bytes);
        if(bounded!=bitmap)bounded.recycle();
        if(bytes.size()<=98304)j.put("bitmap",Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP));
      }else{
        Intent.ShortcutIconResource icon=result.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE);
        if(icon!=null&&icon.packageName!=null&&icon.resourceName!=null
            &&icon.packageName.length()<256&&icon.resourceName.length()<512){
          j.put("iconPackage",icon.packageName).put("iconResource",icon.resourceName);
        }
      }
      return j;
    }catch(Exception malformed){return null;}
  }
  static String stage(Context c,JSONObject candidate){
    if(candidate==null||prefs(c).getAll().size()>=128)return null;
    String key=PREFIX+UUID.randomUUID();
    return prefs(c).edit().putString(key,candidate.toString()).commit()?key:null;
  }
  static String queueLegacy(Context c,Intent result){
    JSONObject j=legacy(c,result);if(j==null)return null;
    int pending=0;for(String k:prefs(c).getAll().keySet()){JSONObject row=read(c,k);if(row!=null&&row.optBoolean("pending"))pending++;}
    if(pending>=8)return null;
    try{j.put("pending",true);}catch(Exception impossible){return null;}return stage(c,j);
  }
  static String claimPending(Context c){
    for(String key:prefs(c).getAll().keySet()){
      JSONObject j=read(c,key);if(j==null||!j.optBoolean("pending"))continue;
      try{j.put("pending",false);}catch(Exception impossible){return null;}
      if(prefs(c).edit().putString(key,j.toString()).commit())return key;
    }return null;
  }
  static boolean addHome(Context c,String key){
    JSONObject j=read(c,key);if(j==null)return false;
    try{j.put("approved",true);}catch(Exception impossible){return false;}
    if(!prefs(c).edit().putString(key,j.toString()).commit())return false;
    SharedPreferences p=c.getSharedPreferences("k",0);List<String> home=IconLayout.split(p.getString("homeApps",""),false);
    if(!home.contains(key))home.add(key);
    boolean ok=p.edit().putString("homeApps",android.text.TextUtils.join(",",home)).commit();
    if(ok)LauncherSync.changed(c);return ok;
  }
  static ApplicationInfo info(Context c,String key)throws PackageManager.NameNotFoundException{
    JSONObject j=read(c,key);if(j==null)throw new PackageManager.NameNotFoundException(key);
    ApplicationInfo ai=new ApplicationInfo();ai.packageName=key;ai.nonLocalizedLabel=label(j);return ai;
  }
  static Drawable icon(Context c,String key){return icon(c,key,Math.max(1,Math.round(48*c.getResources().getDisplayMetrics().density)));}
  static Drawable icon(Context c,String key,int target){
    JSONObject j=read(c,key);if(j==null)return null;
    try{
      if(j.has("package")&&Build.VERSION.SDK_INT>=26){
        LauncherApps la=(LauncherApps)c.getSystemService(Context.LAUNCHER_APPS_SERVICE);UserHandle user=user(c,j);
        if(user!=null&&la!=null){
          List<ShortcutInfo> shortcuts=la.getShortcuts(new LauncherApps.ShortcutQuery().setPackage(j.getString("package"))
              .setShortcutIds(Collections.singletonList(j.getString("id"))).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),user);
          if(shortcuts!=null&&!shortcuts.isEmpty()){
            Drawable best=null;
            for(int density:AppIcon.densities(target,c.getResources().getDisplayMetrics().densityDpi))
              best=AppIcon.better(best,la.getShortcutBadgedIconDrawable(shortcuts.get(0),density));
            if(best!=null)return best;
          }
        }
      }else if(j.has("bitmap")){
        byte[] bytes=Base64.decode(j.getString("bitmap"),Base64.DEFAULT);
        Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        if(b!=null)return new BitmapDrawable(c.getResources(),b);
      }else if(j.has("iconPackage")){
        android.content.res.Resources r=c.getPackageManager().getResourcesForApplication(j.getString("iconPackage"));
        int id=r.getIdentifier(j.getString("iconResource"),null,j.getString("iconPackage"));
        if(id!=0)return AppIcon.resource(r,c.getPackageManager().getApplicationInfo(j.getString("iconPackage"),0),id,target,c.getResources().getDisplayMetrics().densityDpi);
      }
    }catch(Exception gone){/* An unavailable/disabled profile or removed provider keeps a removable pin. */}
    return c.getPackageManager().getDefaultActivityIcon();
  }
  static UserHandle user(Context c,JSONObject j){
    UserManager um=(UserManager)c.getSystemService(Context.USER_SERVICE);
    return um==null?null:um.getUserForSerialNumber(j.optLong("user",-1));
  }
  static boolean launch(Context c,String key){
    JSONObject j=read(c,key);if(j==null)return false;
    try{
      if(j.has("package")){
        if(Build.VERSION.SDK_INT<26)return false;
        LauncherApps la=(LauncherApps)c.getSystemService(Context.LAUNCHER_APPS_SERVICE);UserHandle user=user(c,j);
        if(la==null||user==null)return false;
        la.startShortcut(j.getString("package"),j.getString("id"),null,null,user);
      }else{
        Intent target=safeIntent(c,Intent.parseUri(j.getString("intent"),Intent.URI_INTENT_SCHEME));
        if(target==null)return false;c.startActivity(target);
      }return true;
    }catch(Exception unavailable){return false;}
  }
  static void remove(MainActivity a,String key){
    JSONObject removed=read(a,key);String sig=IconLayout.signature(a.sp);IconLayout.State state=a.icons().layout().copy();
    for(String container:new ArrayList<String>(state.rows.keySet())){
      List<IconLayout.Item> row=state.row(container);
      for(int n=row.size()-1;n>=0;n--)if(row.get(n)!=null&&key.equals(row.get(n).key)){
        if(IconLayout.DOCK.equals(container))row.set(n,null);else row.remove(n);
      }
    }
    if(!IconLayout.commit(a.sp,sig,state))return;
    prefs(a).edit().remove(key).commit();
    if(removed!=null&&removed.has("package")&&Build.VERSION.SDK_INT>=26)
      a.catalog().worker.execute(()->unpin(a.getApplicationContext(),removed));
    a.select(a.cur);LauncherSync.changed(a);
  }
  static void unpin(Context c,JSONObject removed){
    if(Build.VERSION.SDK_INT<26)return;
    try{
      String pkg=removed.getString("package"),id=removed.getString("id");long serial=removed.getLong("user");
      for(String k:prefs(c).getAll().keySet()){
        JSONObject j=read(c,k);
        if(j!=null&&pkg.equals(j.optString("package"))&&id.equals(j.optString("id"))&&serial==j.optLong("user",-1))return;
      }
      LauncherApps la=(LauncherApps)c.getSystemService(Context.LAUNCHER_APPS_SERVICE);UserHandle user=user(c,removed);
      if(la==null||user==null)return;
      List<ShortcutInfo> pinned=la.getShortcuts(new LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),user);
      List<String> retain=new ArrayList<String>();if(pinned!=null)for(ShortcutInfo s:pinned)if(!id.equals(s.getId()))retain.add(s.getId());
      la.pinShortcuts(pkg,retain,user);
    }catch(Exception unavailable){/* Local removal must remain available without shortcut-host permission. */}
  }
  static void picker(Context c){
    Intent i=new Intent(c,ShortcutActivity.class).setAction(ShortcutActivity.PICK);
    if(!(c instanceof Activity))i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(i);
  }
  static void unavailable(Context c){Toast.makeText(c,"Shortcut unavailable",Toast.LENGTH_SHORT).show();}
  private HomeShortcuts(){}
}
