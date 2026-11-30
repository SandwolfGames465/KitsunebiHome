package com.android.cts.kitsunebihome;
import android.content.pm.*;import android.os.*;import android.view.*;import android.widget.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE) @LooperMode(LooperMode.Mode.PAUSED)
public class ActualActivityTest {
 MainActivity a; org.robolectric.android.controller.ActivityController<MainActivity> controller;
 void layout(){a.root.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));a.root.layout(0,0,1280,720);}
 void setup(int n){org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().putString("homeApps","").putBoolean("hideDock",false).putBoolean("permOnboarded",true).putBoolean("dataHidden",true).putString("tabs","home,books,apps").putBoolean("tabsCustomized",true).apply();controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();String saved="";for(int i=0;i<n;i++){String pk="test.pkg"+i;PackageInfo p=new PackageInfo();p.packageName=pk;p.applicationInfo=new ApplicationInfo();p.applicationInfo.packageName=pk;p.applicationInfo.name=pk;p.applicationInfo.nonLocalizedLabel=pk;Shadows.shadowOf(a.getPackageManager()).installPackage(p);saved+=(i>0?",":"")+pk;}a.sp.edit().putString("homeApps",saved).apply();a.select("home");layout();}
 interface Checked {void run() throws Exception;}
 void check(Checked body) throws Exception {
   boolean missing=Boolean.getBoolean("home.expectMissingKtx");
   try {body.run(); if(missing)fail("Expected shipped-classpath ViewGroupKt failure");}
   catch(NoClassDefFoundError e){if(!missing)throw e;assertTrue(e.toString(),e.toString().contains("androidx/core/view/ViewGroupKt"));}
 }
 @Test public void actualMenuRemoval() throws Exception {check(new Checked(){public void run() throws Exception {
   for(int[] scenario:new int[][]{{5,0},{5,2},{5,4},{1,0}}){int count=scenario[0],at=scenario[1];setup(count);
     View item=a.favGrid.lm.findViewByPosition(at);assertNotNull(item);item.requestFocus();
     a.favMenu(a.getPackageManager().getApplicationInfo("test.pkg"+at,0));
     OsdDialog dialog=(OsdDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog();
     assertTrue(dialog.isShowing());assertTrue(dialog.getListView().getChildCount()>0);
     dialog.getListView().getChildAt(0).performClick();assertFalse("item click dismisses",dialog.isShowing());layout();
     assertEquals(count-1,a.favApps().size());
     a.tabRow.getChildAt(1).requestFocus();a.tabRow.getChildAt(1).performClick();layout();assertEquals("books",a.cur);
     assertTrue(a.tabRow.getChildAt(1).hasFocus());a.tabRow.getChildAt(0).performClick();layout();assertEquals("home",a.cur);
   }
 }});}
 @Test public void actualTabDetach() throws Exception {check(new Checked(){public void run() throws Exception {
   setup(5);a.tabRow.getChildAt(1).requestFocus();a.tabRow.getChildAt(1).performClick();layout();
   assertEquals("books",a.cur);assertTrue(a.tabRow.getChildAt(1).hasFocus());
   a.tabRow.getChildAt(0).performClick();layout();assertEquals("home",a.cur);
 }});}

 void toggleDock(){
   TabManagement.show(a);OsdDialog dialog=(OsdDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog();
   android.widget.LinearLayout list=dialog.getListView();int position=-1;
   for(int i=0;i<list.getChildCount();i++)if(((TextView)list.getChildAt(i)).getText().toString().startsWith("Hide dock"))position=i;
   assertTrue(position>=0);list.getChildAt(position).performClick();assertFalse("item click dismisses",dialog.isShowing());layout();
 }
 @Test public void hideDockPersistsAndFavoritesGrow(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(5);
   assertFalse(a.sp.getBoolean("hideDock",false));assertNotNull(a.dockRow1);assertNotNull(a.dockRow2);
   int before=a.favGrid.rv.getHeight();toggleDock();
   assertTrue(a.sp.getBoolean("hideDock",false));assertNull(a.dockRow1);assertNull(a.dockRow2);assertNull(a.dockAvoidance);
   assertEquals(5,a.favGrid.rv.getAdapter().getItemCount());assertTrue(a.favGrid.rv.getHeight()>before);
   assertEquals(1f,((LinearLayout.LayoutParams)a.favGrid.rv.getLayoutParams()).weight,0f);
   a.setDock(true);assertFalse(a.dockOpen);
   controller.recreate();a=controller.get();layout();assertTrue(a.sp.getBoolean("hideDock",false));
   assertNull(a.dockRow1);assertNull(a.dockRow2);assertEquals(5,a.favGrid.rv.getAdapter().getItemCount());
   toggleDock();assertFalse(a.sp.getBoolean("hideDock",false));assertNotNull(a.dockRow1);assertNotNull(a.dockRow2);
 }
 @Test public void pageRecordOwnsActivePageAndDestroysOnSwitch(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   PageRecord home=a.page;assertNotNull(home);assertEquals("home",home.id);assertTrue(home.active);assertFalse(home.destroyed);
   assertSame(a.content.getChildAt(0),home.view);assertSame(a.favGrid,home.favGrid);assertSame(a.dockRow1,home.dockRow1);assertNotNull(home.favGrid);
   int gen=home.generation;
   a.select("books");PageRecord books=a.page;
   assertNotSame(home,books);assertEquals("books",books.id);assertEquals(gen+1,books.generation);assertTrue(books.active);
   assertTrue(home.destroyed);assertFalse(home.active);assertNull(home.favGrid);assertNull(home.dockRow1);
   assertSame(a.content.getChildAt(0),books.view);assertEquals(1,a.content.getChildCount());assertEquals("books",a.cur);
   a.select("home");assertEquals("home",a.page.id);assertNotSame(home,a.page);assertNotNull(a.favGrid);assertSame(a.favGrid,a.page.favGrid);
   assertTrue(books.destroyed);
   a.page.destroy(a);a.page.destroy(a);assertTrue(a.page.destroyed);
 }
 @Test public void pageRecordCancelsDockAnimatorAndReleasesFilesPage(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   android.animation.ValueAnimator an=android.animation.ValueAnimator.ofFloat(0f,1f);a.dockAnimator=an;a.page.capture(a);
   final boolean[] ticked={false};a.dataTick=new Runnable(){public void run(){ticked[0]=true;}};a.h.postDelayed(a.dataTick,50);a.page.capture(a);
   PageRecord old=a.page;a.select("apps");
   assertTrue(old.destroyed);assertNull(old.dockAnimator);assertNull(a.dockAnimator);assertNull(a.dataTick);
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));assertFalse("old page tick never fires",ticked[0]);
   a.select("files");PageRecord f=a.page;assertNotNull(f.filesPage);assertSame(a.filesPage,f.filesPage);
   a.select("home");assertTrue(f.destroyed);assertNull(f.filesPage);assertNull(a.filesPage);
 }
 @Test public void pageRecordStaleLiveGuideGuardAfterLeaving(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(1);
   a.select("livetv");PageRecord g=a.page;assertEquals("livetv",g.id);
   a.select("home");assertTrue(g.destroyed);assertNull(a.guidePager);assertNull(g.guidePager);
   a.select("livetv");assertNotSame(g,a.page);assertEquals(g.generation+2,a.page.generation);
 }
 @Test public void liveDataObserverResolves(){
   final int[] observed={0};androidx.lifecycle.MutableLiveData<Integer> live=new androidx.lifecycle.MutableLiveData<>();
   androidx.lifecycle.Observer<Integer> observer=new androidx.lifecycle.Observer<Integer>(){public void onChanged(Integer n){observed[0]=n;}};
   live.observeForever(observer);live.setValue(42);assertEquals(42,observed[0]);live.removeObserver(observer);
 }
}
