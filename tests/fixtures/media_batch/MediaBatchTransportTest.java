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
import org.robolectric.shadow.api.Shadow;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class MediaBatchTransportTest {
 static class FakeVlc implements PlayerTransport.Port {
  long time=20000,length=60000;boolean playing=true,seekable=true;int toggles,stops,prev,next,seeks;
  public long position(){return time;}public long duration(){return length;}public boolean playing(){return playing;}public boolean seekable(){return seekable;}
  public void seek(long p){time=p;seeks++;}public void toggle(){playing=!playing;toggles++;}public void stop(){stops++;}public void previous(){prev++;}public void next(){next++;}
 }
 @Test public void actualPositionButtonsAndBounds(){
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();FrameLayout root=new FrameLayout(a);FakeVlc f=new FakeVlc();
  PlayerTransport t=new PlayerTransport(a,root,f);t.show();
  assertEquals("0:20 / 1:00",t.position.getText().toString());
  t.skip(-999999);assertEquals(0,f.time);t.skip(999999);assertEquals(60000,f.time);
  t.commit(500);assertEquals(30000,f.time);t.play.performClick();assertEquals(1,f.toggles);assertEquals("Play",t.play.getText().toString());
  LinearLayout row=(LinearLayout)t.play.getParent();
  row.getChildAt(0).performClick();row.getChildAt(4).performClick();row.getChildAt(5).performClick();
  assertEquals(1,f.prev);assertEquals(1,f.next);assertEquals(1,f.stops);
  f.seekable=false;int count=f.seeks;t.skip(10000);t.commit(900);assertEquals(count,f.seeks);t.refresh();assertFalse(t.seek.isEnabled());
  f.length=-1;t.refresh();assertTrue(t.position.getText().toString().endsWith("Unknown duration"));t.detach(root);assertEquals(0,root.getChildCount());
 }
 @Test public void timeFormattingAndFocusControls(){
  assertEquals("0:00",PlayerTransport.time(-1));assertEquals("1:01:01",PlayerTransport.time(3661000));
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();FrameLayout root=new FrameLayout(a);
  PlayerTransport t=new PlayerTransport(a,root,new FakeVlc());t.show();
  LinearLayout row=(LinearLayout)t.play.getParent();
  for(int i=0;i<row.getChildCount();i++)assertTrue(row.getChildAt(i).isFocusable());
 }
 public static class NoVlcPlayer extends PlayerActivity {
  @Override void initVlc(){} @Override void hardExit(){}
 }
 @Test public void transportIsNonliveOnlyAndDownEntersControls(){
  Context app=RuntimeEnvironment.getApplication();
  Intent live=new Intent(app,NoVlcPlayer.class).putExtra("live",true).putExtra("uris",new String[]{"https://example.invalid/tv"}).putExtra("titles",new String[]{"TV"});
  org.robolectric.android.controller.ActivityController<NoVlcPlayer> lc=Robolectric.buildActivity(NoVlcPlayer.class,live).create();
  assertNull(lc.get().transport);PlayerActivity.current=null;lc.destroy();
  Intent vod=new Intent(app,NoVlcPlayer.class).putExtra("uris",new String[]{"file:///unused.mp4"}).putExtra("titles",new String[]{"Movie"});
  org.robolectric.android.controller.ActivityController<NoVlcPlayer> vc=Robolectric.buildActivity(NoVlcPlayer.class,vod).create();
  assertNotNull(vc.get().transport);
  assertTrue(vc.get().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
  PlayerActivity.current=null;vc.destroy();
 }
}
