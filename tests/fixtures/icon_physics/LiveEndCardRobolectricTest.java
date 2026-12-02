package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.Intent;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.videolan.libvlc.MediaPlayer;

/** Production failure policy, retryFailed and Activity key dispatch. Native playback is NOT run.
 * Only the tune boundary is replaced to count retunes without contacting a stream or JNI.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveEndCardRobolectricTest {
  public static class TestPlayer extends PlayerActivity {
    int tunes;
    @Override void initVlc() {}
    @Override void tune(int i) { tunes++;index=i;error=false;pendingTune=true; }
  }
  TestPlayer a;ActivityController<TestPlayer> controller;
  static final String EXACT="The server side connection stalled. Press OK or Play to retry.\nYour satellite TV provider may be having technical difficulties.";
  @Before public void boot() throws Exception {
    Application app=RuntimeEnvironment.getApplication();
    Intent intent=new Intent(app,TestPlayer.class).putExtra("live",true).putExtra("uris",new String[]{"https://example.invalid/a"}).putExtra("titles",new String[]{"A"});
    controller=Robolectric.buildActivity(TestPlayer.class,intent).create();a=controller.get();a.active=true;a.pendingTune=false;
    // Allocate a never-initialized Java wrapper only to pass retryFailed's non-null gate.
    // isReleased is true; no libVLC constructor/native state/getRate is invoked.
    java.lang.reflect.Field uf=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");uf.setAccessible(true);
    a.mp=(MediaPlayer)((sun.misc.Unsafe)uf.get(null)).allocateInstance(MediaPlayer.class);
  }
  @After public void close(){a.mp=null;PlayerActivity.current=null;controller.destroy();}
  void failed(){MediaPlayer port=a.mp;a.mp=null;a.error=false;a.pendingTune=false;a.failures.played();a.liveEvent(LiveFailurePolicy.END_REACHED,"Stream ended");a.mp=port;}
  @Test public void exactTwoLineFailureCardSurvivesDebugFormatting(){
    failed();assertTrue(a.error);assertEquals(EXACT,a.playbackStatus);
    assertEquals(1,a.playbackStatus.chars().filter(ch->ch=='\n').count());
    assertEquals(EXACT,DebugOverlay.status(false,true,a.playbackStatus,""));
    assertEquals(EXACT,DebugOverlay.status(true,true,a.playbackStatus,""));
    assertEquals(EXACT,a.banner.status.getText().toString());
  }
  @Test public void realKeyDispatchRetunesOnceOnDownNotRepeatOrUp(){
    int[] keys={KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER,KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_MEDIA_PLAY,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE};
    long time=10000;
    for(int key:keys){failed();int before=a.tunes;
      a.dispatchKeyEvent(new KeyEvent(time,time,KeyEvent.ACTION_DOWN,key,0));assertEquals(before+1,a.tunes);
      a.dispatchKeyEvent(new KeyEvent(time,time+100,KeyEvent.ACTION_DOWN,key,1));assertEquals(before+1,a.tunes);
      a.dispatchKeyEvent(new KeyEvent(time,time+200,KeyEvent.ACTION_UP,key,0));assertEquals(before+1,a.tunes);time+=500;
    }
  }
  @Test public void noFirstFrameAndNonLiveEndsKeepTheirExistingBehavior(){
    a.mp=null;a.liveEvent(LiveFailurePolicy.END_REACHED,"before first frame");assertEquals(LiveFailurePolicy.ACQUIRE_ERROR,a.playbackStatus);
    a.error=false;a.pendingTune=false;a.live=false;a.playbackStatus="Existing VOD status";a.failures.played();
    a.liveEvent(LiveFailurePolicy.END_REACHED,"VOD");assertEquals("Existing VOD status",a.playbackStatus);assertFalse(a.error);
    assertTrue(DebugOverlay.status(false,true,PlayerRetry.CARD_MESSAGE,"").startsWith("Your subscription card"));
  }
}
