package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

/** Controlled resource loaders, not phone timing claims. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,28},manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconSchedulerRobolectricTest {
  Context context;AppCatalog catalog;ActivityController<Activity> activity;FrameLayout content;
  final List<String> order=Collections.synchronizedList(new ArrayList<String>());
  final List<CountDownLatch> releases=new ArrayList<CountDownLatch>();
  final List<ImageView> retained=new ArrayList<ImageView>();
  class Fake extends ApplicationInfo {
    final AtomicInteger calls=new AtomicInteger();CountDownLatch entered,release;
    Fake(String name){packageName="scheduler."+name;}
    @Override public Drawable loadIcon(PackageManager pm){
      assertNotSame("resource load must not use UI thread",Looper.getMainLooper(),Looper.myLooper());
      calls.incrementAndGet();order.add(packageName);
      if(entered!=null){entered.countDown();try{assertTrue(release.await(15,TimeUnit.SECONDS));}catch(InterruptedException e){throw new AssertionError(e);}}
      return new VisibleIconFixture(Color.CYAN);
    }
  }
  @Before public void init(){context=RuntimeEnvironment.getApplication();catalog=new AppCatalog(context,()->{});}
  @After public void finish(){for(CountDownLatch r:releases)r.countDown();catalog.close();if(activity!=null)activity.pause().stop().destroy();}
  Fake fake(String name){return new Fake(name);}
  Fake blocked(String name){Fake f=fake(name);f.entered=new CountDownLatch(1);f.release=new CountDownLatch(1);releases.add(f.release);return f;}
  ImageView image(){ImageView v=new ImageView(context);v.setLayoutParams(new FrameLayout.LayoutParams(80,80));retained.add(v);return v;}
  ImageView visible(){
    if(activity==null){activity=Robolectric.buildActivity(Activity.class).setup().visible();content=new FrameLayout(activity.get());activity.get().setContentView(content);}
    ImageView v=image();content.addView(v);content.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY));content.layout(0,0,320,480);v.layout(0,0,80,80);assertTrue(catalog.visible(v));return v;
  }
  void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void drain()throws Exception{for(int n=0;n<3;n++){catalog.worker.submit(()->{}).get(15,TimeUnit.SECONDS);catalog.iconWorker.submit(()->{}).get(15,TimeUnit.SECONDS);idle();}}
  void entered(Fake f)throws Exception{assertTrue(f.entered.await(10,TimeUnit.SECONDS));}
  @Test public void visiblePassesQueuedOffscreenAndPublishesWhileTailBlocked()throws Exception{
    Fake active=blocked("active");catalog.bind(image(),active);entered(active);
    Fake off=blocked("offscreen");catalog.bind(image(),off);
    for(int n=0;n<12;n++)catalog.bind(image(),fake("tail"+n));
    Fake first=fake("VISIBLE");ImageView v=visible();catalog.bind(v,first);active.release.countDown();entered(off);
    assertEquals(first.packageName,order.get(1));assertEquals(off.packageName,order.get(2));idle();assertNotNull(v.getDrawable());
    assertTrue("tail remains queued at first publication",catalog.iconWorker.getQueue().size()>=12);off.release.countDown();drain();
  }
  @Test public void blockedMetadataCannotBlockVisibleIcon()throws Exception{
    CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);releases.add(release);
    catalog.worker.execute(()->{entered.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){throw new AssertionError(e);}});
    assertTrue(entered.await(10,TimeUnit.SECONDS));catalog.ensure();Fake f=fake("independent");ImageView v=visible();catalog.bind(v,f);
    catalog.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);idle();assertFalse(catalog.loaded);assertNotNull(v.getDrawable());release.countDown();drain();
  }
  @Test public void blockedIconCannotBlockMetadata()throws Exception{
    Fake f=blocked("blockedIcon");catalog.bind(image(),f);entered(f);catalog.ensure();catalog.worker.submit(()->{}).get(10,TimeUnit.SECONDS);idle();assertTrue(catalog.loaded);f.release.countDown();drain();
  }
  @Test public void lastSubscriberCancelsQueuedJobButNotSharedJob()throws Exception{
    Fake active=blocked("active");catalog.bind(image(),active);entered(active);
    Fake shared=fake("shared");ImageView one=image(),two=image();catalog.bind(one,shared);catalog.bind(two,shared);
    AppCatalog.IconJob job=catalog.jobs.get(catalog.iconKey(shared.packageName,80));assertEquals(2,catalog.waiting.get(job.key).size());
    catalog.unbindTree(one);assertFalse(job.cancelled);assertTrue(catalog.jobs.containsKey(job.key));
    catalog.unbindTree(two);assertTrue(job.cancelled);assertFalse(catalog.iconWorker.getQueue().contains(job));assertFalse(catalog.waiting.containsKey(job.key));
    active.release.countDown();drain();assertEquals(0,shared.calls.get());
  }
  @Test public void activeCancellationDropsPublicationAndDoesNotCancelReplacement()throws Exception{
    Fake old=blocked("same");ImageView recycled=image();catalog.bind(recycled,old);entered(old);AppCatalog.IconJob obsolete=catalog.jobs.get(catalog.iconKey(old.packageName,80));
    catalog.unbindTree(recycled);Fake replacement=fake("same");ImageView next=image();catalog.bind(next,replacement);old.release.countDown();drain();
    assertTrue(obsolete.cancelled);assertNull(recycled.getDrawable());assertNotNull(next.getDrawable());assertEquals(1,replacement.calls.get());assertTrue(catalog.jobs.isEmpty());
  }
  @Test public void repeatedBindingsDeduplicateSubscriberAndDecode()throws Exception{
    Fake f=blocked("dedup");ImageView one=image(),two=image();catalog.bind(one,f);entered(f);
    for(int n=0;n<40;n++){catalog.bind(one,f);catalog.bind(two,f);}
    assertEquals(1,catalog.iconLoads);assertEquals(2,catalog.waiting.get(catalog.iconKey(f.packageName,80)).size());f.release.countDown();drain();
    assertEquals(1,f.calls.get());assertNotNull(one.getDrawable());assertNotNull(two.getDrawable());assertNotSame(one.getDrawable(),two.getDrawable());
    catalog.bind(one,f);assertEquals(1,catalog.iconLoads);
  }
  @Test public void queuedAttachPromotesAndRealDetachDropsLastSubscriber()throws Exception{
    Fake active=blocked("active");catalog.bind(image(),active);entered(active);
    Fake off=fake("off"),promoted=fake("promoted");catalog.bind(image(),off);ImageView target=image();catalog.bind(target,promoted);
    visible();content.addView(target);target.layout(0,0,80,80);catalog.refreshPriorities();assertTrue(catalog.visible(target));
    AppCatalog.IconJob job=catalog.jobs.get(catalog.iconKey(promoted.packageName,80));assertEquals(0,job.priority);
    content.removeView(target);assertTrue(job.cancelled);assertFalse(catalog.requests.containsKey(target));
    content.addView(target);target.layout(0,0,80,80);catalog.refreshPriorities();active.release.countDown();drain();
    assertEquals(promoted.packageName,order.get(1));assertNotNull(target.getDrawable());assertEquals(1,promoted.calls.get());
  }
  @Test public void newVisibleBindingDemotesHiddenRetainedPage()throws Exception{
    Fake active=blocked("active");catalog.bind(image(),active);entered(active);
    Fake hidden=fake("hiddenPage"),foreground=fake("foregroundPage");ImageView former=visible();catalog.bind(former,hidden);former.setVisibility(View.GONE);
    ImageView now=visible();catalog.bind(now,foreground);active.release.countDown();drain();assertEquals(foreground.packageName,order.get(1));
  }
  @Test public void invalidatedGenerationCannotPublishOrPopulateMemory()throws Exception{
    Fake old=blocked("old");ImageView v=image();catalog.bind(v,old);entered(old);catalog.invalidate();old.release.countDown();drain();
    assertNull(v.getDrawable());assertNull(catalog.icons.get(catalog.iconKey(old.packageName,80)));assertTrue(catalog.jobs.isEmpty());
    Fake fresh=fake("fresh");catalog.bind(v,fresh);drain();assertNotNull(v.getDrawable());assertEquals(fresh.packageName,v.getTag());
  }
  @Test public void recycleToAnotherPackageRemovesObsoleteQueueEntry()throws Exception{
    Fake active=blocked("active");catalog.bind(image(),active);entered(active);ImageView recycled=image();Fake old=fake("old"),next=fake("next");catalog.bind(recycled,old);catalog.bind(recycled,next);
    active.release.countDown();drain();assertEquals(0,old.calls.get());assertEquals(1,next.calls.get());assertEquals(next.packageName,recycled.getTag());assertNotNull(recycled.getDrawable());
  }
  @Test public void resizedQueuedSubscriberDropsOldSize()throws Exception{
    Fake active=blocked("active");catalog.bind(image(),active);entered(active);Fake f=fake("resize");ImageView v=image();catalog.bind(v,f);
    v.setLayoutParams(new FrameLayout.LayoutParams(40,40));v.layout(0,0,40,40);active.release.countDown();drain();
    assertNull(catalog.icons.get(catalog.iconKey(f.packageName,80)));assertEquals(40,((BitmapDrawable)v.getDrawable()).getBitmap().getWidth());assertEquals(1,f.calls.get());
  }
  @Test public void closedCatalogCannotPublishOrRetainSubscribers()throws Exception{
    Fake old=blocked("close");ImageView v=image();catalog.bind(v,old);entered(old);old.release.countDown();catalog.iconWorker.submit(()->{}).get(10,TimeUnit.SECONDS);catalog.close();idle();
    assertNull(v.getDrawable());assertTrue(catalog.jobs.isEmpty());assertTrue(catalog.waiting.isEmpty());assertTrue(catalog.requests.isEmpty());assertTrue(catalog.bound.isEmpty());assertEquals(0,catalog.icons.size());assertTrue(catalog.iconWorker.isShutdown());
  }
}
