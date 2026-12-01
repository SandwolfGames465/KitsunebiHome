package com.android.cts.kitsunebihome;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowPowerManager;
import android.app.Activity;
import android.app.job.JobScheduler;
import android.content.*;
import android.os.*;
import android.view.View;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk={21,30})
public class PerformanceReportTest {
  Context app;
  PerformanceReport p;
  static Object field(Object o,String n)throws Exception { Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o); }
  static void set(Object o,String n,Object v)throws Exception { Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v); }
  @Before public void before() throws Exception {
    app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("performance_report",0).edit().clear().commit();
    Field f=PerformanceReport.class.getDeclaredField("instance");f.setAccessible(true);f.set(null,null);
    Shadows.shadowOf((PowerManager)app.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
    Constructor<PerformanceReport> ctor=PerformanceReport.class.getDeclaredConstructor(Context.class,boolean.class);
    ctor.setAccessible(true);p=ctor.newInstance(app,true);f.set(null,p);
  }
  void drain() throws Exception {
    ((ExecutorService)field(p,"worker")).submit(()->{}).get(15,TimeUnit.SECONDS);
    ShadowLooper.idleMainLooper();
  }
  String report()throws Exception { return new String(((android.util.AtomicFile)field(p,"file")).readFully(),StandardCharsets.UTF_8); }
  @After public void after()throws Exception {
    if(p.enabled())p.finish(false,null);
    drain();
    ((ExecutorService)field(p,"worker")).shutdownNow();
  }
  @Test public void reportedDisplayRateSetsBudgetAndRefreshChangesResetAnchors() throws Exception {
    Activity a=Robolectric.buildActivity(Activity.class).setup().visible().get();
    View v=new View(a);a.setContentView(v);v.layout(0,0,100,100);
    Shadows.shadowOf(v.getDisplay()).setRefreshRate(120);
    p.start();p.pulse(PerformanceReport.OSD,v,220);
    PerformanceIntervals x=((PerformanceIntervals[])field(p,"stats"))[PerformanceReport.OSD];
    long period=Math.round(1000000000.0/120);x.sample(1000000000L);x.sample(1000000000L+period);
    assertTrue(x.report("rate"),x.report("rate").contains("refresh)=0"));
    x.sample(1000000000L+3*period);assertTrue(x.report("rate").contains("refresh)=1"));
    Shadows.shadowOf(v.getDisplay()).setRefreshRate(60);
    ((android.hardware.display.DisplayManager.DisplayListener)field(p,"displayEvents")).onDisplayChanged(v.getDisplay().getDisplayId());
    x.sample(2000000000L);assertTrue(x.report("rate").contains("N=2"));
    x.sample(2016639000L);assertTrue(x.report("rate").contains("N=3"));
    assertTrue(x.report("rate").contains("refresh)=1"));
    assertTrue(x.report("rate").contains("nominal refresh period=8.333..16.667"));
    p.stopLauncher();a.finish();
  }
  @Test public void playerRecorderIsInertBeforeConstructingAnyAndroidWork() throws Exception {
    Constructor<PerformanceReport> ctor=PerformanceReport.class.getDeclaredConstructor(Context.class,boolean.class);
    ctor.setAccessible(true);PerformanceReport player=ctor.newInstance(app,false);
    for(String n:new String[]{"ui","state","worker","process","power","file"}) assertNull(n,field(player,n));
    player.start();player.stopLauncher();player.watchScroll(null,0);player.overlayInput(null,0);
    assertFalse(player.enabled());assertFalse(player.runJob(58301,()->{}));
  }
  @Test public void playerLifetimeStopsLauncherOverlayRecordingAndDeathClearsGate() throws Exception {
    Activity a=Robolectric.buildActivity(Activity.class).setup().visible().get();
    View v=new View(a);a.setContentView(v);v.layout(0,0,100,100);
    p.start();p.pulse(PerformanceReport.OSD,v,220);assertTrue((Boolean)field(p,"posted"));
    Binder owner=new Binder();PlaybackPresence.set(owner);ShadowLooper.idleMainLooper();
    assertTrue(PlaybackPresence.active);assertFalse((Boolean)field(p,"posted"));
    p.pulse(PerformanceReport.OSD,v,220);assertFalse((Boolean)field(p,"posted"));
    Field death=PlaybackPresence.class.getDeclaredField("death");death.setAccessible(true);
    ((IBinder.DeathRecipient)death.get(null)).binderDied();assertFalse(PlaybackPresence.active);
    p.pulse(PerformanceReport.OSD,v,220);assertTrue((Boolean)field(p,"posted"));
    p.stopLauncher();assertFalse((Boolean)field(p,"posted"));a.finish();
  }
  static final class FakePlayer extends Binder {
    volatile long until;volatile int configured,snapshots;volatile boolean configOnUi;
    @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags) {
      in.enforceInterface("com.android.cts.kitsunebihome.PlaybackDiagnostics");
      if(code==IBinder.FIRST_CALL_TRANSACTION) {
        in.readLong();until=in.readLong();configured++;
        configOnUi=Thread.currentThread()==Looper.getMainLooper().getThread();
        out.writeNoException();return true;
      }
      if(code==IBinder.FIRST_CALL_TRANSACTION+2){until=0;return true;}
      snapshots++;out.writeNoException();out.writeString("late-picture=9\n2000ms picture is too late to be displayed (missing 25 ms)\n");return true;
    }
  }
  @Test public void nativeDiagnosticsRequireConsentAndAreMergedOffPlaybackUi() throws Exception {
    FakePlayer player=new FakePlayer();PlaybackPresence.set(player);drain();
    assertEquals(0,player.configured);assertEquals(0,player.snapshots);
    p.start();drain();assertTrue(player.until>SystemClock.elapsedRealtime());
    assertTrue(player.until<=SystemClock.elapsedRealtime()+PerformanceIntervals.DURATION_MS);
    assertFalse(player.configOnUi);assertTrue(player.snapshots>0);
    p.finish(true,null);drain();assertEquals(0,player.until);
    assertTrue(report().contains("late-picture=9"));assertTrue(report().contains("missing 25 ms"));
    int calls=player.snapshots;ShadowLooper.idleMainLooper(61,TimeUnit.SECONDS);drain();
    assertEquals(calls,player.snapshots);
    PlaybackPresence.clear(player);drain();
  }
  @Test public void factoryDoesNotInitializeRecorderForNonLauncherProcess() throws Exception {
    Field f=PerformanceReport.class.getDeclaredField("instance");f.setAccessible(true);f.set(null,null);
    PerformanceReport other=PerformanceReport.get(new ContextWrapper(app){
      @Override public String getPackageName(){return "some.other.process:player";}
    });
    assertNull(field(other,"ui"));assertNull(field(other,"state"));assertNull(field(other,"worker"));
    f.set(null,p);
  }
  @Test public void defaultOffAndExactConsent() {
    assertFalse(p.enabled());
    assertEquals("OFF",p.status());
    assertEquals("Enabling this will send a getprop of your device's model and build, and send performance stats for the next few days.",PerformanceReport.CONSENT);
    assertTrue(((JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getAllPendingJobs().isEmpty());
  }
  @Test public void explicitStartIsIdempotentAndOffStopsSynchronously()throws Exception {
    p.start();long deadline=(Long)field(p,"deadline");p.start();
    assertTrue(p.enabled());assertEquals(deadline,((Long)field(p,"deadline")).longValue());
    p.finish(true,null);assertFalse(p.enabled());assertFalse((Boolean)field(p,"posted"));
    assertTrue(((JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getAllPendingJobs().isEmpty());
    drain();assertTrue(report().contains("Stopped by user"));
    assertTrue(report().contains("CPU ms="));assertTrue(report().contains("excludes :player"));
    assertTrue(report().contains("NOT kernel/system wakeups"));
    assertFalse(report().contains("Android ID="));
  }
  @Test public void screenOffStopsPendingFramesAndNeverSchedulesAnother()throws Exception {
    Activity a=Robolectric.buildActivity(Activity.class).setup().visible().get();
    View v=new View(a);a.setContentView(v);v.layout(0,0,100,100);
    p.start();p.pulse(PerformanceReport.HOME,v,140);
    assertTrue((Boolean)field(p,"posted"));
    Shadows.shadowOf((PowerManager)app.getSystemService(Context.POWER_SERVICE)).setIsInteractive(false);
    app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));ShadowLooper.idleMainLooper();
    assertFalse((Boolean)field(p,"posted"));
    p.pulse(PerformanceReport.HOME,v,140);assertFalse((Boolean)field(p,"posted"));
    a.finish();
  }
  @Test public void expiryMakesFinalLocalReportCancelsJobsAndStopsRecording()throws Exception {
    p.start();set(p,"elapsedDeadline",Math.max(1,SystemClock.elapsedRealtime()-1));
    p.runJob(58302,()->{});
    assertFalse(p.enabled());drain();
    assertTrue(report().contains("72-hour limit reached"));
    assertTrue(((JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getAllPendingJobs().isEmpty());
  }
  @Test public void offlineOrInvalidEndpointKeepsLocalShareFile()throws Exception {
    set(p,"endpoint","http://127.0.0.1/not-https");
    p.start();p.finish(true,null);drain();
    assertTrue(report().contains("Stopped by user"));
    assertFalse(PerformanceReportPost.send("http://127.0.0.1",new byte[]{1}));
    assertFalse(PerformanceReportPost.send("https://example.invalid",new byte[5*1024*1024]));
  }
  @Test public void disabledAndScreenOffJoystickWatchDoesNotPollAndDetachCleansUp()throws Exception {
    HomeKeyService s=Robolectric.buildService(HomeKeyService.class).create().get();
    s.getSharedPreferences("k",0).edit().putBoolean("xboxCursor",false).commit();
    CursorJoystick joystick=new CursorJoystick(s);
    p.start();joystick.attach();joystick.attach();
    ShadowLooper.idleMainLooper(2,TimeUnit.SECONDS);
    PerformanceProcess process=(PerformanceProcess)field(p,"process");
    assertEquals(0,process.counts.get(PerformanceProcess.JOYSTICK_WATCH));
    Shadows.shadowOf((PowerManager)app.getSystemService(Context.POWER_SERVICE)).setIsInteractive(false);
    app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    s.getSharedPreferences("k",0).edit().putBoolean("xboxCursor",true).commit();
    ShadowLooper.idleMainLooper(2,TimeUnit.SECONDS);
    assertEquals(0,process.counts.get(PerformanceProcess.JOYSTICK_WATCH));
    joystick.detach();joystick.detach();
    assertFalse(joystick.running);
    s.getSharedPreferences("k",0).edit().putBoolean("xboxCursor",false).commit();
    ShadowLooper.idleMainLooper(2,TimeUnit.SECONDS);
    assertEquals(0,process.counts.get(PerformanceProcess.JOYSTICK_WATCH));
  }
  @Test public void processCountersDoNotCollectBeforeOrAfterConsent()throws Exception {
    PerformanceReport.note(PerformanceProcess.WIDGET_TICK);
    PerformanceProcess process=(PerformanceProcess)field(p,"process");
    assertEquals(0,process.counts.get(PerformanceProcess.WIDGET_TICK));
    p.start();PerformanceReport.note(PerformanceProcess.WIDGET_TICK);
    assertEquals(1,process.counts.get(PerformanceProcess.WIDGET_TICK));
    p.finish(true,null);PerformanceReport.note(PerformanceProcess.WIDGET_TICK);
    assertEquals(1,process.counts.get(PerformanceProcess.WIDGET_TICK));
  }
}
