package com.android.cts.kitsunebihome;

import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.videolan.libvlc.MediaPlayer;
import sun.misc.Unsafe;
import static org.junit.Assert.*;

/** Fake JNI boundary, real Activity Handler/watchdog/overlay/generation/mailboxes. No native library. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerRestartRobolectricTest {
  public static class Fake extends PlayerActivity {
    final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    volatile long ownerId; volatile boolean sameOwner = true;
    volatile int restarts; volatile boolean channelOnMain = true; boolean block = true; int exits, snapshots;
    volatile boolean onMain;
    boolean exerciseInit, callbackRegistered, retainedOutput;
    final CountDownLatch initEntered = new CountDownLatch(1), initRelease = new CountDownLatch(1);
    @Override void initVlc() { if (exerciseInit) super.initVlc(); }
    @Override MediaPlayer createNativePlayer(java.util.ArrayList<String> options) {
      initEntered.countDown();
      while (initRelease.getCount() != 0) try { initRelease.await(); } catch (InterruptedException ignored) { }
      try { return withoutConstructor(MediaPlayer.class); } catch (Exception e) { throw new RuntimeException(e); }
    }
    @Override void registerPlayerCallback(MediaPlayer created) {
      assertNull("callback must be installed before publication", mp);
      assertSame(Looper.getMainLooper(), Looper.myLooper()); callbackRegistered = true;
    }
    @Override void attachOutput() {
      if (retainedOutput) { super.attachOutput(); return; }
      if (exerciseInit) { assertTrue(callbackRegistered); assertNotNull(mp); onSurfacesCreated(null); }
    }
    @Override void requestSnapshot() { snapshots++; }
    @Override void restartNative(int token, int target, boolean sw, boolean live,
        PlaybackRequest request, boolean ccOff, int cache) {
      if (ownerId != 0 && ownerId != Thread.currentThread().getId()) sameOwner = false;
      ownerId = Thread.currentThread().getId();
      onMain = Looper.myLooper() == Looper.getMainLooper(); restarts++; entered.countDown();
      // Models a permanently stuck native call that ignores interruption until test cleanup.
      while (block && release.getCount() != 0) try { release.await(); } catch (InterruptedException ignored) { }
    }
    @Override void nativeCommand(String key, Runnable command) { /* transport JNI is inert in fake */ }
    @Override void rememberChannel(int token, int target) {
      channelOnMain = Looper.myLooper() == Looper.getMainLooper(); super.rememberChannel(token, target);
    }
    @Override void hardExit() { exits++; stopWorkers(); h.removeCallbacksAndMessages(null); }
  }
  ActivityController<Fake> controller; Fake p;
  static <T> T withoutConstructor(Class<T> type) throws Exception {
    Field f = Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true);
    return type.cast(((Unsafe) f.get(null)).allocateInstance(type));
  }
  Fake player() throws Exception {
    Intent i = new Intent().putExtra("uris", new String[]{"http://example.invalid/1", "http://example.invalid/2"})
        .putExtra("titles", new String[]{"One", "Two"}).putExtra("live", true);
    controller = Robolectric.buildActivity(Fake.class, i).create(); p = controller.get();
    p.channels = new LiveData.Channel[2];
    for (int x = 0; x < 2; x++) { LiveData.Channel c = new LiveData.Channel(); c.id = "ch" + x; c.url = "http://example.invalid/" + x; c.name = "Channel " + x; p.channels[x] = c; }
    p.netMonitor.start();
    p.mp = withoutConstructor(MediaPlayer.class); p.ready = p.active = true; p.netDown = false;
    return p;
  }
  void idle(long millis) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis)); }
  void drained(PlayerWorker w) throws Exception {
    CountDownLatch done = new CountDownLatch(1); assertTrue(w.submit("test-fence", done::countDown));
    assertTrue("worker did not drain", done.await(5, TimeUnit.SECONDS)); idle(0);
  }
  MediaPlayer.Event playing() throws Exception {
    Constructor<MediaPlayer.Event> c = MediaPlayer.Event.class.getDeclaredConstructor(int.class);
    c.setAccessible(true); return c.newInstance(MediaPlayer.Event.Playing);
  }
  @After public void cleanup() {
    if (p != null) { p.initRelease.countDown(); p.release.countDown(); p.hardExit(); if (p.netMonitor != null) p.netMonitor.dispose(); }
    if (controller != null) controller.destroy();
    PlayerActivity.current = null;
  }
  @Test public void onStartRacingInitializationCannotObservePlayerBeforeCallback() throws Exception {
    player(); p.mp = null; p.ready = false; p.active = false; p.block = false; p.exerciseInit = true;
    p.initVlc(); assertTrue(p.initEntered.await(5, TimeUnit.SECONDS));
    p.onStart(); assertNull(p.mp); assertFalse(p.callbackRegistered);
    p.initRelease.countDown();
    CountDownLatch returned = new CountDownLatch(1); p.nativeWorker.submit("fence", returned::countDown);
    assertTrue(returned.await(5, TimeUnit.SECONDS)); assertNull(p.mp);
    idle(0); drained(p.nativeWorker); assertTrue(p.callbackRegistered); assertEquals(1, p.restarts);
  }
  @Test public void stopResumeRetainsQueuedInitializationRatherThanLeavingInitializingLatched() throws Exception {
    player(); p.mp = null; p.ready = false; p.block = false; p.exerciseInit = true;
    CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    p.nativeWorker.submit("before-init", () -> {
      entered.countDown(); try { release.await(); } catch (InterruptedException ignored) { }
    });
    try {
      assertTrue(entered.await(5, TimeUnit.SECONDS)); p.initVlc();
      PlayerActivity.current = null; p.onStop(); p.onStart();
      release.countDown(); assertTrue(p.initEntered.await(5, TimeUnit.SECONDS));
      p.initRelease.countDown(); drained(p.nativeWorker); drained(p.nativeWorker);
      assertEquals(1, p.restarts); assertFalse(p.initializing);
    } finally { release.countDown(); }
  }
  @Test public void onePlayAfterInitFailureAutomaticallyTunesWhenInitCompletes() throws Exception {
    player(); p.mp = null; p.ready = false; p.error = true; p.retrying = false; p.block = false; p.exerciseInit = true;
    assertTrue(p.retryFailed()); assertFalse(p.error); assertTrue(p.pendingTune);
    assertTrue(p.initEntered.await(5, TimeUnit.SECONDS));
    p.initRelease.countDown(); drained(p.nativeWorker); drained(p.nativeWorker);
    assertEquals(1, p.restarts); assertFalse(p.pendingTune); assertFalse(p.error);
  }
  public static class SurfacePlayer extends MediaPlayer {
    SurfacePlayer() { super((org.videolan.libvlc.LibVLC) null); }
    org.videolan.libvlc.interfaces.IVLCVout vout;
    @Override public org.videolan.libvlc.interfaces.IVLCVout getVLCVout() { return vout; }
  }
  @Test public void retainedAttachedSurfaceAfterStopResumesPendingRestartWithoutNewSurfaceCallback() throws Exception {
    player(); p.block = false; p.retainedOutput = true; p.surfacesAvailable = true;
    SurfacePlayer surfacePlayer = withoutConstructor(SurfacePlayer.class);
    surfacePlayer.vout = (org.videolan.libvlc.interfaces.IVLCVout) java.lang.reflect.Proxy.newProxyInstance(
        getClass().getClassLoader(), new Class[]{org.videolan.libvlc.interfaces.IVLCVout.class},
        (proxy, method, args) -> method.getName().equals("areViewsAttached") ? Boolean.TRUE : null);
    p.mp = surfacePlayer; PlayerActivity.current = null; p.onStop();
    assertFalse(p.ready); p.onStart(); drained(p.nativeWorker);
    assertTrue(p.ready); assertEquals(1, p.restarts);
  }
  @Test public void rapidToggleAndSeeksUseLatestIntentNotStaleSnapshot() throws Exception {
    player(); p.pendingTune = false; p.nativeState.playing = true;
    p.toggle(); assertTrue(p.userPaused); p.toggle(); assertFalse(p.userPaused);
    p.nativeState.playing = false; p.toggle(); assertTrue(p.userPaused); p.toggle(); assertFalse(p.userPaused);
    p.nativeState.time = 10000; p.nativeState.length = 100000;
    p.seekBy(10000); p.seekBy(10000); assertEquals(30000, p.pendingSeek);
    PlayerSnapshot stale = new PlayerSnapshot(); stale.time = 10000; stale.length = 100000;
    p.applySnapshot(p.generation, stale); p.seekBy(10000); assertEquals(40000, p.pendingSeek);
    PlayerSnapshot actual = new PlayerSnapshot(); actual.time = 40000; actual.length = 100000;
    p.applySnapshot(p.generation, actual); assertEquals(-1, p.pendingSeek);
    p.seekBy(10000); assertEquals(50000, p.pendingSeek);
  }
  @Test public void permanentlyBlockedOwnerShowsCardExactlyAt15sAndRetriesCannotEscapeJni() throws Exception {
    player().startMedia(); assertTrue(p.entered.await(5, TimeUnit.SECONDS)); assertFalse(p.onMain);
    // Draw and main Handler timer remain runnable while the only native owner is latched.
    AtomicBoolean mainRan = new AtomicBoolean(); p.h.post(() -> mainRan.set(true));
    p.root.measure(View.MeasureSpec.makeMeasureSpec(1280, 1073741824), View.MeasureSpec.makeMeasureSpec(720, 1073741824));
    p.root.layout(0, 0, 1280, 720); idle(14999);
    assertTrue(mainRan.get()); assertFalse(p.restartTimedOut);
    idle(1); assertTrue(p.restartTimedOut); assertEquals(NetworkLossPolicy.TIMEOUT_MSG, p.netOverlay.getView().getContentDescription());
    assertEquals(View.VISIBLE, p.netOverlay.getView().getVisibility());
    for (int n = 0; n < 1000; n++) {
      assertTrue(p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)));
    }
    idle(60000);
    assertEquals("card stays, retry is NOT usable until stuck JNI returns", NetworkLossPolicy.TIMEOUT_MSG, p.netOverlay.getView().getContentDescription());
    assertEquals(1, p.restarts); assertTrue(p.nativeWorker.queued() <= 1);
    assertTrue(p.nativeWorker.alive()); assertTrue(p.retryWhenIdle);
    p.onBackPressed(); assertEquals(1, p.exits); assertTrue(p.destroyed);
    assertEquals(0, p.nativeWorker.queued());
  }
  @Test public void successfulNativeReturnWithoutPlaybackStillTimesOut() throws Exception {
    player(); p.block = false; p.startMedia(); drained(p.nativeWorker);
    assertFalse(p.pendingTune); assertFalse(p.restartTimedOut);
    idle(14999); assertFalse(p.restartTimedOut);
    idle(1); assertTrue(p.restartTimedOut); assertEquals(NetworkLossPolicy.TIMEOUT_MSG, p.netOverlay.getView().getContentDescription());
  }
  @Test public void actualPlayingEvidenceDisarmsDeadline() throws Exception {
    player(); p.block = false; p.startMedia(); drained(p.nativeWorker);
    p.postPlayerEvent(p.generation, playing()); idle(0); idle(15000);
    assertFalse(p.restartTimedOut); assertTrue(p.playingSeen);
  }
  @Test public void stalePlayingAndCompletionAfterChannelChangeCannotApply() throws Exception {
    player().startMedia(); assertTrue(p.entered.await(5, TimeUnit.SECONDS)); int old = p.generation;
    p.tune(1); int next = p.generation; assertNotEquals(old, next);
    p.postPlayerEvent(old, playing()); idle(0);
    assertFalse(p.playingSeen); assertTrue(p.pendingTune);
    p.release.countDown(); drained(p.nativeWorker);
    assertEquals(2, p.restarts); assertEquals(next, p.generation); assertFalse(p.playingSeen);
    idle(15000); assertTrue(p.restartTimedOut);
  }
  @Test public void homeStopDestroyAndStaleEventsDoNotWaitForNativeOwner() throws Exception {
    player().startMedia(); assertTrue(p.entered.await(5, TimeUnit.SECONDS)); int token = p.generation;
    p.onUserLeaveHint(); assertTrue(p.destroyed); assertEquals(1, p.exits);
    p.postPlayerEvent(token, playing()); idle(0); assertFalse(p.playingSeen);
    p.onStop(); p.onDestroy(); idle(60000); assertFalse(p.restartTimedOut); assertEquals(1, p.restarts);
  }
  @Test public void sessionAndChannelWorkCompleteWhileNativeOwnerRemainsBlocked() throws Exception {
    player().startMedia(); assertTrue(p.entered.await(5, TimeUnit.SECONDS));
    AtomicBoolean diskOnMain = new AtomicBoolean(true); CountDownLatch disk = new CountDownLatch(1);
    p.channelWorker.submit("test-io", () -> {
      diskOnMain.set(Looper.myLooper() == Looper.getMainLooper());
      LiveData.rememberTuned(p.getApplicationContext(), p.channels, 0);
      assertEquals("ch0", LiveData.lastTuned(p.getApplicationContext())); disk.countDown();
    });
    assertTrue(disk.await(5, TimeUnit.SECONDS)); assertFalse(diskOnMain.get());
    p.nowPlaying.update(true, "Test", "Artist", "Album", 1); drained(p.nowPlaying.worker);
    assertEquals("Test", p.nowPlaying.lastTitle); assertTrue(p.nativeWorker.busy()); assertEquals(1, p.restarts);
  }
  @Test public void retryAfterOwnerReturnsUsesSameThreadAndNewGeneration() throws Exception {
    player().startMedia(); assertTrue(p.entered.await(5, TimeUnit.SECONDS)); int old = p.generation;
    idle(15000); p.retryNetwork(); assertTrue(p.retryWhenIdle);
    p.release.countDown(); drained(p.nativeWorker); idle(1500); drained(p.nativeWorker);
    assertEquals(2, p.restarts); assertTrue(p.sameOwner); assertTrue(p.generation > old);
    assertFalse(p.restartTimedOut); assertFalse(p.netDown);
    p.postPlayerEvent(p.generation, playing()); idle(0); idle(15000); assertFalse(p.restartTimedOut);
  }
  @Test public void detachedFrameOrAdvancingTimeEvidenceDisarmsButStaleSnapshotDoesNot() throws Exception {
    player(); p.block = false; p.startMedia(); drained(p.nativeWorker); int token = p.generation;
    PlayerSnapshot stale = new PlayerSnapshot(); stale.displayed = true;
    p.applySnapshot(token - 1, stale); idle(14999); assertFalse(p.restartTimedOut);
    PlayerSnapshot frame = new PlayerSnapshot(); frame.displayed = true;
    p.applySnapshot(token, frame); idle(1); assertFalse(p.restartTimedOut);
    p.startMedia(); drained(p.nativeWorker); token = p.generation;
    PlayerSnapshot first = new PlayerSnapshot(); first.time = 100; p.applySnapshot(token, first);
    idle(14999); assertFalse(p.restartTimedOut);
    PlayerSnapshot advancing = new PlayerSnapshot(); advancing.time = 200; p.applySnapshot(token, advancing);
    idle(1); assertFalse(p.restartTimedOut);
  }
  @Test public void productionChannelAndSessionPathsRejectMainAndRunOnSeparateWorkers() throws Exception {
    player(); p.block = false; p.startMedia(); drained(p.nativeWorker); drained(p.channelWorker);
    assertFalse(p.channelOnMain); assertEquals("ch0", LiveData.lastTuned(p.getApplicationContext()));
    try { p.rememberChannel(p.generation, 0); fail("disk operation allowed on main"); }
    catch (IllegalStateException expected) { }
    try { p.nowPlaying.updateOnWorker(true, "Bad", "", "", 0); fail("binder operation allowed on main"); }
    catch (IllegalStateException expected) { }
    p.nowPlaying.update(true, "Good", "", "", 0); drained(p.nowPlaying.worker);
    assertEquals("Good", p.nowPlaying.lastTitle);
  }
  @Test public void explicitStopDropsCompletionAndWorkerClosesWithoutWaiting() throws Exception {
    player().startMedia(); assertTrue(p.entered.await(5, TimeUnit.SECONDS)); int token = p.generation;
    PlayerActivity.current = null; p.onStop();
    p.postPlayerEvent(token, playing()); p.release.countDown(); drained(p.nativeWorker);
    assertFalse(p.playingSeen); assertFalse(p.active); assertTrue(p.pendingTune);
    idle(60000); assertFalse(p.restartTimedOut);
  }
  @Test public void workerHasBoundedMailboxSingleThreadAndNoReplacementOnClose() throws Exception {
    PlayerWorker w = new PlayerWorker("test-native-owner"); CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    try {
      w.submit("stuck", () -> { entered.countDown(); while (release.getCount() > 0) try { release.await(); } catch (InterruptedException ignored) { } });
      assertTrue(entered.await(5, TimeUnit.SECONDS));
      for (int n = 0; n < 10000; n++) assertTrue(w.submit("retry", () -> { }));
      assertEquals(1, w.queued());
      for (int n = 0; n < 30; n++) w.submit("key" + n, () -> { });
      assertEquals(8, w.queued()); w.close(); assertEquals(0, w.queued());
      assertFalse(w.submit("retry", () -> { }));
      assertTrue("JNI ignoring interrupt remains one daemon until process exit, NOT magically cancelled", w.alive());
    } finally { release.countDown(); w.close(); }
    Field f = PlayerWorker.class.getDeclaredField("thread"); f.setAccessible(true);
    Thread owner = (Thread) f.get(w); assertTrue(owner.isDaemon()); owner.join(5000);
    assertFalse("owner must terminate once JNI returns", owner.isAlive());
  }
}
