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
public class MediaBatchMusicTest {
 @Test public void originalChannelMetadataMissingFieldsAndLifecycle(){
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();FrameLayout root=new FrameLayout(a);
  MusicChannel m=new MusicChannel(a,root);m.update(" Track "," Artist "," Album ","");
  assertEquals("Track",m.title.getText().toString());assertEquals("Artist",m.artist.getText().toString());assertEquals("Album",m.album.getText().toString());
  m.update(null,null,null,null);assertEquals("Unknown track",m.title.getText().toString());assertEquals(View.GONE,m.artist.getVisibility());assertEquals(View.GONE,m.album.getVisibility());
  m.close();assertTrue(m.io.isShutdown());assertNull(m.bitmap);assertTrue(m.closed);
 }
 @Test public void artNeverFetchesRemoteOrUnknownSchemes()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  assertNull(MusicChannel.readArt(c,android.net.Uri.parse("https://example.invalid/art.png")));
  assertNull(MusicChannel.readArt(c,android.net.Uri.parse("data:image/png,untrusted")));
  assertNull(MusicChannel.readArt(c,android.net.Uri.parse("javascript:bad")));
 }
 @Test public void playlistAndAudiobooksKeepOnePlayerWithExplicitMusicFlag()throws Exception{
  java.util.List<String> us=java.util.Arrays.asList("file:///A.mp3","file:///B.mp3");
  java.util.List<String> ts=java.util.Arrays.asList("A","B");
  Context c=RuntimeEnvironment.getApplication();
  Intent[] ready=new Intent[2];Throwable[] error=new Throwable[1];
  Thread worker=new Thread(()->{try{ready[0]=MediaPage.playbackIntent(c,us,ts,1,true);ready[1]=MediaPage.playbackIntent(c,us,ts,0,false);}catch(Throwable e){error[0]=e;}});worker.start();worker.join(10000);assertFalse(worker.isAlive());if(error[0]!=null)throw new AssertionError(error[0]);
  Intent music=ready[0],book=ready[1];
  assertEquals(PlayerActivity.class.getName(),music.getComponent().getClassName());
  assertNull(music.getStringArrayExtra("uris"));assertNotNull(music.getStringExtra(PlayerPlaylist.REF));assertEquals("file:///B.mp3",PlayerPlaylist.selectedOnly(music).items[0].channel.url);
  assertTrue(music.getBooleanExtra("music",false));assertFalse(book.getBooleanExtra("music",true));
  assertEquals(1,music.getIntExtra("index",-1));assertEquals(0,book.getIntExtra("index",-1));
 }
}
