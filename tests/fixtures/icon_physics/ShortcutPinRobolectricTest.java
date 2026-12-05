package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,shadows={ShortcutPinRobolectricTest.Pin.class,ShortcutPinRobolectricTest.Launcher.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class ShortcutPinRobolectricTest {
 @Implements(LauncherApps.PinItemRequest.class) public static class Pin {
  static boolean valid,acceptResult;static int accepts;static ShortcutInfo info;
  @Implementation protected boolean isValid(){return valid;}
  @Implementation protected int getRequestType(){return LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT;}
  @Implementation protected ShortcutInfo getShortcutInfo(){return info;}
  @Implementation protected boolean accept(){accepts++;valid=false;return acceptResult;}
 }
 @Implements(LauncherApps.class) public static class Launcher {
  static String startedPackage,startedId;static UserHandle startedUser;static List<String> retained;
  @Implementation protected LauncherApps.PinItemRequest getPinItemRequest(Intent i){return i.getParcelableExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST);}
  @Implementation protected void startShortcut(String pkg,String id,android.graphics.Rect bounds,Bundle options,UserHandle user){
   startedPackage=pkg;startedId=id;startedUser=user;
  }
  @Implementation protected List<ShortcutInfo> getShortcuts(LauncherApps.ShortcutQuery query,UserHandle user){return Arrays.asList(Pin.info,new ShortcutInfo.Builder(RuntimeEnvironment.getApplication(),"other").setShortLabel("Other").setIntent(new Intent(Intent.ACTION_VIEW)).build());}
  @Implementation protected void pinShortcuts(String pkg,List<String> ids,UserHandle user){retained=new ArrayList<String>(ids);}
 }
 Context c;ActivityController<ShortcutActivity> controller;
 @Before public void before(){
  c=RuntimeEnvironment.getApplication();HomeShortcuts.prefs(c).edit().clear().commit();c.getSharedPreferences("k",0).edit().clear().commit();
  Pin.valid=true;Pin.acceptResult=true;Pin.accepts=0;Launcher.startedPackage=Launcher.startedId=null;Launcher.retained=null;
  Context provider=new ContextWrapper(c){@Override public String getPackageName(){return "provider.app";}};
  Pin.info=new ShortcutInfo.Builder(provider,"pinned-id").setShortLabel("Provider action").setIntent(new Intent(Intent.ACTION_VIEW)).build();
  Shadows.shadowOf((UserManager)c.getSystemService(Context.USER_SERVICE)).setSerialNumberForUser(android.os.Process.myUserHandle(),7);
 }
 Intent request(){
  return new Intent(c,ShortcutActivity.class).setAction(LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT)
   .putExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST,Shadow.newInstanceOf(LauncherApps.PinItemRequest.class));
 }
 ShortcutActivity start(Intent i){controller=Robolectric.buildActivity(ShortcutActivity.class,i).setup().visible();return controller.get();}
 @After public void after(){if(controller!=null)controller.pause().stop().destroy();}
 @Test public void platformPinRequiresConfirmationAcceptsExactlyOnceAndLaunchesThroughLauncherApps(){
  ShortcutActivity a=start(request());assertNotNull(a.dialog);assertTrue(a.dialog.isShowing());assertEquals(0,Pin.accepts);
  assertEquals(0,HomeShortcuts.prefs(c).getAll().size());assertNull(Launcher.startedId);a.accept();a.accept();
  assertEquals(1,Pin.accepts);String key=c.getSharedPreferences("k",0).getString("homeApps","");assertTrue(HomeShortcuts.key(key));
  assertNull(Launcher.startedId);assertTrue(HomeShortcuts.launch(c,key));assertEquals("provider.app",Launcher.startedPackage);assertEquals("pinned-id",Launcher.startedId);assertEquals(android.os.Process.myUserHandle(),Launcher.startedUser);
 }
 @Test public void cancelAndInvalidRequestNeverAcceptOrPersist(){
  ShortcutActivity a=start(request());a.onBackPressed();assertEquals(0,Pin.accepts);assertTrue(HomeShortcuts.prefs(c).getAll().isEmpty());
  controller.pause().stop().destroy();controller=null;Pin.valid=false;a=start(request());assertTrue(a.isFinishing());assertEquals(0,Pin.accepts);
 }
 @Test public void canceledBetweenPromptAndAddDoesNotPersist(){
  ShortcutActivity a=start(request());Pin.valid=false;a.accept();assertEquals(0,Pin.accepts);assertTrue(HomeShortcuts.prefs(c).getAll().isEmpty());assertEquals("",c.getSharedPreferences("k",0).getString("homeApps",""));
 }
 @Test public void rejectedAcceptDoesNotPersistOrInvokeTarget(){
  ShortcutActivity a=start(request());Pin.acceptResult=false;a.accept();assertEquals(1,Pin.accepts);assertTrue(HomeShortcuts.prefs(c).getAll().isEmpty());assertNull(Launcher.startedId);
 }
 @Test public void realRequestReturnedFromCreatorUsesSameConfirmation(){
  Intent picker=new Intent(c,ShortcutActivity.class).setAction(ShortcutActivity.PICK);
  controller=Robolectric.buildActivity(ShortcutActivity.class,picker).create();ShortcutActivity a=controller.get();
  a.onActivityResult(ShortcutActivity.CREATE,Activity.RESULT_OK,request());assertNotNull(a.dialog);assertEquals(0,Pin.accepts);a.accept();assertEquals(1,Pin.accepts);assertNull(Launcher.startedId);
 }
 @Test public void rotationBeforeApprovalKeepsRequestAndDoesNotAcceptTwice(){
  Intent i=request();ShortcutActivity a=start(i);Bundle state=new Bundle();controller.saveInstanceState(state).pause().stop().destroy();controller=null;
  controller=Robolectric.buildActivity(ShortcutActivity.class,i).create(state).start().resume().visible();a=controller.get();
  assertEquals(0,Pin.accepts);assertNotNull(a.dialog);a.accept();assertEquals(1,Pin.accepts);assertEquals(1,HomeShortcuts.prefs(c).getAll().size());
 }
 @Test public void removingOnePinRetainsOtherPlatformPinsButNotRemovedId()throws Exception{
  ShortcutActivity a=start(request());a.accept();String key=c.getSharedPreferences("k",0).getString("homeApps","");
  org.json.JSONObject removed=HomeShortcuts.read(c,key);HomeShortcuts.prefs(c).edit().remove(key).commit();
  HomeShortcuts.unpin(c,removed);assertEquals(Collections.singletonList("other"),Launcher.retained);
 }
 @Test public void duplicateLocalPlacementKeepsPlatformPinAndMissingProfileCannotLaunch()throws Exception{
  ShortcutActivity a=start(request());a.accept();String key=c.getSharedPreferences("k",0).getString("homeApps","");
  org.json.JSONObject removed=HomeShortcuts.read(c,key);HomeShortcuts.stage(c,removed);HomeShortcuts.prefs(c).edit().remove(key).commit();
  HomeShortcuts.unpin(c,removed);assertNull(Launcher.retained);
  removed.put("user",99999);String missing=HomeShortcuts.stage(c,removed);assertFalse(HomeShortcuts.launch(c,missing));assertNull(Launcher.startedId);
 }
}
