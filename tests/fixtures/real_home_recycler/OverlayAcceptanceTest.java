package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.robolectric.Shadows.shadowOf;

/** Real production menus and Android windows. No Netflix or device playback claim. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34}, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome", shadows=StorageManagerShadow.class)
public class OverlayAcceptanceTest {
  public static class TestPlayer extends PlayerActivity {
    int pauses,stops,destroys;
    @Override void initVlc() {}
    @Override protected void onPause(){pauses++;super.onPause();}
    @Override protected void onStop(){stops++;super.onStop();}
    @Override protected void onDestroy(){destroys++;super.onDestroy();}
  }
  Application app; HomeKeyService svc;
  @Before public void before() {
    app=RuntimeEnvironment.getApplication();
    GlobalOsd.dismiss(); OsdDialog.dismissAll();
    HomeKeyService.instance=null; HomeKeyService.connected=false;
    MainActivity.foreground=null; PlayerActivity.current=null;
    app.getSharedPreferences("k",0).edit().clear().commit();
    svc=Robolectric.setupService(HomeKeyService.class);
    ShadowSettings.setCanDrawOverlays(true);
  }
  @After public void after() { GlobalOsd.dismiss(); OsdDialog.dismissAll(); svc.onDestroy(); }
  void connected() { svc.onServiceConnected(); }
  OsdDialog top() {
    assertFalse("dialog opened",OsdDialog.OPEN.isEmpty());
    OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
    assertTrue(d.isShowing());
    assertEquals(OsdWindow.type(app),d.getWindow().getAttributes().type);
    assertNull("no activity starts",shadowOf(app).getNextStartedActivity());
    assertNull("no launcher constructed",MainActivity.foreground);
    return d;
  }
  void row(String prefix) {
    OsdDialog d=top();
    for(int i=0;i<d.body.getChildCount();i++) {
      View v=d.body.getChildAt(i);
      if(v instanceof TextView && ((TextView)v).getText().toString().startsWith(prefix)) { assertTrue(v.performClick()); return; }
    }
    fail("missing "+prefix);
  }
  void reset() { OsdDialog.dismissAll(); }
  @Test public void windowSelectionAndLifetime() {
    connected();
    assertTrue(GlobalOsd.open(app));
    assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,GlobalOsd.paramsForTest().type);
    GlobalOsd.dismiss();
    ShadowSettings.setCanDrawOverlays(false);
    assertTrue(GlobalOsd.open(app));
    assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,GlobalOsd.paramsForTest().type);
    GlobalOsd.dismiss();
    LauncherControls.open(app,"general"); OsdDialog d=top();
    svc.onUnbind(new Intent()); assertFalse(d.isShowing()); assertFalse(GlobalOsd.visible());
    assertEquals(OsdWindow.NONE,OsdWindow.type(app)); assertFalse(GlobalOsd.open(app));
    assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void revokedGrantClosesDialogOnOwnKeyWithoutService() {
    LauncherControls.open(app,"general"); OsdDialog d=top();
    ShadowSettings.setCanDrawOverlays(false);
    assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
    assertFalse(d.isShowing()); assertEquals(0,OsdDialog.OPEN.size());
  }
  @Test public void submenuNavigationDoesNotRunLearnedPlaybackMappings() {
    connected(); LauncherControls.open(app,"general");
    RemoteMap.set(app,"down",true,KeyEvent.KEYCODE_DPAD_DOWN);
    RemoteMap.setAction(app,"down","home");
    assertFalse(svc.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
    assertFalse(svc.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN)));
    top();
    assertFalse(svc.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_A)));
  }
  @Test public void generalNestedMenusAndDefaults() {
    LauncherControls.open(app,"general");
    boolean norm=false, games=false;
    for(int i=0;i<top().body.getChildCount();i++){
      String t=((TextView)top().body.getChildAt(i)).getText().toString();
      if(t.startsWith("Volume normalization"))norm=t.contains(": ON");
      if(t.startsWith("Hide Games"))games=t.contains(": ON");
    }
    assertTrue(norm);assertTrue(games);
    row("Volume normalization");
    assertFalse(AudioNormalization.enabled(app));
    assertNull(shadowOf(app).getNextStartedActivity());
    LauncherControls.open(app,"general");row("Volume normalization");
    assertTrue(AudioNormalization.enabled(app));
    LauncherControls.open(app,"general");
    row("Data usage widget");row("Period");top();reset();
    LauncherControls.open(app,"general");row("Data usage widget");row("Billing cycle");top();reset();
    LauncherControls.open(app,"general");row("About");top().getButton(DialogInterface.BUTTON_NEUTRAL).performClick();top();
  }
  @Test public void tabsNestedMenusAndSavedPreferences() {
    LauncherControls.open(app,"tabs");row("Dock columns");row("7");
    assertEquals(7,app.getSharedPreferences("k",0).getInt("dockCols",0));
    LauncherControls.open(app,"tabs");row("Remove or reorder");top().body.getChildAt(0).performClick();top();reset();
    LauncherControls.open(app,"tabs");row("Add tab"); // all tabs may already be present
    assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void librariesEveryKindDetailsAndExplicitPicker() {
    for(String name:LibrarySettings.NAMES){
      reset();LauncherControls.open(app,"libraries");row(name);top();
      top().getButton(DialogInterface.BUTTON_NEUTRAL).performClick();top();
    }
    reset();LauncherControls.open(app,"libraries");row("Kitsunebi default");top();
    reset();LauncherControls.open(app,"libraries");row("Video files");row("Add video");
    Intent i=shadowOf(app).getNextStartedActivity();
    assertNotNull(i);assertEquals(MainActivity.class.getName(),i.getComponent().getClassName());
    assertEquals("video",i.getStringExtra("addMedia"));
  }
  @Test public void liveInternalMenusAndCaptions() {
    for(String name:new String[]{"Playlist slots","Network buffer","Guide channel order","Corner clock","Closed Captions"}){
      reset();LauncherControls.open(app,"live");row(name);top();
    }
    reset();LauncherControls.open(app,"captions");top();
    reset();LauncherControls.open(app,"softmod");assertFalse(OsdDialog.visible());
  }
  @Test public void protectedRefreshBroadcastDeliversWithoutActivity() {
    final int[] count={0};
    BroadcastReceiver r=LauncherSync.register(app,new Runnable(){public void run(){count[0]++;}});
    LauncherSync.changed(app); shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals(1,count[0]); app.unregisterReceiver(r);
    assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void crossProcessRequestUsesConnectedReceiverNotActivity() {
    connected();
    // Simulate caller process lacking the service singleton. Ordered broadcast is queued.
    HomeKeyService.instance=null;HomeKeyService.connected=false;
    ShadowSettings.setCanDrawOverlays(false);
    OsdWindow.open(app);
    HomeKeyService.instance=svc;HomeKeyService.connected=true;
    shadowOf(android.os.Looper.getMainLooper()).idle();
    assertTrue(GlobalOsd.visible());
    assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,GlobalOsd.paramsForTest().type);
    assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void gearAndInternalMenusLeaveRealPlayerLifecycleUntouched() {
    android.content.Intent i=new android.content.Intent(app,TestPlayer.class)
      .putExtra("live",true).putExtra("uris",new String[]{"http://example.invalid/a"})
      .putExtra("titles",new String[]{"A"}).putExtra("index",0);
    org.robolectric.android.controller.ActivityController<TestPlayer> ctl=
      Robolectric.buildActivity(TestPlayer.class,i).create().start().resume().visible();
    TestPlayer player=ctl.get();
    org.robolectric.shadows.ShadowProcess.clearKilledProcesses();
    try {
      RemoteActions.run(player,"settings"); assertTrue(GlobalOsd.visible());
      GlobalOsd.dismiss();
      LauncherControls.open(app,"general");row("Data usage widget");row("Period");top();reset();
      LauncherControls.open(app,"tabs");row("Dock columns");top();reset();
      LauncherControls.open(app,"libraries");row("Video files");top();reset();
      LauncherControls.open(app,"live");row("Network buffer");top();reset();
      assertEquals(0,player.pauses);assertEquals(0,player.stops);assertEquals(0,player.destroys);
      assertTrue(player.active);assertFalse(player.destroyed);
      assertFalse(player.isFinishing());
      assertFalse(org.robolectric.shadows.ShadowProcess.wasKilled(android.os.Process.myPid()));
      assertNull(shadowOf(player).getNextStartedActivity());assertNull(shadowOf(app).getNextStartedActivity());
    } finally {PlayerActivity.current=null;ctl.pause().stop().destroy();}
  }
  @Test public void everyGeneralInternalBranchAndSoftmodRetained() {
    for(String n:new String[]{"About"}) {
      reset();LauncherControls.open(app,"general");row(n);top();
    }
    reset();shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    LauncherControls.open(app,"softmod");top();
    reset();shadowOf(app).denyPermissions(SecureSettingsAccess.WRITE_SECURE);
    LauncherControls.open(app,"softmod");assertFalse(OsdDialog.visible());
  }
  @Test public void unknownRequestedActionCannotStartAnything() {
    connected();ShadowSettings.setCanDrawOverlays(false);
    app.sendBroadcast(new Intent(OsdWindow.OPEN_ACTION+".UNKNOWN").setPackage(app.getPackageName())
      .putExtra("intent",new Intent(app,MainActivity.class)),RemoteControl.PERMISSION);
    shadowOf(android.os.Looper.getMainLooper()).idle();
    assertFalse(GlobalOsd.visible());assertFalse(OsdDialog.visible());assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void playerCallerPrefersExistingMainServiceEvenWithSaw() {
    connected();
    org.robolectric.shadows.ShadowProcess.setProcessName(app.getPackageName()+":player");
    try { OsdWindow.open(app);shadowOf(android.os.Looper.getMainLooper()).idle();
      assertTrue(GlobalOsd.visible());assertNull(shadowOf(app).getNextStartedActivity());
    } finally {org.robolectric.shadows.ShadowProcess.setProcessName("");}
  }


  @Test public void permissionsAndRemoteAreInternalOverlayScreens() {
    LauncherControls.general(app); row("Permissions");
    OsdDialog permissions=top();
    java.util.List<String> labels=new java.util.ArrayList<String>(); collectLabels(permissions.getWindow().getDecorView(), labels);
    for(PermActivity.Item item:PermActivity.permissionItems(app)) assertTrue(item.title,labels.contains(item.title));
    assertNoActivity(); permissions.dismiss();
    LauncherControls.general(app); row("Remote buttons");
    OsdDialog remote=top();
    assertNotNull(row(remote.getWindow().getDecorView(),"Remote artwork:"));
    row(remote.getWindow().getDecorView(),"Remote artwork:").performClick();
    OsdDialog artwork=top(); assertEquals(OsdWindow.type(app),artwork.getWindow().getAttributes().type);
    row(artwork.getWindow().getDecorView(),RemoteProfiles.labels()[0]).performClick();
    row(remote.getWindow().getDecorView(),"Action:").performClick();
    OsdDialog actions=top(); row(actions.getWindow().getDecorView(),RemoteMap.ACTION_LABELS[0]).performClick();
    assertNoActivity();
  }
  static void collectLabels(View v,java.util.List<String> out) {
    if(v instanceof TextView)out.add(((TextView)v).getText().toString());
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collectLabels(((ViewGroup)v).getChildAt(i),out);
  }
  @Test public void overlayRemoteLearningFallbackCapturesAndSwallowsTail() {
    RemoteButtonsMenu menu=new RemoteButtonsMenu(app); menu.open(); menu.beginLearn("settings");
    long t=android.os.SystemClock.uptimeMillis();
    android.view.KeyEvent down=new android.view.KeyEvent(t,t,android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_F9,0);
    assertTrue(menu.dialog.dispatchKeyEvent(down));
    assertNull(menu.learnFor); assertEquals(KeyEvent.KEYCODE_F9,RemoteMap.code(app,"settings"));
    assertTrue(menu.dialog.dispatchKeyEvent(new android.view.KeyEvent(t,t+1,android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_F9,0)));
    menu.beginLearn("settings"); menu.dialog.dismiss(); assertFalse(RemoteLearning.active()); assertNull(menu.learnFor);
    assertNoActivity();
  }
  @Test public void overlayRemoteLearningServicePathAndPermissionsExplicitGrant() {
    HomeKeyService service=Robolectric.buildService(HomeKeyService.class).create().get(); service.onServiceConnected();
    RemoteButtonsMenu menu=new RemoteButtonsMenu(app); menu.open(); menu.beginLearn("settings"); assertTrue(RemoteLearning.active());
    RemoteLearning.capture(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_F10));
    assertNull(menu.learnFor); assertEquals(KeyEvent.KEYCODE_F10,RemoteMap.code(app,"settings")); assertNoActivity();
    menu.dialog.dismiss(); service.onUnbind(new Intent());
    PermissionMenu perms=new PermissionMenu(app); perms.open(); assertNoActivity();
    assertTrue(perms.request("usage")); Intent grant=shadowOf((android.app.Application)app).getNextStartedActivity();
    assertNotNull(grant); assertEquals(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS,grant.getAction());
    assertNull(grant.getComponent()); assertNull(shadowOf((android.app.Application)app).getNextStartedActivity());
  }

  void assertNoActivity(){assertNull(shadowOf(app).getNextStartedActivity()); assertNull(MainActivity.foreground);}
  View row(View root,String prefix) {
    if(root instanceof TextView && ((TextView)root).getText().toString().startsWith(prefix))return root;
    if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){
      View v=row(((ViewGroup)root).getChildAt(i),prefix); if(v!=null)return v;
    }
    return null;
  }
}
