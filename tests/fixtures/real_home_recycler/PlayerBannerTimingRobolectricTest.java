package com.android.cts.kitsunebihome;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;

/** Actual PlayerActivity banner callbacks under a paused main looper, with no VLC or emulator. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerBannerTimingRobolectricTest {
  PlayerActivity a;
  @Before public void before() {
    a=Robolectric.buildActivity(PlayerActivity.class).get();
    a.live=true; a.active=true; a.pendingTune=false;
    a.banner=new PlayerBanner(a,new FrameLayout(a));
    a.showInfo();
  }
  @After public void after() { a.h.removeCallbacksAndMessages(null); }
  void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)); }
  boolean visible() { return a.banner.view.getVisibility()==View.VISIBLE; }
  void frames() { a.hasDisplayedFrame=true; a.announceLiveStart(SystemClock.elapsedRealtime()); }
  void key(int key) { a.onKeyDown(key,new KeyEvent(KeyEvent.ACTION_DOWN,key)); }

  @Test public void tuneIsVisibleAt1535AndHidesAt1536FromFrames() {
    idle(723); assertTrue(visible()); frames();
    idle(1535); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void noFramesNeverArmsIncludingNativeLookingStatusAndVout() {
    a.playingSeen=true; a.voutSeen=true; a.nativePct=100;
    a.setStatus("Playing",false); a.showInfo();
    a.announceLiveStart(SystemClock.elapsedRealtime()); // refuses an unproved start
    idle(10000); assertTrue(visible());
    assertEquals(-1,a.bannerTiming.remaining(SystemClock.uptimeMillis()));
  }
  @Test public void repeatedFramesAndAutomaticInfoDoNotExtendTune() {
    frames(); idle(1000); frames(); a.showInfo();
    idle(535); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void manualInfoDuringTuneKeeps4000AcrossLateFrames() {
    idle(100); key(KeyEvent.KEYCODE_INFO);
    idle(1000); frames(); idle(1536); assertTrue(visible());
    idle(1463); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void manualInfoDoesNotGetExtendedByLateFrames() {
    key(KeyEvent.KEYCODE_INFO); idle(3500); frames();
    idle(499); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void manualInfoExpiredBeforeFramesStaysHidden() {
    key(KeyEvent.KEYCODE_INFO); idle(4000); assertFalse(visible());
    frames(); idle(1536); assertFalse(visible());
  }
  @Test public void okAfterTuneGetsItsOwn4000() {
    frames(); idle(1536); assertFalse(visible());
    key(KeyEvent.KEYCODE_DPAD_CENTER); assertTrue(visible());
    idle(3999); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void digitAfterExpiredTuneOpensFor4000() {
    frames(); idle(1536); assertFalse(visible());
    a.digit(7); a.h.removeCallbacks(a.commitDigits); assertTrue(visible());
    idle(3999); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void manualSeekControlAfterExpiredTuneOpensFor4000() {
    frames(); idle(1536); assertFalse(visible());
    key(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD); assertTrue(visible());
    idle(3999); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void rejectedPendingTuneProofDoesNotArm() {
    a.pendingTune=true; a.hasDisplayedFrame=true;
    a.announceLiveStart(SystemClock.elapsedRealtime());
    assertEquals(-1,a.bannerTiming.remaining(SystemClock.uptimeMillis()));
    assertFalse(a.announced); idle(2000); assertTrue(visible());
  }
  @Test public void repeatedManualInfoReplacesManualDeadline() {
    key(KeyEvent.KEYCODE_INFO); idle(2000); key(KeyEvent.KEYCODE_INFO);
    frames(); idle(3999); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void resetRetuneIgnoresOldHideAndGetsFreshFrameDeadline() {
    frames(); idle(1000); a.resetBannerTiming(); a.hasDisplayedFrame=false;
    a.pendingTune=true; a.showInfo(); a.hide.run(); idle(1000); assertTrue(visible());
    a.pendingTune=false; frames(); idle(1535); assertTrue(visible()); idle(1); assertFalse(visible());
  }
  @Test public void blockingErrorCancelsTuneAndManualAndRejectsLateStart() {
    frames(); idle(100); key(KeyEvent.KEYCODE_INFO);
    a.setStatus("Error: blocked",true); frames(); a.hide.run();
    idle(5000); assertTrue(visible()); assertTrue(a.error);
    assertEquals(-1,a.bannerTiming.remaining(SystemClock.uptimeMillis()));
  }
  @Test public void destroyedCannotHideOrScheduleFromLateStart() {
    frames(); a.resetBannerTiming(); a.destroyed=true; frames();
    a.hide.run(); idle(2000); assertTrue(visible());
  }
}
