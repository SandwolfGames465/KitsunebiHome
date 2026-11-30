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
public class MediaBatchNowPlayingTest {
 Context app; NowPlaying n;TextView bar;NowPlayingProvider provider;
 @Before public void before(){
  app=RuntimeEnvironment.getApplication();
  android.content.pm.ProviderInfo info=new android.content.pm.ProviderInfo();info.authority=app.getPackageName()+".nowplaying";
  provider=new NowPlayingProvider();provider.attachInfo(app,info);
  org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(info.authority,provider);
  android.provider.Settings.Secure.putString(app.getContentResolver(),"enabled_notification_listeners","");
  n=new NowPlaying(app);bar=new TextView(app);bar.setText("Search Device, Web...");n.bind(bar);
 }
 @After public void after(){n.stop();}
 android.media.session.MediaController controller(String pkg,String title,int state){
  android.media.session.MediaSession s=new android.media.session.MediaSession(app,pkg);
  android.media.session.MediaController c=new android.media.session.MediaController(app,s.getSessionToken());
  org.robolectric.shadows.ShadowMediaController sh=Shadow.extract(c);sh.setPackageName(pkg);
  sh.setMetadata(new android.media.MediaMetadata.Builder().putString(android.media.MediaMetadata.METADATA_KEY_TITLE,title).putString(android.media.MediaMetadata.METADATA_KEY_ARTIST,"Artist").build());
  sh.setPlaybackState(new android.media.session.PlaybackState.Builder().setState(state,1200,1).build());return c;
 }
 @Test public void cleanFormatAndMissingFields(){
  assertEquals("Now Playing: Song by Artist from the album Album",NowPlaying.format(" Song ","Artist","Album"));
  assertEquals("Now Playing: Song",NowPlaying.format("Song",null,""));assertEquals("",NowPlaying.format(null,"Artist","Album"));
  assertEquals("Now Playing: A B",NowPlaying.format("A\nB",null,null));
 }
 @Test public void ownSessionWorksWithoutNotificationGrantAndRestoresOnPause(){
  n.start();android.media.session.MediaController c=controller(app.getPackageName(),"Own song",android.media.session.PlaybackState.STATE_PLAYING);
  n.own=n.new Watch(c);n.render();assertEquals("Now Playing: Own song by Artist",bar.getText().toString());assertTrue(bar.isSelected());
  org.robolectric.shadows.ShadowMediaController sh=Shadow.extract(c);
  sh.executeOnPlaybackStateChanged(new android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PAUSED,0,0).build());
  org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
  assertEquals("Search Device, Web...",bar.getText().toString());assertFalse(bar.isSelected());
  n.stop();assertTrue(sh.getCallbacks().isEmpty());
 }
 @Test public void externalSessionsRequireGrantAndRevocationClearsCallbacks(){
  android.media.session.MediaController c=controller("test.music","External",android.media.session.PlaybackState.STATE_PLAYING);
  org.robolectric.shadows.ShadowMediaSessionManager manager=Shadow.extract(n.manager);manager.addController(c);
  org.robolectric.shadows.ShadowMediaController sh=Shadow.extract(c);n.start();
  assertEquals("Search Device, Web...",bar.getText().toString());assertTrue(sh.getCallbacks().isEmpty());
  android.provider.Settings.Secure.putString(app.getContentResolver(),"enabled_notification_listeners",n.listener.flattenToString());n.refreshAccess();
  assertEquals("Now Playing: External by Artist",bar.getText().toString());assertFalse(sh.getCallbacks().isEmpty());
  android.provider.Settings.Secure.putString(app.getContentResolver(),"enabled_notification_listeners","");n.refreshAccess();
  assertEquals("Search Device, Web...",bar.getText().toString());assertTrue(sh.getCallbacks().isEmpty());assertFalse(n.registered);
 }
 @Test public void privatePublisherDoesNotClearNewerPlayerToken(){
  PlayerNowPlaying a=new PlayerNowPlaying(app);a.update(true,"One","A","B",0);
  assertEquals(android.media.session.PlaybackState.STATE_PLAYING,a.lastState);
  assertEquals("One",a.lastTitle);assertEquals(a.session.getSessionToken(),provider.token);
  PlayerNowPlaying b=new PlayerNowPlaying(app);a.close();assertEquals(b.session.getSessionToken(),provider.token);
  b.update(false,"Two",null,null,0);assertEquals(android.media.session.PlaybackState.STATE_PAUSED,b.lastState);
  b.close();assertNull(provider.token);
 }
 @Test public void rebindNeverChangesExternalWidget(){
  TextView external=new TextView(app);external.setText("External widget");
  n.start();n.own=n.new Watch(controller(app.getPackageName(),"Song",android.media.session.PlaybackState.STATE_PLAYING));n.render();
  TextView replacement=new TextView(app);replacement.setText("New Search");n.bind(replacement);
  assertEquals("Search Device, Web...",bar.getText().toString());assertEquals("Now Playing: Song by Artist",replacement.getText().toString());assertEquals("External widget",external.getText().toString());
  n.stop();assertEquals("New Search",replacement.getText().toString());
 }
}
