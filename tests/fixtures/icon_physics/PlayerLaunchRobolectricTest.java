package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={24,28},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerLaunchRobolectricTest {
  public static class Fake extends PlayerActivity {
    boolean readOnMain;
    int exits,installations;
    final List<Integer> tunes=new ArrayList<Integer>();
    @Override void initVlc(){}
    @Override PlayerPlaylist.Data readPlaylist(Intent i)throws IOException{readOnMain=Looper.myLooper()==Looper.getMainLooper();return super.readPlaylist(i);}
    @Override void installPlaylist(PlayerPlaylist.Data d,Bundle b){installations++;super.installPlaylist(d,b);}
    @Override void nativeCommand(String key,Runnable command){}
    @Override void hardExit(){exits++;stopWorkers();h.removeCallbacksAndMessages(null);}
    @Override void tune(int i){previous=index;index=i;tunes.add(i);}
  }
  Application app;ActivityController<Fake> controller;Fake a;
  @Before public void setup(){app=RuntimeEnvironment.getApplication();}
  Intent launch(int count,int selected,boolean live,boolean music)throws Exception{
    return PlayerPlaylistRobolectricTest.io(()->{
      PlayerPlaylist.Item[] items=new PlayerPlaylist.Item[count];
      for(int n=0;n<count;n++){LiveData.Channel ch=new LiveData.Channel();ch.id="duplicate";ch.name="Channel "+n;ch.url="https://example.invalid/"+n;ch.number="N"+n;ch.userAgent="ua"+n;items[n]=new PlayerPlaylist.Item(ch,"Program "+n);}
      return PlayerPlaylist.write(app,new PlayerPlaylist.Data(items,selected,live,music));
    });
  }
  void waitRead()throws Exception{
    if(a.playlistThread!=null){a.playlistThread.join(15000);assertFalse(a.playlistThread.isAlive());}
    Shadows.shadowOf(Looper.getMainLooper()).idle();
  }
  Fake open(Intent i,Bundle saved)throws Exception{
    controller=Robolectric.buildActivity(Fake.class,i);a=controller.get();controller.create(saved);waitRead();return a;
  }
  @After public void close(){
    if(a!=null){a.hardExit();if(a.netMonitor!=null)a.netMonitor.dispose();if(a.cornerClock!=null)a.cornerClock.detach();if(a.musicChannel!=null)a.musicChannel.close();}
    if(controller!=null)controller.destroy();PlayerActivity.current=null;
  }
  @Test public void fullSnapshotLoadsOffMainAndPrevNextUseOriginalDuplicateIdOrder()throws Exception{
    open(launch(2500,1400,true,false),null);assertTrue(a.playlistReady);assertFalse(a.readOnMain);assertEquals(2500,a.uris.length);assertEquals(1400,a.index);
    assertEquals("ua1400",a.channels[a.index].userAgent);
    a.go(1);assertEquals(1401,a.index);a.go(-1);assertEquals(1400,a.index);assertEquals(1401,a.previous);
    assertEquals("https://example.invalid/1400",a.uris[a.index]);
  }
  @Test public void actualTenThousandActivitySavedStateIsSmallAndRestoresOnlyIndices()throws Exception{
    Intent i=launch(10000,8800,true,false);open(i,null);a.index=8801;a.previous=8800;
    Bundle saved=new Bundle();controller.saveInstanceState(saved);Parcel p=Parcel.obtain();saved.writeToParcel(p,0);assertTrue("Actual Activity state bytes "+p.dataSize(),p.dataSize()<32768);p.recycle();
    assertFalse(saved.containsKey("uris"));assertFalse(saved.containsKey("channel_ids"));assertEquals(8801,saved.getInt("channel_index"));
    assertTrue(i.getExtras().size()<=6);
  }
  @Test public void savedIndexIsValidatedAgainstSameImmutableSnapshot()throws Exception{
    Bundle saved=new Bundle();saved.putInt("channel_index",2);saved.putInt("previous_index",1);open(launch(4,0,true,false),saved);assertEquals(2,a.index);assertEquals(1,a.previous);
  }
  @Test public void missingSnapshotShowsRetryAndExplicitSelectedOnlyChoice()throws Exception{
    Intent i=launch(20,12,true,false);File file=new File(new File(app.getFilesDir(),"player_playlists"),i.getStringExtra(PlayerPlaylist.REF)+".snap");assertTrue(file.delete());
    open(i,null);assertFalse(a.playlistReady);assertTrue(text(a.getWindow().getDecorView()).contains("Playlist snapshot is missing"));
    Button fallback=find(a.getWindow().getDecorView(),"Play selected item only");assertNotNull(fallback);fallback.performClick();
    assertTrue(a.playlistReady);assertEquals(1,a.uris.length);assertEquals("https://example.invalid/12",a.uris[0]);assertEquals("ua12",a.channels[0].userAgent);
    PlayerPlaylist.cancel(app,i);
  }
  @Test public void retryAfterRestoringSnapshotDoesNotRequireActivityRecreation()throws Exception{
    Intent i=launch(3,2,true,false);File f=new File(new File(app.getFilesDir(),"player_playlists"),i.getStringExtra(PlayerPlaylist.REF)+".snap");
    byte[] bytes=java.nio.file.Files.readAllBytes(f.toPath());f.delete();open(i,null);assertFalse(a.playlistReady);
    java.nio.file.Files.write(f.toPath(),bytes);find(a.getWindow().getDecorView(),"Retry").performClick();waitRead();assertTrue(a.playlistReady);assertEquals(2,a.index);assertEquals(3,a.uris.length);
  }
  @Test public void newestSingleTopHandoffReusesNativeOwnerAndSupportsModeChanges()throws Exception{
    open(launch(3,2,true,false),null);Object worker=a.nativeWorker;
    controller.newIntent(launch(2,1,false,true));waitRead();assertTrue(a.playlistReady);assertEquals(1,a.index);assertFalse(a.live);assertTrue(a.music);
    assertNotNull(a.musicChannel);assertNull(a.cover);assertSame(worker,a.nativeWorker);assertEquals(0,a.exits);
    controller.newIntent(launch(5,4,true,false));waitRead();assertTrue(a.live);assertFalse(a.music);assertNotNull(a.cover);assertNull(a.musicChannel);assertEquals(4,a.index);assertEquals(3,a.installations);
  }
  @Test public void staleReadCannotReplaceANewerSingleTopLaunch()throws Exception{
    Intent first=launch(2000,100,true,false),last=launch(3,2,true,false);
    controller=Robolectric.buildActivity(Fake.class,first);a=controller.get();controller.create();Thread old=a.playlistThread;
    controller.newIntent(last);waitRead();old.join(15000);Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals(3,a.uris.length);assertEquals(2,a.index);assertEquals(1,a.installations);
  }
  @Test public void legacyNewIntentInvalidatesOlderInFlightSnapshot()throws Exception{
    Intent old=launch(500,7,true,false);controller=Robolectric.buildActivity(Fake.class,old);a=controller.get();
    controller.create();a.playlistThread.join(15000);assertFalse(a.playlistThread.isAlive());
    controller.newIntent(new Intent().putExtra("uris",new String[]{"file:///new.mp4"}));assertEquals("file:///new.mp4",a.uris[0]);
    Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("file:///new.mp4",a.uris[0]);assertFalse(a.live);PlayerPlaylist.cancel(app,old);
  }
  @Test public void externalMediaUriAndTvDeepLinkReadOnWorkerNotMain()throws Exception{
    open(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.invalid/movie.mp4")),null);
    assertFalse(a.readOnMain);assertEquals(1,a.uris.length);assertFalse(a.live);
    LiveData.Channel c=new LiveData.Channel();c.id="tv-fixture";c.url="https://example.invalid/tv";c.name="TV";c.userAgent="cold-agent";LiveData.channels.clear();LiveData.channels.add(c);
    controller.newIntent(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("kitsunebi://live/tv-fixture")));waitRead();
    assertTrue(a.live);assertEquals("cold-agent",a.channels[0].userAgent);assertFalse(a.readOnMain);
  }
  @Test public void oversizedLegacyArrayCannotReintroduceCatalogTransport()throws Exception{
    open(new Intent().putExtra("uris",new String[2500]),null);assertFalse(a.playlistReady);assertTrue(text(a.getWindow().getDecorView()).contains("Legacy playlist too large"));
  }
  @Test public void backDuringSnapshotReadKeepsExistingHardExitContract()throws Exception{
    Intent i=launch(500,0,true,false);controller=Robolectric.buildActivity(Fake.class,i);a=controller.get();controller.create();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));assertEquals(1,a.exits);waitRead();assertEquals(0,a.installations);
    PlayerPlaylist.cancel(app,i);
  }
  String text(View v){String s=v instanceof TextView?((TextView)v).getText().toString():"";if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)s+=" "+text(((ViewGroup)v).getChildAt(i));return s;}
  Button find(View v,String label){if(v instanceof Button&&label.equals(((Button)v).getText().toString()))return(Button)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){Button b=find(((ViewGroup)v).getChildAt(i),label);if(b!=null)return b;}return null;}
}
