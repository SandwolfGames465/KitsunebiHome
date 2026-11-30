package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Actual app bootstrap, permissions UI, cursor fallback and dadb key codec. Shell transport is a recorded boundary, not a device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34},application=AdbLoopbackTest.App.class,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class AdbLoopbackTest {
  public static class App extends Application { @Override public String getPackageName(){return AdbLoopback.PACKAGE;} }
  Application app; AdbLoopback.Factory original; Fake session;
  final List<String> commands=Collections.synchronizedList(new ArrayList<String>());
  class Fake implements AdbLoopback.Session {
    boolean grants=true,accept=true;volatile boolean closed;
    final CountDownLatch close=new CountDownLatch(1);
    public boolean command(String cmd){
      commands.add(cmd);
      if(cmd.contains(SecureSettingsAccess.WRITE_SECURE)&&grants)shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
      return accept;
    }
    public void close(){closed=true;close.countDown();}
  }
  @Before public void before(){
    app=RuntimeEnvironment.getApplication();original=AdbLoopback.factory;
    AdbLoopback.cancel(null);AdbLoopback.authorized=false;AdbLoopback.lastAutomatic=-60000;AdbLoopback.status="Not connected";
    SoftmodSettings.prefs(app).edit().clear().commit();
    shadowOf(app).denyPermissions(SecureSettingsAccess.WRITE_SECURE,SecureSettingsAccess.DUMP);
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    session=new Fake();AdbLoopback.factory=new AdbLoopback.Factory(){public AdbLoopback.Session open(Context c){return session;}};
    OsdDialog.dismissAll();HomeKeyService.instance=null;HomeKeyService.connected=false;
  }
  @After public void after(){
    AdbLoopback.cancel(null);AdbLoopback.factory=original;HomeKeyService.gestureHook=null;HomeKeyService.boundsHook=null;
    OsdDialog.dismissAll();AdbLoopback.authorized=false;shadowOf(Looper.getMainLooper()).idle();
  }
  AdbLoopback.Job job(){AdbLoopback.setEnabled(app,true);AdbLoopback.Job j=new AdbLoopback.Job(app,this,null);j.session=session;return j;}
  @Test public void optInDefaultOffNoNetworkOrGrant(){
    assertFalse(AdbLoopback.enabled(app));assertFalse(AdbLoopback.request(app,this,null));
    assertFalse(AdbLoopback.input(app,this,new int[]{1,2},null));assertTrue(commands.isEmpty());
    assertFalse(SoftmodSettings.granted(app));
  }
  @Test public void bootstrapGrantsWssFirstVerifiesThenPreservesOtherServicesAndReappliesOnlySavedPolicy()throws Exception{
    Settings.Secure.putString(app.getContentResolver(),SecureSettingsAccess.LIST,"other.one/.Service:other.two/.Service");
    Settings.Secure.putString(app.getContentResolver(),SoftmodSettings.ICON_LIST,"unrelated");
    SoftmodSettings.prefs(app).edit().putString(SoftmodSettings.K_OWN_HIDE,"wifi").commit();
    assertTrue(AdbLoopback.bootstrap(job()));
    assertTrue(commands.get(0).endsWith(SecureSettingsAccess.WRITE_SECURE));assertEquals(3,commands.size());
    assertTrue(commands.get(1).endsWith(SecureSettingsAccess.DUMP));assertTrue(commands.get(2).endsWith("SYSTEM_ALERT_WINDOW allow"));
    String enabled=Settings.Secure.getString(app.getContentResolver(),SecureSettingsAccess.LIST);
    assertTrue(enabled.startsWith("other.one/.Service:other.two/.Service:"));assertTrue(HomeKeyService.listed(enabled,new ComponentName(app,HomeKeyService.class)));
    assertEquals("unrelated,wifi",Settings.Secure.getString(app.getContentResolver(),SoftmodSettings.ICON_LIST));
    assertEquals(0,Settings.Global.getInt(app.getContentResolver(),"adb_enabled",0));
    assertEquals(0,Settings.Global.getInt(app.getContentResolver(),"adb_wifi_enabled",0));
    assertTrue(AdbLoopback.authorized);assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void successfulShellExitWithoutEffectiveGrantCannotUnlockOrReapply()throws Exception{
    session.grants=false;
    assertFalse(AdbLoopback.bootstrap(job()));assertEquals(1,commands.size());assertFalse(AdbLoopback.authorized);
    assertFalse(SoftmodSettings.granted(app));assertNull(Settings.Secure.getString(app.getContentResolver(),SecureSettingsAccess.LIST));
  }
  @Test public void rejectedWssStopsBeforeEveryOtherOperation()throws Exception{
    session.grants=false;session.accept=false;
    assertFalse(AdbLoopback.bootstrap(job()));assertEquals(1,commands.size());assertFalse(AdbLoopback.authorized);
  }
  @Test public void ownedAdbKeepOptInIsOnlyWayToRestoreSavedTransports()throws Exception{
    SoftmodSettings.prefs(app).edit().putBoolean(SoftmodSettings.K_ADB_KEEP,true).putInt(SoftmodSettings.K_ADB_USB,1).putInt(SoftmodSettings.K_ADB_WIFI,0).commit();
    assertTrue(AdbLoopback.bootstrap(job()));
    assertEquals(1,Settings.Global.getInt(app.getContentResolver(),"adb_enabled",0));
    assertEquals(0,Settings.Global.getInt(app.getContentResolver(),"adb_wifi_enabled",0));
    for(String cmd:commands){assertFalse(cmd.contains("tcpip"));assertFalse(cmd.contains("setprop"));assertFalse(cmd.contains("adb_wifi_enabled"));}
  }
  @Test public void privateKeyUsesNoBackupPersistsAndDoesNotRegenerateDamage()throws Exception{
    AdbLoopback.key(app);File dir=AdbLoopback.keyDirectory(app),priv=new File(dir,"adbkey");
    assertTrue(dir.getCanonicalPath().startsWith(app.getNoBackupFilesDir().getCanonicalPath()+File.separator));
    byte[] saved=Files.readAllBytes(priv.toPath());AdbLoopback.key(app);assertArrayEquals(saved,Files.readAllBytes(priv.toPath()));
    assertEquals("rw-------",java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(priv.toPath())));
    assertEquals("rwx------",java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.toPath())));
    Files.write(priv.toPath(),new byte[]{1,2,3});
    try{AdbLoopback.key(app);fail("damaged trusted identity must fail closed");}catch(Exception expected){}
    assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(priv.toPath()));
  }
  @Test public void noArbitraryCommandsCoordinatesOrDurations(){
    assertEquals("input tap 12 34",AdbLoopback.motionCommand(new int[]{12,34}));
    assertEquals("input swipe 1 2 3 4 300",AdbLoopback.motionCommand(new int[]{1,2,3,4}));
    assertNull(AdbLoopback.motionCommand(new int[]{-1,4}));assertNull(AdbLoopback.motionCommand(new int[]{32768,4}));
    assertNull(AdbLoopback.motionCommand(new int[]{1,2,3}));assertNull(AdbLoopback.motionCommand(null));
    assertEquals("127.0.0.1",AdbLoopback.HOST);assertEquals(5555,AdbLoopback.PORT);
  }
  @Test public void cancelBeforeTransportAssignmentClosesLateSessionWithoutCommands()throws Exception{
    final CountDownLatch entering=new CountDownLatch(1),release=new CountDownLatch(1);
    AdbLoopback.factory=new AdbLoopback.Factory(){public AdbLoopback.Session open(Context c)throws Exception{entering.countDown();assertTrue(release.await(2,TimeUnit.SECONDS));return session;}};
    AdbLoopback.setEnabled(app,true);
    assertEquals(AdbLoopback.PACKAGE,app.getPackageName());assertTrue(AdbLoopback.request(app,this,null));assertTrue(entering.await(2,TimeUnit.SECONDS));
    assertFalse(AdbLoopback.request(app,new Object(),null));AdbLoopback.cancel(this);release.countDown();
    assertTrue(session.close.await(2,TimeUnit.SECONDS));assertTrue(commands.isEmpty());assertFalse(AdbLoopback.authorized);
  }
  @Test public void optOutCancelsLiveJobAndDoesNotRevokeAnExistingGrant()throws Exception{
    AdbLoopback.Job j=job();shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    AdbLoopback.current=j;AdbLoopback.setEnabled(app,false);
    assertTrue(j.cancelled);assertTrue(session.closed);assertFalse(AdbLoopback.enabled(app));
    assertTrue(SoftmodSettings.granted(app));assertTrue(commands.isEmpty());
  }
  @Test public void actualBootReceiverBootstrapsBeforeWssAndDoesNotStartAnActivity()throws Exception{
    AdbLoopback.setEnabled(app,true);assertFalse(SoftmodSettings.granted(app));
    new MyPackageReplacedReceiver().onReceive(app,new Intent(Intent.ACTION_BOOT_COMPLETED));
    assertTrue(session.close.await(3,TimeUnit.SECONDS));
    assertTrue(commands.get(0).endsWith(SecureSettingsAccess.WRITE_SECURE));assertTrue(SoftmodSettings.granted(app));
    assertTrue(AdbLoopback.authorized);assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void lockedBootAndUnknownBroadcastNeverTouchCredentialKey(){
    AdbLoopback.setEnabled(app,true);
    new MyPackageReplacedReceiver().onReceive(app,new Intent("android.intent.action.LOCKED_BOOT_COMPLETED"));
    new MyPackageReplacedReceiver().onReceive(app,new Intent("arbitrary"));
    assertTrue(commands.isEmpty());assertNull(AdbLoopback.current);
  }
  View find(View v,String text){if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View got=find(((ViewGroup)v).getChildAt(i),text);if(got!=null)return got;}return null;}
  @Test public void permissionsEntryExistsWithoutWssAndUsesOverlayOnly(){
    PermissionMenu.show(app);OsdDialog permissions=OsdDialog.OPEN.get(0);
    View entry=find(permissions.getWindow().getDecorView(),AdbLoopback.LABEL);assertNotNull(entry);entry.performClick();
    assertEquals(2,OsdDialog.OPEN.size());OsdDialog helper=OsdDialog.OPEN.get(1);
    assertNotNull(find(helper.getWindow().getDecorView(),"Use local ADB helper"));
    assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,helper.getWindow().getAttributes().type);
    assertFalse(SoftmodSettings.granted(app));assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void actualMouseRejectedGestureUsesTypedShellTapAndRemainsSerialized()throws Exception{
    AdbLoopback.setEnabled(app,true);AdbLoopback.authorized=true;
    HomeKeyService s=Robolectric.buildService(HomeKeyService.class).create().get();
    HomeKeyService.boundsHook=new HomeKeyService.BoundsHook(){public int[] bounds(){return new int[]{1920,1080};}};
    HomeKeyService.gestureHook=new HomeKeyService.GestureHook(){public boolean send(android.accessibilityservice.GestureDescription g,android.accessibilityservice.AccessibilityService.GestureResultCallback cb){return false;}};
    assertTrue(s.enterMouse());s.cx=111;s.cy=222;s.tap(111,222);
    assertTrue(session.close.await(3,TimeUnit.SECONDS));shadowOf(Looper.getMainLooper()).idle();
    assertEquals(Arrays.asList("input tap 111 222"),commands);assertFalse(s.busy);assertTrue(s.mouse);s.exitMouse();
  }
  HomeKeyService cursor(boolean cancel) {
    AdbLoopback.setEnabled(app,true);AdbLoopback.authorized=true;
    HomeKeyService s=Robolectric.buildService(HomeKeyService.class).create().get();
    HomeKeyService.boundsHook=new HomeKeyService.BoundsHook(){public int[] bounds(){return new int[]{1920,1080};}};
    HomeKeyService.gestureHook=new HomeKeyService.GestureHook(){public boolean send(android.accessibilityservice.GestureDescription g,android.accessibilityservice.AccessibilityService.GestureResultCallback cb){
      if(cancel){cb.onCancelled(g);return true;}return false;
    }};
    assertTrue(s.enterMouse());return s;
  }
  @Test public void cancelledNativeGestureFallsBackToBoundedSwipe()throws Exception{
    HomeKeyService s=cursor(true);s.cy=100;
    s.edgeScroll(1);
    assertTrue(session.close.await(3,TimeUnit.SECONDS));shadowOf(Looper.getMainLooper()).idle();
    assertEquals(1,commands.size());assertTrue(commands.get(0).startsWith("input swipe "));
    assertTrue(commands.get(0).endsWith(" 300"));assertFalse(s.busy);s.exitMouse();
  }
  @Test public void disabledHelperLeavesNativeFailureWithoutShell()throws Exception{
    HomeKeyService s=cursor(false);AdbLoopback.setEnabled(app,false);s.tap(50,50);
    assertFalse(s.busy);assertEquals(1,s.fails);assertTrue(commands.isEmpty());s.exitMouse();
  }
  @Test public void mouseExitCancelsFallbackBeforeLateTransportStartsInput()throws Exception{
    HomeKeyService s=cursor(false);
    final CountDownLatch entering=new CountDownLatch(1),release=new CountDownLatch(1);
    AdbLoopback.factory=new AdbLoopback.Factory(){public AdbLoopback.Session open(Context c)throws Exception{entering.countDown();assertTrue(release.await(2,TimeUnit.SECONDS));return session;}};
    s.tap(50,50);assertTrue(entering.await(2,TimeUnit.SECONDS));assertTrue(s.busy);
    s.exitMouse();release.countDown();assertTrue(session.close.await(2,TimeUnit.SECONDS));
    assertFalse(s.mouse);assertFalse(s.busy);assertTrue(commands.isEmpty());
  }
  @Test public void updateReceiverAlsoBootstrapsWithoutWss()throws Exception{
    AdbLoopback.setEnabled(app,true);
    new MyPackageReplacedReceiver().onReceive(app,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
    assertTrue(session.close.await(3,TimeUnit.SECONDS));
    assertTrue(commands.get(0).endsWith(SecureSettingsAccess.WRITE_SECURE));assertTrue(AdbLoopback.authorized);
  }

  @Test public void replacementWhileUserLockedCannotTouchKeyOrStartBootstrap()throws Exception{
    AdbLoopback.setEnabled(app,true);
    shadowOf((UserManager)app.getSystemService(Context.USER_SERVICE)).setUserUnlocked(false);
    assertFalse(AdbLoopback.request(app,this,null));
    new MyPackageReplacedReceiver().onReceive(app,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
    assertTrue(commands.isEmpty());assertNull(AdbLoopback.current);
    try{AdbLoopback.key(app);fail("locked credential storage");}catch(IOException expected){}
  }

  @Test public void inputWatchdogCancelsBlockedConnectionAndLateSessionCannotInject()throws Exception{
    AdbLoopback.setEnabled(app,true);AdbLoopback.authorized=true;
    final CountDownLatch entering=new CountDownLatch(1),release=new CountDownLatch(1);
    AdbLoopback.factory=new AdbLoopback.Factory(){public AdbLoopback.Session open(Context c)throws Exception{
      entering.countDown();assertTrue(release.await(6,TimeUnit.SECONDS));return session;
    }};
    assertTrue(AdbLoopback.input(app,this,new int[]{5,6},null));assertTrue(entering.await(2,TimeUnit.SECONDS));
    AdbLoopback.Job j=AdbLoopback.current;
    try{j.deadline.get(4,TimeUnit.SECONDS);}catch(CancellationException expected){}
    assertTrue(j.cancelled);assertTrue(j.finished.get());assertEquals("Connection timed out",AdbLoopback.status);
    release.countDown();assertTrue(session.close.await(2,TimeUnit.SECONDS));assertTrue(commands.isEmpty());
  }

}
