package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.os.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34},application=RebootScreenGuardRuntimeTest.App.class,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class RebootScreenGuardRuntimeTest {
 public static class App extends Application {@Override public String getPackageName(){return AdbLoopback.PACKAGE;}}
 Application app;HomeKeyService host;RebootCountdownService service;
 RebootScreenGuardAccess.Factory oldFactory;RebootAccess.Operations oldOperations;RebootCountdownService.Clock oldClock;
 volatile RebootScreenGuard.State state=RebootScreenGuard.State.CLEAR;
 volatile int samples,dispatches;long wall=1800000000000L,elapsed=100000;
 @Before public void setup(){
  app=RuntimeEnvironment.getApplication();GlobalOsd.dismiss();OsdDialog.dismissAll();
  shadowOf(app).grantPermissions("android.permission.REBOOT");
  RebootSchedule.prefs(app).edit().clear().commit();HomeKeyService.instance=null;HomeKeyService.connected=false;
  host=Robolectric.setupService(HomeKeyService.class);host.onServiceConnected();ShadowSettings.setCanDrawOverlays(true);
  if(Build.VERSION.SDK_INT>=31)shadowOf((AlarmManager)app.getSystemService(Context.ALARM_SERVICE)).setCanScheduleExactAlarms(true);
  oldFactory=RebootScreenGuardAccess.factory;oldOperations=RebootAccess.operations;oldClock=RebootCountdownService.clock;
  RebootCountdownService.clock=new RebootCountdownService.Clock(){public long wall(){return wall;}public long elapsed(){return elapsed;}};
  RebootScreenGuardAccess.factory=new RebootScreenGuardAccess.Factory(){public RebootScreenGuard.Transport open(Context c,int backend){samples++;return new RebootScreenGuard.Transport(){
    public boolean allowed(){return true;}
    public RebootScreenGuard.Reply read(RebootScreenGuard.Command command,long remaining){
      if(state==RebootScreenGuard.State.UNKNOWN)return new RebootScreenGuard.Reply("Permission Denial\n",false);
      String output=command==RebootScreenGuard.Command.POWER?"POWER MANAGER (dumpsys power)\nWake Locks: size=0\nSuspend Blockers: size=0\n"
       :"WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)\nDisplay: mDisplayId=0\nmHoldScreenWindow="+(state==RebootScreenGuard.State.HELD?"Window{123 u0 org.other/PIP}":"null")+"\nWINDOW MANAGER WINDOWS (dumpsys window windows)\n";
      return new RebootScreenGuard.Reply(output,true);
    }
    public void close(){}
  };}};
  RebootAccess.operations=new RebootAccess.Operations(){public boolean system(Context c){assertNotEquals(Looper.getMainLooper(),Looper.myLooper());dispatches++;return true;}public boolean root(boolean reboot){throw new AssertionError("not a root test");}};
 }
 @After public void cleanup()throws Exception{
  if(service!=null)service.onDestroy();
  final java.util.concurrent.Future<?> drained=RebootAccess.worker.submit(new Runnable(){public void run(){}});
  pump(new Condition(){public boolean done(){return RebootScreenGuardAccess.WORKER.getActiveCount()==0&&drained.isDone();}},false);
  RebootScreenGuardAccess.factory=oldFactory;RebootAccess.operations=oldOperations;RebootCountdownService.clock=oldClock;
  host.onDestroy();OsdDialog.dismissAll();RebootSchedule.clearDeferred(app);
 }
 interface Condition {boolean done();}
 void pump(Condition condition,boolean required)throws Exception{
  long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
  while(System.nanoTime()<end){shadowOf(Looper.getMainLooper()).idle();if(condition.done())return;Thread.yield();}
  if(required)fail("Timed out waiting for fake asynchronous work");
 }
 void settle()throws Exception{pump(new Condition(){public boolean done(){return service.ending||service.dialog!=null&&!service.checking&&!service.executing;}},true);shadowOf(Looper.getMainLooper()).idle();}
 void start()throws Exception{
  RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).putInt(RebootSchedule.BACKEND,RebootAccess.SYSTEM)
   .putString(RebootSchedule.REVISION,"revision").putString(RebootSchedule.CLAIM,"occurrence").putLong(RebootSchedule.CLAIM_AT,wall).commit();
  service=Robolectric.buildService(RebootCountdownService.class).create().get();
  service.onStartCommand(new Intent().putExtra("occurrence","occurrence"),0,1);settle();
 }
 @Test public void heldAnyAppBeforeCountdownDefersDurablyWithoutDialog()throws Exception{
  state=RebootScreenGuard.State.HELD;start();assertTrue(service.ending);assertNull(service.dialog);assertEquals(0,dispatches);
  assertTrue(RebootSchedule.prefs(app).getLong(RebootSchedule.RETRY_AT,0)>wall);
  assertFalse(UpdateRebootBarrier.forContext(app).read().busy());
 }
 @Test public void unknownPermissionDoesNotBecomeClear()throws Exception{
  state=RebootScreenGuard.State.UNKNOWN;start();assertTrue(service.ending);assertEquals(0,dispatches);
  assertTrue(RebootSchedule.status.contains("deferred"));assertTrue(RebootSchedule.prefs(app).contains(RebootSchedule.RETRY_TOKEN));
 }
 @Test public void lockArrivingDuringCountdownDefers()throws Exception{
  start();assertTrue(service.valid());state=RebootScreenGuard.State.HELD;wall+=3000;elapsed+=3000;service.tick.run();
  pump(new Condition(){public boolean done(){return service.ending;}},true);assertEquals(0,dispatches);assertNull(service.dialog);
 }
 @Test public void lockAtZeroDefersWithoutDispatch()throws Exception{
  start();state=RebootScreenGuard.State.HELD;wall+=60000;elapsed+=60000;service.tick.run();
  pump(new Condition(){public boolean done(){return service.ending;}},true);assertEquals(0,dispatches);
 }
 @Test public void clearSamplesThenFakeSystemDispatchAndBusyReservation()throws Exception{
  start();assertTrue(service.valid());wall+=60000;elapsed+=60000;service.tick.run();
  pump(new Condition(){public boolean done(){return service.ending;}},true);assertEquals(1,dispatches);assertTrue(samples>=3);
  assertTrue(UpdateRebootBarrier.forContext(app).read().busy());assertFalse(RebootSchedule.prefs(app).contains(RebootSchedule.RETRY_TOKEN));
 }
 @Test public void postHandshakeCheckCanStillStopDispatch()throws Exception{
  start();state=RebootScreenGuard.State.HELD;
  final boolean[] clear={true};
  RebootScreenGuardAccess.factory=new RebootScreenGuardAccess.Factory(){public RebootScreenGuard.Transport open(Context c,int backend){
    if(clear[0]){clear[0]=false;return oldClear();}return oldHeld();
  }};
  wall+=60000;elapsed+=60000;service.tick.run();pump(new Condition(){public boolean done(){return service.ending;}},true);
  assertEquals(0,dispatches);assertFalse(service.backendMayDispatch);assertFalse(UpdateRebootBarrier.forContext(app).read().busy());
 }
 RebootScreenGuard.Transport oldClear(){return fixed(false);}RebootScreenGuard.Transport oldHeld(){return fixed(true);}
 RebootScreenGuard.Transport fixed(final boolean held){return new RebootScreenGuard.Transport(){public boolean allowed(){return true;}public void close(){}public RebootScreenGuard.Reply read(RebootScreenGuard.Command c,long remaining){return new RebootScreenGuard.Reply(c==RebootScreenGuard.Command.POWER?"POWER MANAGER (dumpsys power)\nWake Locks: size=0\nSuspend Blockers: size=0\n":"WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)\nDisplay: mDisplayId=0\nmHoldScreenWindow="+(held?"Window{b u0 org.other/PIP}":"null")+"\nWINDOW MANAGER WINDOWS (dumpsys window windows)\n",true);}};}
 @Test public void savedRetryConsumesExactlyOnceAfterProcessObjectsGone()throws Exception{
  state=RebootScreenGuard.State.HELD;start();service.onDestroy();service=null;
  android.content.SharedPreferences p=RebootSchedule.prefs(app);String token=p.getString(RebootSchedule.RETRY_TOKEN,"");long at=p.getLong(RebootSchedule.RETRY_AT,0);
  Intent retry=new Intent(RebootSchedule.FIRE).putExtra("retry",true).putExtra("token",token).putExtra("at",at);
  assertFalse(RebootSchedule.consume(app,new Intent(retry).putExtra("token","wrong"),at));
  assertTrue(RebootSchedule.consume(app,retry,at));assertFalse(RebootSchedule.consume(app,retry,at));assertTrue(RebootSchedule.claim(app,token,at));
 }
 @Test public void busyInstallerRetrySurvivesServiceDestruction()throws Exception{
  UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(app);String token=barrier.reserveInstall("adb","org.other.app",2);assertNotNull(token);
  start();assertTrue(service.ending);service.onDestroy();assertTrue(RebootSchedule.prefs(app).contains(RebootSchedule.RETRY_TOKEN));
  assertTrue(barrier.finishInstall(token));
 }
 @Test public void settingsChangeAndExpiryInvalidateRetry()throws Exception{
  state=RebootScreenGuard.State.HELD;start();android.content.SharedPreferences p=RebootSchedule.prefs(app);
  String token=p.getString(RebootSchedule.RETRY_TOKEN,"");long at=p.getLong(RebootSchedule.RETRY_AT,0);
  p.edit().putString(RebootSchedule.REVISION,"changed").commit();
  assertFalse(RebootSchedule.consume(app,new Intent(RebootSchedule.FIRE).putExtra("retry",true).putExtra("token",token).putExtra("at",at),at));
  assertFalse(p.contains(RebootSchedule.RETRY_TOKEN));
 }
 @Test public void explicitCancelClearsDurableRetry()throws Exception{
  start();assertTrue(RebootSchedule.prefs(app).contains(RebootSchedule.RETRY_TOKEN));service.finish("Occurrence canceled");
  assertFalse(RebootSchedule.prefs(app).contains(RebootSchedule.RETRY_TOKEN));assertFalse(UpdateRebootBarrier.forContext(app).read().busy());assertEquals(0,dispatches);
 }
}
