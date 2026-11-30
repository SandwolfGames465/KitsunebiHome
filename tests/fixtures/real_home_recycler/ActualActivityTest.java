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
 @Test public void liveDataObserverResolves(){
   final int[] observed={0};androidx.lifecycle.MutableLiveData<Integer> live=new androidx.lifecycle.MutableLiveData<>();
   androidx.lifecycle.Observer<Integer> observer=new androidx.lifecycle.Observer<Integer>(){public void onChanged(Integer n){observed[0]=n;}};
   live.observeForever(observer);live.setValue(42);assertEquals(42,observed[0]);live.removeObserver(observer);
 }
}
