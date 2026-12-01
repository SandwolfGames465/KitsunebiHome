package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Real guide build/sort/publication, without launcher bootstrap, playback or network. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class GuideHealthActivityRobolectricTest {
  public static class Host extends MainActivity {
    @Override public void onCreate(Bundle b) {}
    @Override protected void onDestroy() {}
  }
  Host a;ActivityController<Host> controller;PageRecord rec;
  ChannelHealthProvider previous;
  final Map<String,Integer> kinds=new HashMap<String,Integer>();
  final List<LiveData.Channel> channels=new ArrayList<LiveData.Channel>();
  volatile int reads,uiReads;
  @Before public void before() {
    controller=Robolectric.buildActivity(Host.class).create();a=controller.get();
    a.sp=a.getSharedPreferences("k",0);a.sp.edit().clear().putBoolean("hideOffAir",true).commit();
    rec=new PageRecord("livetv",1);a.page=rec;
    LiveGuide.filter="all";LiveData.channels.clear();LiveData.progs.clear();LiveData.ready=true;LiveData.loading=false;
    for(int n=0;n<64;n++){
      LiveData.Channel ch=new LiveData.Channel();ch.id="guide-health-"+n;ch.name="Station "+n;ch.number="N"+n;ch.url="https://example.invalid/"+n;
      channels.add(ch);kinds.put(ChannelHealth.identity(ch),n%3); // unknown, on, off
    }
    LiveData.channels.addAll(channels);
    previous=ChannelHealthProvider.local;
    ChannelHealthProvider.local=new ChannelHealthProvider(){
      @Override synchronized int onAirFor(Context c,String id,long now){reads++;if(Looper.myLooper()==Looper.getMainLooper())uiReads++;return kinds.get(id);}
    };
  }
  void sorted() throws Exception {
    LiveGuide.SORTER.submit(()->{}).get(10,TimeUnit.SECONDS);
    Shadows.shadowOf(Looper.getMainLooper()).idle();
  }
  @After public void after() throws Exception {
    rec.destroy(a);sorted();ChannelHealthProvider.local=previous;
    LiveData.channels.clear();LiveData.progs.clear();LiveData.ready=false;controller.destroy();
  }
  @Test public void actualBuildFiltersOnceOnWorkerAndKeepsFullPlayerPlaylist() throws Exception {
    rec.view=LiveGuide.build(a);sorted();
    assertNotNull(rec.guidePager);assertEquals(64,reads);assertEquals("no all-channel UI scan",0,uiReads);
    GuideRows model=rec.guidePager.content;assertEquals(43,model.channels.size());assertEquals(channels,model.full);
    int pos=0;for(int n=0;n<64;n++)if(n%3!=OnAirPolicy.OFF)assertSame(channels.get(n),model.channels.get(pos++));
    assertEquals("N63",model.channels.get(model.channels.size()-1).number);
  }
  @Test public void hideDisabledDoesNotReadHealthAndPreservesOrder() throws Exception {
    a.sp.edit().putBoolean("hideOffAir",false).commit();rec.view=LiveGuide.build(a);sorted();
    assertEquals(0,reads);assertEquals(channels,rec.guidePager.content.channels);
  }
  @Test public void destroyedPreviewCannotPublishWorkerResult() throws Exception {
    rec.view=LiveGuide.build(a);
    LiveGuide.SORTER.submit(()->{}).get(10,TimeUnit.SECONDS);
    rec.destroy(a);Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertNull(rec.guidePager);assertTrue(rec.destroyed);assertEquals(0,uiReads);
  }
  @Test public void initialHealthSignatureMatchesTheSameFilteredSnapshot() throws Exception {
    LiveGuide.HealthView snapshot=LiveGuide.SORTER.submit(()->LiveGuide.healthView(a.getApplicationContext(),channels)).get(10,TimeUnit.SECONDS);
    assertEquals(64,reads);assertEquals(0,uiReads);StringBuilder expected=new StringBuilder();
    for(int n=0;n<64;n++)if(n%3==OnAirPolicy.OFF)expected.append(n).append(',');
    assertEquals(expected.toString(),snapshot.signature);assertEquals(43,snapshot.shown.size());
  }
}
