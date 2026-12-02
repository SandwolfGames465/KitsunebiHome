package com.android.cts.kitsunebihome;

import android.content.*;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Actual feedback view draw and Activity key dispatch, never a presentation-time claim. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class GuideTuneFeedbackRobolectricTest {
  MainActivity a; ActivityController<MainActivity> controller;
  List<LiveData.Channel> list; PageRecord owner;
  @Before public void boot() {
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
      .putString("tabs","home,apps").putBoolean("tabsCustomized",true).putString("homeApps","").commit();
    // This fixture exercises post-setup interaction, not the upgrade setup prompt.
    BackendSetup.select(app,BackendHandoff.Mode.NORMAL);
    controller=Robolectric.buildActivity(MainActivity.class).setup();a=controller.get();owner=a.page;
    list=new ArrayList<>();
    for(int i=0;i<3;i++){LiveData.Channel ch=new LiveData.Channel();ch.id="duplicate";ch.url="https://example.invalid/"+i;
      ch.name="Station "+i;ch.number="N"+i;ch.userAgent="Agent"+i;ch.referrer="https://example.invalid/ref";list.add(ch);}
  }
  @After public void close() { if(a.guideTune!=null)a.guideTune.cancel();controller.pause().stop().destroy(); }
  GuideTuneFeedback show(){return a.guideTune=new GuideTuneFeedback(a,owner,list.get(2),Collections.unmodifiableList(list));}
  void draw(GuideTuneFeedback f){f.view.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY));f.view.layout(0,0,960,540);Bitmap b=Bitmap.createBitmap(960,540,Bitmap.Config.ARGB_8888);f.view.draw(new Canvas(b));assertEquals(0xff000000,b.getPixel(480,539));}
  @Test public void noHandoffBeforeRealDrawAndTruthfulTuningBanner(){
    GuideTuneFeedback f=show();assertFalse(f.drawn);assertFalse(f.handedOff);
    assertEquals("Tuning...",f.banner.status.getText().toString());assertEquals("Station 2",f.banner.name.getText().toString());
    assertNull(Shadows.shadowOf(a).peekNextStartedActivity());draw(f);assertTrue(f.drawn);assertTrue(f.drawnUptime>=f.requestedUptime);
    assertNull("draw does not synchronously prepare or launch",Shadows.shadowOf(a).peekNextStartedActivity());f.cancel();
    Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(Shadows.shadowOf(a).peekNextStartedActivity());
  }
  @Test public void actualFilteredGuideRowDrawThenWorkerThenSingleHandoff() throws Exception {
    GuidePager pager=new GuidePager(a,a.dp(64));pager.owner=owner;
    GuideRows model=new GuideRows(a,owner,pager,Collections.singletonList(list.get(2)),list,new Runnable[]{()->{}});
    GuideRows.Holder row=model.onCreateViewHolder(pager,1);model.onBindViewHolder(row,1);
    assertTrue(row.channel.performClick());GuideTuneFeedback f=a.guideTune;assertNotNull(f);
    assertNull(f.worker);assertNull(Shadows.shadowOf(a).peekNextStartedActivity());
    row.channel.performClick();assertSame(f,a.guideTune);
    draw(f);Shadows.shadowOf(Looper.getMainLooper()).idle();assertNotNull(f.worker);
    f.worker.join(5000);assertFalse("payload worker completed",f.worker.isAlive());
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    Intent intent=Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(intent);
    assertEquals(3,intent.getStringArrayExtra("uris").length);assertEquals(2,intent.getIntExtra("index",-1));
    assertEquals(PlayerActivity.class.getName(),intent.getComponent().getClassName());assertTrue(f.handedOff);
    draw(f);Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(Shadows.shadowOf(a).peekNextStartedActivity());
    controller.pause().resume();assertNull("return removes feedback",a.guideTune);assertTrue(f.cancelled);
  }
  @Test public void payloadPreservesEntireOrderAndDuplicateSelection(){
    GuideTuneFeedback f=show();Intent intent=f.payload(list,list.get(2));
    assertArrayEquals(new String[]{list.get(0).url,list.get(1).url,list.get(2).url},intent.getStringArrayExtra("uris"));
    assertArrayEquals(new String[]{"duplicate","duplicate","duplicate"},intent.getStringArrayExtra("channel_ids"));
    assertEquals(2,intent.getIntExtra("index",-1));assertTrue(intent.getBooleanExtra("live",false));
    assertEquals(3,intent.getStringArrayExtra("subs").length);
    assertEquals("Agent2",list.get(2).userAgent);assertEquals("https://example.invalid/ref",list.get(2).referrer);
  }
  @Test public void realBackDispatchCancelsAndRepeatOkCannotLaunch(){
    GuideTuneFeedback f=show();String page=a.cur;
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));
    assertSame(f,a.guideTune);assertNull(Shadows.shadowOf(a).peekNextStartedActivity());
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));
    assertTrue(f.cancelled);assertNull(a.guideTune);assertNull(f.view.getParent());assertEquals(page,a.cur);
    f.prepare(list,list.get(2));assertNull(Shadows.shadowOf(a).peekNextStartedActivity());
  }
  @Test public void ownerDestructionInvalidatesHandoff(){GuideTuneFeedback f=show();owner.active=false;assertFalse(f.valid());f.prepare(list,list.get(2));assertTrue(f.cancelled);assertNull(Shadows.shadowOf(a).peekNextStartedActivity());}
  @Test public void pauseBeforeHandoffCancels(){GuideTuneFeedback f=show();controller.pause();assertTrue(f.cancelled);assertNull(a.guideTune);controller.resume();}
}
