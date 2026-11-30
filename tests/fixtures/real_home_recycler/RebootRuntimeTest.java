package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34},application=RebootRuntimeTest.App.class,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class RebootRuntimeTest {
 public static class App extends Application {@Override public String getPackageName(){return AdbLoopback.PACKAGE;}}
 Application app; HomeKeyService host; RebootCountdownService service;
 long wall=1800000000000L,elapsed=100000;
 int systemCalls,rootCommands,rootChecks;
 RebootScreenGuardAccess.Factory oldDiagnostics;
 RebootAccess.Operations real;RebootAccess.Shell shell;RebootCountdownService.Clock oldClock;
 @Before public void setup(){
  app=RuntimeEnvironment.getApplication();GlobalOsd.dismiss();OsdDialog.dismissAll();
  shadowOf(app).grantPermissions("android.permission.REBOOT");
  RebootSchedule.prefs(app).edit().clear().commit();HomeKeyService.instance=null;HomeKeyService.connected=false;
  host=Robolectric.setupService(HomeKeyService.class);host.onServiceConnected();ShadowSettings.setCanDrawOverlays(true);
  if(Build.VERSION.SDK_INT>=31)shadowOf((AlarmManager)app.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(true);
  oldClock=RebootCountdownService.clock;
  RebootCountdownService.clock=new RebootCountdownService.Clock(){public long wall(){return wall;}public long elapsed(){return elapsed;}};
  real=RebootAccess.operations;shell=RebootAccess.shell;
  oldDiagnostics=RebootScreenGuardAccess.factory;
  RebootScreenGuardAccess.factory=new RebootScreenGuardAccess.Factory(){public RebootScreenGuard.Transport open(Context c,int backend){return new RebootScreenGuard.Transport(){
   public boolean allowed(){return true;}public void close(){}
   public RebootScreenGuard.Reply read(RebootScreenGuard.Command command,long remaining){return new RebootScreenGuard.Reply(command==RebootScreenGuard.Command.POWER
    ?"POWER MANAGER (dumpsys power)\nWake Locks: size=0\nSuspend Blockers: size=0\n"
    :"WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)\nDisplay: mDisplayId=0\nmHoldScreenWindow=null\nWINDOW MANAGER WINDOWS (dumpsys window windows)\n",true);}
  };}};
  RebootAccess.shell=new RebootAccess.Shell(){public boolean run(boolean reboot){if(reboot)throw new AssertionError("real shell path not permitted");return true;}};
  RebootAccess.operations=new RebootAccess.Operations(){
   public boolean system(Context c){systemCalls++;return true;}
   public boolean root(boolean reboot){if(reboot)rootCommands++;else rootChecks++;return true;}
  };
 }
 @After public void cleanup(){
  if(service!=null)service.onDestroy();host.onDestroy();OsdDialog.dismissAll();AdbLoopback.cancel(null);
  RebootScreenGuardAccess.factory=oldDiagnostics;
  RebootAccess.operations=real;RebootAccess.shell=shell;RebootCountdownService.clock=oldClock;RebootAccess.root=false;RebootAccess.rootUntil=0;
 }
 void settle(){
  long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
  while(System.nanoTime()<end){
   shadowOf(Looper.getMainLooper()).idle();
   if(service==null||service.ending||service.canceling||(!service.checking&&!service.executing&&service.dialog!=null))return;
   Thread.yield();
  }
  fail("Fake reboot worker did not settle");
 }
 void worker()throws Exception {settle();}
 void start(int backend){
  RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).putInt(RebootSchedule.BACKEND,backend)
    .putString(RebootSchedule.REVISION,"revision").putString(RebootSchedule.CLAIM,"occurrence").putLong(RebootSchedule.CLAIM_AT,wall).commit();
  service=Robolectric.buildService(RebootCountdownService.class).create().get();
  assertEquals(Service.START_NOT_STICKY,service.onStartCommand(new Intent().putExtra("occurrence","occurrence"),0,1));
  settle();
 }
 void advance(long ms){wall+=ms;elapsed+=ms;service.tick.run();settle();}
 @Test public void installReservationPreventsCountdownAndLateDispatchStaysBusy(){
  UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(app);
  String token=barrier.reserveInstall("adb","org.example.app",2);assertNotNull(token);
  start(RebootAccess.SYSTEM);assertFalse(service.running);assertNull(service.dialog);assertEquals(0,systemCalls);
  assertTrue(barrier.finishInstall(token));
  start(RebootAccess.SYSTEM);assertTrue(service.valid());
  assertNull(barrier.reserveInstall("app","org.example.app",2));advance(60000);
  assertTrue(barrier.read().busy());assertNull(barrier.reserveInstall("app","org.example.app",2));
 }
 @Test public void fullSixtySecondVisibleCountdownAndFakeSystemOnly(){
  start(RebootAccess.SYSTEM);assertTrue(RebootSchedule.status+" /running="+service.running+" ending="+service.ending,service.valid());assertEquals("Rebooting in 60s",service.label.getText().toString());
  assertTrue(service.wake.isHeld());assertEquals(0,systemCalls);advance(59000);assertEquals("Rebooting in 1s",service.label.getText().toString());assertEquals(0,systemCalls);
  advance(1000);assertEquals(1,systemCalls);assertTrue(service.ending);assertNull(service.wake);assertNull(service.dialog);
 }
 @Test public void cancelKeysOwnDownRepeatsUpAcrossBothOverlayHosts(){
  for(boolean saw:new boolean[]{true,false})for(int key:new int[]{4,97,111,23,66,96}){
   ShadowSettings.setCanDrawOverlays(saw);start(RebootAccess.SYSTEM);OsdDialog d=service.dialog;assertNotNull(d);
   assertTrue(d.dispatchKeyEvent(new KeyEvent(1,1,KeyEvent.ACTION_DOWN,key,0)));assertTrue(service.canceling);assertTrue(d.isShowing());
   assertTrue(d.dispatchKeyEvent(new KeyEvent(1,2,KeyEvent.ACTION_DOWN,key,3)));assertTrue(d.isShowing());
   wall+=60000;elapsed+=60000;assertFalse(service.guard.live());assertEquals(0,systemCalls);
   assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));assertTrue(service.ending);assertNull(service.wake);service.onDestroy();
  }
 }
 @Test public void orphanUpDoesNotCancelAndCanceledUpNeverRearms(){
  start(RebootAccess.SYSTEM);OsdDialog d=service.dialog;
  d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,4));assertTrue(service.running);
  d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,4));
  d.dispatchKeyEvent(new KeyEvent(0,0,KeyEvent.ACTION_UP,4,0,0,0,0,KeyEvent.FLAG_CANCELED));assertTrue(service.ending);assertEquals(0,systemCalls);
 }
 @Test public void revokedPermissionOverlayLockAndWallChangesFailClosed(){
  for(int fault=0;fault<5;fault++){
   shadowOf(app).grantPermissions("android.permission.REBOOT");ShadowSettings.setCanDrawOverlays(true);
   shadowOf((KeyguardManager)app.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(false);
   start(RebootAccess.SYSTEM);assertTrue(RebootSchedule.status+" /running="+service.running+" ending="+service.ending,service.valid());
   if(fault==0)shadowOf(app).denyPermissions("android.permission.REBOOT");
   if(fault==1){ShadowSettings.setCanDrawOverlays(false);host.onUnbind(new Intent());}
   if(fault==2)shadowOf((KeyguardManager)app.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(true);
   if(fault==3)wall+=10000;
   if(fault==4)RebootSchedule.prefs(app).edit().putString(RebootSchedule.REVISION,"edited").commit();
   service.tick.run();assertTrue(service.ending);assertNull(service.wake);assertEquals(0,systemCalls);service.onDestroy();
   if(fault==1)host.onServiceConnected();
  }
 }
 @Test public void missingClaimDuplicateAndProcessRestartCannotResume(){
  start(RebootAccess.SYSTEM);OsdDialog d=service.dialog;
  service.onStartCommand(new Intent().putExtra("occurrence","occurrence"),0,2);assertSame(d,service.dialog);
  service.onDestroy();service=Robolectric.buildService(RebootCountdownService.class).create().get();
  service.onStartCommand(new Intent().putExtra("occurrence","occurrence"),0,3);assertFalse(service.running);assertNull(service.dialog);
  service.onStartCommand(null,0,4);assertFalse(service.running);assertEquals(0,systemCalls);
 }
 @Test public void failedRootProbeAndFreshRootAtZeroUseNoActualCommand()throws Exception{
  RebootAccess.shell=new RebootAccess.Shell(){public boolean run(boolean reboot){return false;}};
  start(RebootAccess.ROOT);worker();assertTrue(service.ending);assertNull(service.wake);assertEquals(0,rootCommands);
  service.onDestroy();RebootAccess.shell=new RebootAccess.Shell(){public boolean run(boolean reboot){if(reboot)throw new AssertionError();return true;}};
  start(RebootAccess.ROOT);worker();assertTrue(RebootSchedule.status+" /running="+service.running+" ending="+service.ending,service.valid());advance(60000);worker();assertEquals(1,rootChecks);assertEquals(1,rootCommands);assertTrue(service.ending);
  service.onDestroy();start(RebootAccess.ROOT);assertFalse(service.running);assertEquals(1,rootCommands);
 }
 @Test public void rootLosesPrivilegeOrGuardDuringFinalVerification()throws Exception{
  RebootAccess.operations=new RebootAccess.Operations(){public boolean system(Context c){throw new AssertionError();}public boolean root(boolean reboot){
   if(reboot)throw new AssertionError("must not execute");rootChecks++;service.canceling=true;return true;
  }};
  start(RebootAccess.ROOT);worker();advance(60000);worker();assertEquals(1,rootChecks);assertEquals(0,rootCommands);
 }
 @Test public void durableOccurrenceConsumptionAndStaleToken(){
  long now=System.currentTimeMillis(),at=now-1000;
  RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).putString(RebootSchedule.TOKEN,"t").putLong(RebootSchedule.AT,at).commit();
  Intent i=new Intent(RebootSchedule.FIRE).putExtra("token","t").putExtra("at",at);
  assertFalse(RebootSchedule.consume(app,new Intent(i).putExtra("token","wrong"),now));
  assertTrue(RebootSchedule.consume(app,i,now));assertFalse(RebootSchedule.consume(app,i,now));
  assertTrue(RebootSchedule.claim(app,"t",now));assertFalse(RebootSchedule.claim(app,"t",now));
  assertEquals(RebootSchedule.date(at,java.util.TimeZone.getDefault()),RebootSchedule.prefs(app).getString(RebootSchedule.CONSUMED,""));
 }
 @Test public void missedAndOldClaimSkipAndBootOnlyRearms(){
  long now=System.currentTimeMillis(),at=now-100000;
  RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).putString(RebootSchedule.TOKEN,"late").putLong(RebootSchedule.AT,at).commit();
  assertFalse(RebootSchedule.consume(app,new Intent(RebootSchedule.FIRE).putExtra("token","late").putExtra("at",at),now));
  assertFalse(RebootSchedule.claim(app,"late",now));
  new RebootRearmReceiver().onReceive(app,new Intent(Intent.ACTION_BOOT_COMPLETED));
  assertNull(shadowOf(app).getNextStartedService());
  RebootSchedule.prefs(app).edit().putString(RebootSchedule.CLAIM,"old").putLong(RebootSchedule.CLAIM_AT,now-11000).commit();
  assertFalse(RebootSchedule.claim(app,"old",now));
 }
 @Test public void defaultOffExactDeniedAndShortServiceTimeoutCleanup(){
  assertFalse(RebootSchedule.prefs(app).getBoolean(RebootSchedule.ENABLED,false));RebootSchedule.rearm(app,System.currentTimeMillis());assertEquals(0,RebootSchedule.prefs(app).getLong(RebootSchedule.AT,-1));
  if(Build.VERSION.SDK_INT>=31){
   shadowOf((AlarmManager)app.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(false);
   RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).commit();RebootSchedule.rearm(app,System.currentTimeMillis());
   assertEquals(0,RebootSchedule.prefs(app).getLong(RebootSchedule.AT,-1));
   assertEquals("Exact alarm access required",RebootSchedule.status);
   shadowOf((AlarmManager)app.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(true);
  }
  start(RebootAccess.SYSTEM);assertTrue(service.wake.isHeld());service.onTimeout(1);assertNull(service.wake);assertTrue(service.ending);assertEquals(0,systemCalls);
 }
 View find(View v,String text){if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(text))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View x=find(g.getChildAt(i),text);if(x!=null)return x;}}return null;}
 OsdDialog top(){return OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);}
 @Test public void actualSettingsDefaultOffWeekdaysClockTimePickerAndParents(){
  for(boolean saw:new boolean[]{true,false}){
   ShadowSettings.setCanDrawOverlays(saw);RebootSchedule.prefs(app).edit().clear().commit();
   ClockFormat.set(app,1);
   assertTrue(RebootSettings.use24Hour(app));
   ClockFormat.set(app,3);assertFalse(RebootSettings.use24Hour(app));
   ClockFormat.set(app,1);
   final OsdDialog parent=new OsdDialog.Builder(app).setTitle("Parent").setPositiveButton("Back",null).show();
   parent.childAction(new Runnable(){public void run(){RebootSettings.show(app);}});
   OsdDialog settings=top();Switch enabled=(Switch)find(settings.getWindow().getDecorView(),"Enable Auto Reboot");assertNotNull(enabled);assertFalse(enabled.isChecked());
   enabled.setChecked(true);assertTrue(RebootSchedule.prefs(app).getBoolean(RebootSchedule.ENABLED,false));
   assertEquals(RebootAccess.SYSTEM,RebootSchedule.prefs(app).getInt(RebootSchedule.BACKEND,0));
   CheckBox mon=(CheckBox)find(settings.getWindow().getDecorView(),"Mon");assertTrue(mon.isChecked());mon.setChecked(false);assertEquals(126,RebootSchedule.prefs(app).getInt(RebootSchedule.DAYS,0));
   View time=find(settings.getWindow().getDecorView(),"Time:");assertTrue(((TextView)time).getText().toString().contains("0300 hrs"));time.performClick();
   OsdDialog picker=top();TimePicker widget=(TimePicker)picker.body.getChildAt(0);assertTrue(widget.is24HourView());widget.setHour(14);widget.setMinute(17);
   picker.getButton(-1).performClick();assertSame(settings,top());assertEquals(14,RebootSchedule.prefs(app).getInt(RebootSchedule.HOUR,-1));assertTrue(((TextView)time).getText().toString().contains("1417 hrs"));
   time.performClick();top().getButton(-2).performClick();assertSame(settings,top());assertEquals(14,RebootSchedule.prefs(app).getInt(RebootSchedule.HOUR,-1));
   settings.getButton(-1).performClick();assertSame(parent,top());parent.dismiss();
  }
 }
 @Test public void exactDeniedNeverEnablesAndSettingsLinkIsExplicit(){
  if(Build.VERSION.SDK_INT<31)return;
  shadowOf((AlarmManager)app.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(false);
  RebootSettings.show(app);OsdDialog d=top();Switch enabled=(Switch)find(d.getWindow().getDecorView(),"Enable Auto Reboot");enabled.setChecked(true);
  assertFalse(enabled.isChecked());assertFalse(RebootSchedule.prefs(app).getBoolean(RebootSchedule.ENABLED,false));
  assertNull(shadowOf(app).getNextStartedActivity());
  android.content.pm.ResolveInfo resolve=new android.content.pm.ResolveInfo();resolve.activityInfo=new android.content.pm.ActivityInfo();resolve.activityInfo.name="ExactAlarm";resolve.activityInfo.packageName="android";
  shadowOf(app.getPackageManager()).addResolveInfoForIntent(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+app.getPackageName())),resolve);
  find(d.getWindow().getDecorView(),"Allow exact alarm timing").performClick();
  Intent opened=shadowOf(app).getNextStartedActivity();assertNotNull(opened);assertEquals(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,opened.getAction());
 }
 @Test public void receiverFgsDenialConsumesWithoutRetryOrReboot(){
  final int[] calls={0};
  Context denied=new ContextWrapper(app){@Override public ComponentName startForegroundService(Intent i){calls[0]++;throw new IllegalStateException("FGS start denied");}};
  long at=System.currentTimeMillis()-1000;RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).putString(RebootSchedule.TOKEN,"denied").putLong(RebootSchedule.AT,at).commit();
  Intent i=new Intent(RebootSchedule.FIRE).putExtra("token","denied").putExtra("at",at);
  new RebootAlarmReceiver().onReceive(denied,i);assertEquals(1,calls[0]);assertEquals("Countdown unavailable; occurrence skipped",RebootSchedule.status);
  new RebootAlarmReceiver().onReceive(denied,i);assertEquals(1,calls[0]);assertEquals(0,systemCalls);
 }
 @Test public void zeroRootPrivilegeFailureNeverSendsCommand()throws Exception{
  RebootAccess.operations=new RebootAccess.Operations(){public boolean system(Context c){throw new AssertionError();}public boolean root(boolean reboot){if(reboot)throw new AssertionError("must not reboot");rootChecks++;return false;}};
  start(RebootAccess.ROOT);worker();advance(60000);worker();assertTrue(service.ending);assertEquals(1,rootChecks);assertEquals(0,rootCommands);
 }
 @Test public void explicitCancelDismissDestroyAndScreenOffReleaseEveryResource(){
  for(int action=0;action<4;action++){
   start(RebootAccess.SYSTEM);
   if(action==0)((ViewGroup)service.label.getParent()).getChildAt(1).performClick();
   if(action==1)service.dialog.dismiss();
   if(action==2)service.onDestroy();
   if(action==3)service.changes.onReceive(app,new Intent(Intent.ACTION_SCREEN_OFF));
   shadowOf(Looper.getMainLooper()).idle();assertTrue("action "+action,service.ending);assertNull(service.wake);assertNull(service.changes);assertNull(service.dialog);assertEquals(0,systemCalls);
  }
 }

 @Test public void typedAdbRebootFreshConnectionRechecksGuardAndOptIn()throws Exception{
  final AdbLoopback.Factory original=AdbLoopback.factory;
  final java.util.List<String> commands=java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
  try{
   for(int fault=0;fault<3;fault++){
    final int f=fault;final boolean[] live={true};final java.util.concurrent.CountDownLatch closed=new java.util.concurrent.CountDownLatch(1);
    AdbLoopback.setEnabled(app,true);AdbLoopback.authorized=true;RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).commit();
    AdbLoopback.factory=new AdbLoopback.Factory(){public AdbLoopback.Session open(Context c){
      if(f==1)live[0]=false;
      if(f==2)SoftmodSettings.prefs(app).edit().putBoolean(AdbLoopback.KEY,false).commit();
      return new AdbLoopback.Session(){public boolean command(String cmd){commands.add(cmd);return true;}public void close(){closed.countDown();}};
    }};
    assertTrue(AdbLoopback.reboot(app,this,new RebootAccess.Guard(){public boolean live(){return live[0];}},null));
    assertTrue(closed.await(5,java.util.concurrent.TimeUnit.SECONDS));shadowOf(Looper.getMainLooper()).idle();
    if(f==0){assertEquals(java.util.Arrays.asList("reboot"),commands);commands.clear();}else assertTrue(commands.isEmpty());
   }
  }finally{AdbLoopback.cancel(null);AdbLoopback.factory=original;AdbLoopback.authorized=false;AdbLoopback.setEnabled(app,false);}
 }

}
