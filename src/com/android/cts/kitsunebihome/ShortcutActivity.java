package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.util.*;
import org.json.JSONObject;

/** Normal application windows: pinning never requires an overlay/accessibility grant. */
public final class ShortcutActivity extends Activity {
  static final String PICK="com.android.cts.kitsunebihome.PICK_SHORTCUT";
  static final int CREATE=73;
  AlertDialog dialog;
  String staged;
  boolean waiting,complete;
  LauncherApps.PinItemRequest pin;
  JSONObject candidate;
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    if(state!=null){waiting=state.getBoolean("waiting");complete=state.getBoolean("complete");staged=state.getString("staged");}
    if(complete){finish();return;}
    if(staged==null)staged=getIntent().getStringExtra("pendingShortcut");
    if(staged!=null){
      candidate=HomeShortcuts.read(this,staged);
      if(candidate==null||candidate.optBoolean("approved")){finish();return;}
      confirm();return;
    }
    if(waiting)return;
    if(state!=null&&state.containsKey("candidate")){
      try{
        candidate=new JSONObject(state.getString("candidate"));
        if(Build.VERSION.SDK_INT>=26)pin=state.getParcelable("pin");
        if(candidate.has("package")&&pin==null){finish();return;}
        confirm();return;
      }catch(Exception malformed){finish();return;}
    }
    if(PICK.equals(getIntent().getAction()))pick();else result(getIntent());
  }
  void pick(){
    List<ResolveInfo> creators=getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_CREATE_SHORTCUT),0);
    List<ResolveInfo> safe=new ArrayList<ResolveInfo>();
    if(creators!=null)for(ResolveInfo r:creators)if(r.activityInfo!=null&&r.activityInfo.exported&&r.activityInfo.enabled
        &&(r.activityInfo.permission==null||r.activityInfo.permission.isEmpty()))safe.add(r);
    Collections.sort(safe,(a,b)->a.loadLabel(getPackageManager()).toString().compareToIgnoreCase(b.loadLabel(getPackageManager()).toString()));
    String[] names=new String[safe.size()];for(int n=0;n<names.length;n++)names[n]=safe.get(n).loadLabel(getPackageManager()).toString();
    if(names.length==0){HomeShortcuts.unavailable(this);finish();return;}
    dialog=new AlertDialog.Builder(this).setTitle("Add shortcut to Home").setItems(names,(d,n)->{
      ResolveInfo r=safe.get(n);waiting=true;
      try{startActivityForResult(new Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(new ComponentName(r.activityInfo.packageName,r.activityInfo.name)),CREATE);}
      catch(RuntimeException gone){waiting=false;HomeShortcuts.unavailable(this);finish();}
    }).setNegativeButton("Cancel",(d,n)->finish()).setOnCancelListener(d->finish()).show();
  }
  @Override protected void onActivityResult(int request,int status,Intent data){
    super.onActivityResult(request,status,data);
    if(request!=CREATE)return;waiting=false;
    if(status!=RESULT_OK||data==null){finish();return;}
    result(data);
  }
  void result(Intent result){
    try{
      if(Build.VERSION.SDK_INT>=26){
        LauncherApps la=(LauncherApps)getSystemService(LAUNCHER_APPS_SERVICE);
        pin=la==null?null:la.getPinItemRequest(result);
      }
      if(pin!=null){
        if(pin.getRequestType()!=LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT||!pin.isValid()){finish();return;}
        ShortcutInfo info=pin.getShortcutInfo();
        UserManager um=(UserManager)getSystemService(USER_SERVICE);long serial=um.getSerialNumberForUser(info.getUserHandle());
        if(serial<0){finish();return;}
        candidate=new JSONObject().put("package",info.getPackage()).put("id",info.getId()).put("user",serial)
            .put("label",HomeShortcuts.label(info.getShortLabel()));
      }else{
        // Exported modern entry cannot accept arbitrary legacy intent extras.
        if(!PICK.equals(getIntent().getAction())){finish();return;}
        candidate=HomeShortcuts.legacy(this,result);
      }
      confirm();
    }catch(Exception malformed){finish();}
  }
  void confirm(){
    if(candidate==null){HomeShortcuts.unavailable(this);finish();return;}
    String origin=candidate.optString("package");
    if(origin.isEmpty())try{
      Intent target=Intent.parseUri(candidate.getString("intent"),Intent.URI_INTENT_SCHEME);
      if(target.getComponent()!=null)origin=target.getComponent().getPackageName();
    }catch(Exception invalid){finish();return;}
    dialog=new AlertDialog.Builder(this).setTitle("Add shortcut to Home?").setMessage(HomeShortcuts.label(candidate)+"\n"+origin)
        .setPositiveButton("Add",(d,n)->accept()).setNegativeButton("Cancel",(d,n)->cancel())
        .setOnCancelListener(d->cancel()).show();
  }
  void accept(){
    if(complete)return;complete=true;
    try{
      if(staged==null)staged=HomeShortcuts.stage(this,candidate);
      if(staged==null){HomeShortcuts.unavailable(this);finish();return;}
      if(pin!=null&&(!pin.isValid()||!pin.accept())){
        HomeShortcuts.prefs(this).edit().remove(staged).commit();finish();return;
      }
      if(!HomeShortcuts.addHome(this,staged)){
        if(staged!=null)HomeShortcuts.prefs(this).edit().remove(staged).commit();
        HomeShortcuts.unavailable(this);
      }
    }catch(Exception unavailable){
      if(staged!=null)HomeShortcuts.prefs(this).edit().remove(staged).commit();
      HomeShortcuts.unavailable(this);
    }
    finish();
  }
  void cancel(){if(complete)return;complete=true;if(staged!=null)HomeShortcuts.prefs(this).edit().remove(staged).commit();finish();}
  @Override public void onBackPressed(){cancel();}
  @Override protected void onSaveInstanceState(Bundle b){
    b.putBoolean("waiting",waiting);b.putBoolean("complete",complete);b.putString("staged",staged);
    if(candidate!=null)b.putString("candidate",candidate.toString());
    if(Build.VERSION.SDK_INT>=26&&pin!=null)b.putParcelable("pin",pin);
    super.onSaveInstanceState(b);
  }
  @Override protected void onDestroy(){if(dialog!=null){dialog.setOnCancelListener(null);dialog.dismiss();dialog=null;}super.onDestroy();}
}
