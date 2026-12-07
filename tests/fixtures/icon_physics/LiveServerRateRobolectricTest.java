package com.android.cts.kitsunebihome;

import android.content.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Deterministic counters and fresh-snapshot wiring, not a native network-speed benchmark. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveServerRateRobolectricTest {
  Context c; SharedPreferences prefs;
  ActivityController<PlayerRestartRobolectricTest.Fake> controller;
  PlayerRestartRobolectricTest.Fake p;
  @Before public void boot(){c=RuntimeEnvironment.getApplication();prefs=c.getSharedPreferences(LiveBufferStore.FILE,0);prefs.edit().clear().commit();}
  @After public void close(){if(p!=null){p.release.countDown();p.initRelease.countDown();p.hardExit();if(p.netMonitor!=null)p.netMonitor.dispose();}if(controller!=null)controller.destroy();PlayerActivity.current=null;}
  TuneInHold hold(){return new TuneInHold(1000,7500,100000);}
  void rate(TuneInHold h,double expected,long now){assertEquals(expected,h.throughput(now),0.00001);}
  @Test public void delayedFirstCounterDoesNotCountUnobservedTime(){TuneInHold h=hold();h.sample(9000,3000000);h.sample(10000,4000000);rate(h,1000000,10000);}
  @Test public void oneCounterIsOnlyBaselineNeverSpeed(){TuneInHold h=hold();h.sample(9000,3000000);rate(h,0,12000);}
  @Test public void delayedMainDeliveryDoesNotDiluteWorkerWindow(){TuneInHold h=hold();h.sample(2000,100);h.sample(3000,1000100);rate(h,1000000,15000);}
  @Test public void duplicateTimestampCannotInjectBytes(){TuneInHold h=hold();h.sample(2000,100);h.sample(2000,999999);h.sample(3000,1100);rate(h,1000,3000);}
  @Test public void outOfOrderTimestampCannotResetOrInjectBytes(){TuneInHold h=hold();h.sample(2000,100);h.sample(1000,900000);h.sample(3000,1100);rate(h,1000,3000);}
  @Test public void preTuneAndUnavailableCountersAreIgnored(){TuneInHold h=hold();h.sample(999,999999);h.sample(2000,-1);h.sample(3000,100);h.sample(4000,1100);rate(h,1000,4000);}
  @Test public void resetClearsOldBytesAndElapsedWindow(){TuneInHold h=hold();h.sample(2000,0);h.sample(3000,1000000);h.sample(4000,50);rate(h,0,4000);assertEquals(0,h.estimatedBufferMs());h.sample(5000,1050);rate(h,1000,5000);}
  @Test public void unsignedWrapDoesNotProduceHugeRate(){TuneInHold h=hold();h.sample(2000,4294967290L);h.sample(3000,5);rate(h,0,3000);h.sample(4000,1005);rate(h,1000,4000);}
  @Test public void freshZeroDeltaCountsRealIdleTime(){TuneInHold h=hold();h.sample(2000,100);h.sample(3000,1100);h.sample(4000,1100);rate(h,500,4000);}
  @Test public void tinyPositiveEvidenceHasNoInventedSpeedFloor(){TuneInHold h=hold();h.sample(2000,100);h.sample(3000,101);rate(h,1,3000);}
  @Test public void futureSampleIsNotEvidenceBeforeItsTimestamp(){TuneInHold h=hold();h.sample(2000,0);h.sample(3000,1000);rate(h,0,2999);}
  @Test public void oldServerEstimatesDoNotCarryIntoNewMeasurementVersion(){LiveBufferStore.Entry e=new LiveBufferStore.Entry();e.speedBps=1;e.ts=System.currentTimeMillis();String url="http://user:pw@host.invalid/token";String current=LiveBufferStore.serverKey(url);assertTrue(current.startsWith("s2"));prefs.edit().putString("s"+current.substring(2),e.encode()).commit();assertNull(new LiveBufferStore(c).server(url));}
  @Test public void validTinyRatePersistsWithoutChangingChannelOrMainSettings(){LiveBufferStore s=new LiveBufferStore(c);s.saveChannel(0,"channel","tv",11000,100000);String channel=prefs.getString(LiveBufferStore.channelKey(0,"channel","tv"),null);c.getSharedPreferences("k",0).edit().putInt("liveCacheMs",7500).commit();s.saveServer("http://host.invalid/a",1);assertEquals(1,s.server("http://host.invalid/b").speedBps,0);assertEquals(channel,prefs.getString(LiveBufferStore.channelKey(0,"channel","tv"),null));assertEquals(7500,c.getSharedPreferences("k",0).getInt("liveCacheMs",0));}
  @Test public void invalidSamplesCannotCreateOrRefreshServerEntry(){LiveBufferStore s=new LiveBufferStore(c);String url="http://host.invalid/a",key=LiveBufferStore.serverKey(url);for(double v:new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY,LiveBufferStore.MAX_BPS+1})s.saveServer(url,v);assertFalse(prefs.contains(key));s.saveServer(url,1000);String before=prefs.getString(key,null);s.saveServer(url,Double.NaN);assertEquals(before,prefs.getString(key,null));}
  PlayerRestartRobolectricTest.Fake player(){Intent i=new Intent().putExtra("uris",new String[]{"http://host.invalid/a"}).putExtra("titles",new String[]{"One"}).putExtra("live",true);controller=Robolectric.buildActivity(PlayerRestartRobolectricTest.Fake.class,i).create();p=controller.get();p.active=true;p.pendingTune=false;p.netDown=false;p.live=true;p.tuneStart=1000;p.hold=hold();p.holdActive=true;return p;}
  PlayerSnapshot snapshot(long time,long bytes){PlayerSnapshot x=new PlayerSnapshot();x.statsAt=time;x.read=bytes;return x;}
  @Test public void acceptedSnapshotsUseAcquisitionTimeNotMainClock(){player();p.applySnapshot(p.generation,snapshot(2000,100));p.applySnapshot(p.generation,snapshot(3000,1100));rate(p.hold,1000,15000);}
  @Test public void wrongGenerationAndPendingTuneCannotContaminateWindow(){player();p.applySnapshot(p.generation-1,snapshot(2000,900000));p.pendingTune=true;p.applySnapshot(p.generation,snapshot(3000,900000));p.pendingTune=false;p.applySnapshot(p.generation,snapshot(4000,100));p.applySnapshot(p.generation,snapshot(5000,1100));rate(p.hold,1000,5000);}
  @Test public void pausedAndReleasedHoldCannotExtendStartupSample(){player();p.applySnapshot(p.generation,snapshot(2000,100));p.userPaused=true;p.applySnapshot(p.generation,snapshot(3000,999999));p.userPaused=false;p.applySnapshot(p.generation,snapshot(4000,2100));p.holdActive=false;p.applySnapshot(p.generation,snapshot(5000,999999));rate(p.hold,1000,5000);}
  @Test public void missingStatsTimestampNeverCountsAsFreshCounter(){player();PlayerSnapshot stale=snapshot(-1,999999);p.applySnapshot(p.generation,stale);p.applySnapshot(p.generation,snapshot(4000,100));p.applySnapshot(p.generation,snapshot(5000,1100));rate(p.hold,1000,5000);}
  @Test public void userPauseResumeRebaselinesAndRejectsPreResumeSnapshot(){
    player(); long base=android.os.SystemClock.elapsedRealtime();
    p.hold=new TuneInHold(base,7500,100000);
    p.applySnapshot(p.generation,snapshot(base,100));
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(1000));
    p.applySnapshot(p.generation,snapshot(base+1000,1100));rate(p.hold,1000,base+1000);
    p.requestPlaying(false);rate(p.hold,0,base+1000);
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(5000));
    p.requestPlaying(true);
    p.applySnapshot(p.generation,snapshot(base+2000,999999));rate(p.hold,0,base+6000);
    p.applySnapshot(p.generation,snapshot(base+6000,2100));rate(p.hold,0,base+6000);
    p.applySnapshot(p.generation,snapshot(base+7000,3100));rate(p.hold,1000,base+7000);
  }
}
