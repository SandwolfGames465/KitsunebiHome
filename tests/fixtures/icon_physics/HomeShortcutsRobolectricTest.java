package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28},manifest=Config.NONE,shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeShortcutsRobolectricTest {
 Context c;Intent target;ActivityController<? extends Activity> controller;ActivityController<MainActivity> launcher;
 @Before public void before()throws Exception{
  c=RuntimeEnvironment.getApplication();HomeShortcuts.prefs(c).edit().clear().commit();
  c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true).commit();
  new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);BackendSetup.select(c,BackendHandoff.Mode.NORMAL);
  install("provider.app","provider.app.Entry",true,null);
  ResolveInfo creator=new ResolveInfo();try{creator.activityInfo=c.getPackageManager().getActivityInfo(new ComponentName("provider.app","provider.app.Entry"),0);}catch(Exception e){throw new AssertionError(e);}
  Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_CREATE_SHORTCUT),creator);
  target=new Intent(Intent.ACTION_VIEW,Uri.parse("fox://launch/item")).setComponent(new ComponentName("provider.app","provider.app.Entry")).putExtra("activity_extra","kept");
 }
 void install(String pkg,String name,boolean exported,String permission){
  ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.enabled=true;ai.nonLocalizedLabel="Provider";
  ActivityInfo activity=new ActivityInfo();activity.packageName=pkg;activity.name=name;activity.applicationInfo=ai;activity.exported=exported;activity.enabled=true;activity.permission=permission;
  PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pi.activities=new ActivityInfo[]{activity};
  Shadows.shadowOf(c.getPackageManager()).installPackage(pi);
 }
 Intent result(){return new Intent().putExtra(Intent.EXTRA_SHORTCUT_INTENT,target).putExtra(Intent.EXTRA_SHORTCUT_NAME,"An activity");}
 ShortcutActivity page(Intent intent){controller=Robolectric.buildActivity(ShortcutActivity.class,intent).setup().visible();return (ShortcutActivity)controller.get();}
 Intent pick(){return new Intent(c,ShortcutActivity.class).setAction(ShortcutActivity.PICK);}
 void noTargetLaunched(Activity a){
  Intent next;while((next=Shadows.shadowOf(a).getNextStartedActivity())!=null)assertNotEquals(target.getComponent(),next.getComponent());
 }
 @After public void after(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();if(launcher!=null)launcher.pause().stop().destroy();}
 @Test public void maliciousTargetsSelectorsPermissionsAndGrantsCannotBeProxied(){
  assertNotNull(HomeShortcuts.safeIntent(c,target));
  Intent tainted=new Intent(target).setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
  tainted.setClipData(ClipData.newRawUri("private",Uri.parse("content://private/item")));
  Intent safe=HomeShortcuts.safeIntent(c,tainted);assertNotNull(safe);assertNull(safe.getClipData());assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK,safe.getFlags());
  assertEquals("kept",safe.getStringExtra("activity_extra"));
  Intent selected=new Intent();selected.setSelector(target);assertNull(HomeShortcuts.safeIntent(c,selected));
  install("provider.app","provider.app.Entry",false,null);assertNull(HomeShortcuts.safeIntent(c,target));
  install("provider.app","provider.app.Entry",true,"android.permission.WRITE_SECURE_SETTINGS");assertNull(HomeShortcuts.safeIntent(c,target));
  install(c.getPackageName(),"Own",true,null);assertNull(HomeShortcuts.safeIntent(c,new Intent().setComponent(new ComponentName(c.getPackageName(),"Own"))));
 }
 @Test public void oversizedMalformedOrMissingTargetsRejected(){
  char[] large=new char[33000];Arrays.fill(large,'x');
  assertNull(HomeShortcuts.legacy(c,new Intent()));
  assertNull(HomeShortcuts.safeIntent(c,new Intent(target).putExtra("big",new String(large))));
  assertNull(HomeShortcuts.safeIntent(c,new Intent().setComponent(new ComponentName("gone","Gone"))));
  assertNull(HomeShortcuts.read(c,"not-a-shortcut"));
 }
 @Test public void legacyBroadcastQueuesBoundedApprovalWithoutStartingAnything(){
  ShortcutReceiver r=new ShortcutReceiver();
  for(int n=0;n<12;n++)r.onReceive(c,result().setAction(HomeShortcuts.INSTALL));
  assertEquals(8,HomeShortcuts.prefs(c).getAll().size());assertEquals("",c.getSharedPreferences("k",0).getString("homeApps",""));
  assertNull(Shadows.shadowOf((Application)c).getNextStartedActivity());
  String pending=HomeShortcuts.claimPending(c);assertNotNull(pending);
  ShortcutActivity a=page(new Intent(c,ShortcutActivity.class).putExtra("pendingShortcut",pending));
  assertNotNull(a.dialog);assertTrue(a.dialog.isShowing());assertTrue(a.dialog.getWindow().getAttributes().type<2000);
  a.cancel();assertNull(HomeShortcuts.read(c,pending));noTargetLaunched(a);
 }
 @Test public void createShortcutResultNeedsApprovalThenPersistsAndLaunchesOnlyOnClick()throws Exception{
  // Drive the real CREATE_SHORTCUT result path. No target is started by acceptance.
  controller=Robolectric.buildActivity(ShortcutActivity.class,pick()).create();
  ShortcutActivity a=(ShortcutActivity)controller.get();
  a.onActivityResult(ShortcutActivity.CREATE,Activity.RESULT_OK,result());
  assertNotNull(a.candidate);assertNotNull(a.dialog);assertEquals("",c.getSharedPreferences("k",0).getString("homeApps",""));
  noTargetLaunched(a);a.accept();a.accept();assertTrue(a.isFinishing());
  String key=c.getSharedPreferences("k",0).getString("homeApps","");assertTrue(HomeShortcuts.key(key));
  assertEquals(1,HomeShortcuts.prefs(c).getAll().size());noTargetLaunched(a);
  // A new context/store reader after process-state reconstruction sees the same intent and label.
  assertEquals("An activity",HomeShortcuts.info(c.createPackageContext(c.getPackageName(),0),key).nonLocalizedLabel);
  assertTrue(HomeShortcuts.launch(a,key));Intent launched=Shadows.shadowOf(a).getNextStartedActivity();
  assertEquals(target.getComponent(),launched.getComponent());assertEquals(target.getData(),launched.getData());assertEquals("kept",launched.getStringExtra("activity_extra"));
  install("provider.app","provider.app.Entry",false,null);assertFalse(HomeShortcuts.launch(a,key));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
 }
 @Test public void pendingConfirmationSurvivesRotationWithoutAddingOrLaunching()throws Exception{
  String key=HomeShortcuts.queueLegacy(c,result());HomeShortcuts.claimPending(c);
  ShortcutActivity a=page(new Intent(c,ShortcutActivity.class).putExtra("pendingShortcut",key));
  Bundle state=new Bundle();controller.saveInstanceState(state).pause().stop().destroy();controller=null;
  a=pageWithState(new Intent(c,ShortcutActivity.class).putExtra("pendingShortcut",key),state);
  assertTrue(a.dialog.isShowing());assertEquals("",c.getSharedPreferences("k",0).getString("homeApps",""));noTargetLaunched(a);
  a.onBackPressed();assertTrue(a.isFinishing());assertNull(HomeShortcuts.read(c,key));
 }
 ShortcutActivity pageWithState(Intent i,Bundle b){controller=Robolectric.buildActivity(ShortcutActivity.class,i).create(b).start().resume().visible();return (ShortcutActivity)controller.get();}
 @Test public void pickerResultConfirmationAlsoSurvivesRecreate(){
  controller=Robolectric.buildActivity(ShortcutActivity.class,pick()).create();ShortcutActivity a=(ShortcutActivity)controller.get();
  a.onActivityResult(ShortcutActivity.CREATE,Activity.RESULT_OK,result());Bundle state=new Bundle();
  controller.saveInstanceState(state).pause().stop().destroy();controller=null;
  a=pageWithState(pick(),state);assertEquals("An activity",HomeShortcuts.label(a.candidate));a.accept();
  assertEquals(1,HomeShortcuts.prefs(c).getAll().size());noTargetLaunched(a);
 }
 @Test public void exportedModernEntryRejectsForgedLegacyPayload(){
  ShortcutActivity a=page(result().setComponent(new ComponentName(c,ShortcutActivity.class)).setAction("android.content.pm.action.CONFIRM_PIN_SHORTCUT"));
  assertTrue(a.isFinishing());assertEquals(0,HomeShortcuts.prefs(c).getAll().size());noTargetLaunched(a);
 }
 @Test public void realHomeGridLoadsShortcutLabelIconAndRemovalPersists()throws Exception{
  String key=HomeShortcuts.stage(c,HomeShortcuts.legacy(c,result()));assertTrue(HomeShortcuts.addHome(c,key));
  launcher=Robolectric.buildActivity(MainActivity.class).setup().visible();MainActivity a=launcher.get();
  for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
  a.select("home");IconSurface home=null;for(IconSurface surface:a.page.iconSurfaces)if(IconLayout.HOME.equals(surface.container))home=surface;
  assertNotNull(home);assertEquals(1,home.model().size());IconLayout.Item item=home.model().get(0);
  assertTrue(home.eligible(item));LinearLayout cell=(LinearLayout)home.create(item,0);
  assertEquals("An activity",((TextView)cell.getChildAt(1)).getText().toString());
  a.catalog().worker.submit(()->{}).get(10,TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertNotNull(((ImageView)cell.getChildAt(0)).getDrawable());noTargetLaunched(a);
  HomeShortcuts.remove(a,key);assertNull(HomeShortcuts.read(c,key));assertEquals("",a.sp.getString("homeApps",""));
  assertFalse(IconLayout.read(a.sp,Collections.emptyList()).row(IconLayout.HOME).stream().anyMatch(i->key.equals(i.key)));
 }
 @Test public void bitmapAndResourceIconsPersistAndQuotaIsBounded()throws Exception{
  Intent data=result().putExtra(Intent.EXTRA_SHORTCUT_ICON,Bitmap.createBitmap(512,128,Bitmap.Config.ARGB_8888));
  JSONObject j=HomeShortcuts.legacy(c,data);assertTrue(j.has("bitmap"));String key=HomeShortcuts.stage(c,j);
  Bitmap b=((android.graphics.drawable.BitmapDrawable)HomeShortcuts.icon(c,key)).getBitmap();assertEquals(256,b.getWidth());assertEquals(64,b.getHeight());
  for(int n=1;n<128;n++)assertNotNull(HomeShortcuts.stage(c,HomeShortcuts.legacy(c,result())));
  assertNull(HomeShortcuts.stage(c,j));assertEquals(128,HomeShortcuts.prefs(c).getAll().size());
 }
 @Test public void pickerStartsOnlySelectedCreatorAndCanceledResultLeavesNothing(){
  ShortcutActivity a=page(pick());assertTrue(a.dialog.isShowing());
  a.dialog.getListView().performItemClick(a.dialog.getListView().getChildAt(0),0,0);
  ShadowActivity.IntentForResult launched=Shadows.shadowOf(a).getNextStartedActivityForResult();
  assertNotNull(launched);assertEquals(Intent.ACTION_CREATE_SHORTCUT,launched.intent.getAction());assertEquals(ShortcutActivity.CREATE,launched.requestCode);
  assertEquals(new ComponentName("provider.app","provider.app.Entry"),launched.intent.getComponent());
  a.onActivityResult(ShortcutActivity.CREATE,Activity.RESULT_CANCELED,null);assertTrue(a.isFinishing());assertTrue(HomeShortcuts.prefs(c).getAll().isEmpty());
 }
 @Test public void approvedRecordCannotBeReopenedAsUnapprovedOrDeletedByCancel(){
  String key=HomeShortcuts.stage(c,HomeShortcuts.legacy(c,result()));assertTrue(HomeShortcuts.addHome(c,key));
  ShortcutActivity a=page(new Intent(c,ShortcutActivity.class).putExtra("pendingShortcut",key));
  assertTrue(a.isFinishing());assertNull(a.dialog);assertNotNull(HomeShortcuts.read(c,key));
 }
 @Test public void resourceIconRecordAndTinyBitmapPreserveOriginalSource()throws Exception{
  Intent.ShortcutIconResource resource=new Intent.ShortcutIconResource();resource.packageName="android";resource.resourceName="android:drawable/ic_menu_add";
  JSONObject j=HomeShortcuts.legacy(c,result().putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE,resource));
  assertEquals("android",j.getString("iconPackage"));String key=HomeShortcuts.stage(c,j);assertNotNull(HomeShortcuts.icon(c,key));
  j=HomeShortcuts.legacy(c,result().putExtra(Intent.EXTRA_SHORTCUT_ICON,Bitmap.createBitmap(12,8,Bitmap.Config.ARGB_8888)));
  key=HomeShortcuts.stage(c,j);Bitmap b=((android.graphics.drawable.BitmapDrawable)HomeShortcuts.icon(c,key)).getBitmap();assertEquals(12,b.getWidth());assertEquals(8,b.getHeight());
 }

}
