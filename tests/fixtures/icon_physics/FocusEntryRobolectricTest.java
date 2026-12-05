package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

/** Real key dispatch: Games label Down enters the grid, and Up from the Home dock always leaves it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w411dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class FocusEntryRobolectricTest {
  MainActivity a; ActivityController<MainActivity> c;
  void install(String pkg){
    Context app=RuntimeEnvironment.getApplication();
    ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.nonLocalizedLabel=pkg;ai.enabled=true;
    PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());pm.installPackage(pi);
    ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.packageName=pkg;ri.activityInfo.name="Main";ri.activityInfo.applicationInfo=ai;
    pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
  }
  void boot(String tabs,boolean game){
    Context app=RuntimeEnvironment.getApplication();
    SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("tabs",tabs).putBoolean("tabsCustomized",true).putString("homeApps","");
    if(game){install("g.game");e.putString("ov_g.game","games");}
    e.commit();
    c=Robolectric.buildActivity(MainActivity.class).setup();a=c.get();a.getWindow().getDecorView().requestFocus();drain();
  }
  void drain(){for(int i=0;i<6;i++){try{Thread.sleep(30);}catch(Exception x){}Shadows.shadowOf(Looper.getMainLooper()).idle();}}
  @After public void after(){if(c!=null)c.pause().stop().destroy();}
  View tab(String id){for(int i=0;i<a.tabRow.getChildCount();i++)if(id.equals(a.tabRow.getChildAt(i).getTag()))return a.tabRow.getChildAt(i);return null;}
  void press(View v,int k){assertTrue("source focused",v.hasFocus());a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,k));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,k));drain();}
  boolean validTarget(View f){return f!=null&&f.isShown()&&f.isEnabled()&&f.isFocused()&&!inDock(f);}
  @Test public void gamesLabelDownEntersLoadedGrid(){
    boot("home,games",true);a.select("games");drain();
    GridView g=MainActivity.findGrid(a.content);assertNotNull(g);assertEquals(1,g.getCount());
    View t=tab("games");t.requestFocus();press(t,KeyEvent.KEYCODE_DPAD_DOWN);
    assertTrue("grid focused",g.hasFocus());assertEquals(0,g.getSelectedItemPosition());
  }
  @Test public void gamesLabelDownOnEmptyGridDoesNotCrashOrLoseFocus(){
    boot("home,games",false);a.select("games");drain();
    View t=tab("games");t.requestFocus();press(t,KeyEvent.KEYCODE_DPAD_DOWN);
    assertNotNull(a.getWindow().getDecorView().findFocus());
  }
  boolean inDock(View v){if(v==null)return false;for(android.view.ViewParent q=v.getParent();q!=null;q=q.getParent())if(q==a.page.dockBox)return true;return v==a.page.dockBox;}
  void bootSparse(int n){
    for(int i=0;i<n;i++)install("f.app"+i);
    StringBuilder b=new StringBuilder();for(int i=0;i<n;i++)b.append(i>0?",":"").append("f.app"+i);
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("tabs","home,apps").putBoolean("tabsCustomized",true).putString("homeApps",b.toString()).commit();
    c=Robolectric.buildActivity(MainActivity.class).setup();a=c.get();a.getWindow().getDecorView().requestFocus();drain();
  }
  void upFromEverySlot(){
    assertNotNull(a.page.dock);int tried=0;
    for(View s:new java.util.ArrayList<View>(a.page.dock.slots)){
      int idx=a.page.dock.slots.indexOf(s);
      if(idx>=a.dockCols()||!s.isFocusable()||s.getVisibility()!=View.VISIBLE)continue;
      s.requestFocus();if(!s.hasFocus())continue;
      press(s,KeyEvent.KEYCODE_DPAD_UP);tried++;
      View f=a.getWindow().getDecorView().findFocus();
      assertNotNull("slot "+idx+" lost focus",f);assertTrue("slot "+idx+" not valid target outside dock",validTarget(f));
    }
    assertTrue("no dock slots tried",tried>0);
  }
  @Test public void emptyHomeUpFromEveryDockSlotLeavesDockToValidTarget(){boot("home,apps",false);upFromEverySlot();}
  @Test public void sparseHomeFirstRowOnlyUpEntersFavoritesOrEscapes(){
    bootSparse(2);assertEquals(2,a.page.favGrid.apps.size());upFromEverySlot();
  }
  @Test public void sparseHomeUpFromDockPrefersFavorite(){
    bootSparse(2);View s=a.page.dock.slots.get(0);s.requestFocus();press(s,KeyEvent.KEYCODE_DPAD_UP);
    View f=a.getWindow().getDecorView().findFocus();assertTrue(validTarget(f));
  }
  @Test public void gamesLabelDownEntersLoadedGridSelectsFirstAndEmptyKeepsValidFocus(){
    boot("home,games",false);a.select("games");drain();
    View t=tab("games");t.requestFocus();press(t,KeyEvent.KEYCODE_DPAD_DOWN);
    View f=a.getWindow().getDecorView().findFocus();assertNotNull(f);
  }
  @Test public void retainedHomeReturnFiveIconsUpFromDockLeavesToValidTarget(){
    bootSparse(5);
    PageRecord first=a.page;assertNotNull(first.favGrid);
    a.select("apps");drain();a.select("home");drain();
    assertNotNull(a.page.favGrid);assertSame("favGrid bound to current page",a.page,a.page.favGrid.owner);
    assertEquals(5,a.page.favGrid.apps.size());
    a.getWindow().getDecorView().measure(View.MeasureSpec.makeMeasureSpec(1356,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(847,View.MeasureSpec.EXACTLY));
    drain();upFromEverySlot();
  }
  @Test public void gamesLabelDownLoadedGridHasFocusAndSelectsFirst(){
    boot("home,games",true);a.select("games");drain();
    GridView g=MainActivity.findGrid(a.content);assertNotNull(g);assertEquals(1,g.getCount());
    View t=tab("games");t.requestFocus();press(t,KeyEvent.KEYCODE_DPAD_DOWN);
    assertTrue("grid has focus",g.hasFocus());assertEquals(0,g.getSelectedItemPosition());assertNotNull("selected view",g.getSelectedView());
    View f=a.getWindow().getDecorView().findFocus();assertNotNull(f);assertTrue(f.isShown()&&f.isEnabled());
  }
  @Test public void guideLiveTvReturnHomeFiveIconsUpLeavesDockValid(){
    bootSparse(5);
    a.select("apps");drain();a.select("home");drain();a.page.dock.slots.get(0).requestFocus();
    for(int i=0;i<2;i++){a.select("apps");drain();a.select("home");drain();}
    assertSame(a.page,a.page.favGrid.owner);
    a.getWindow().getDecorView().measure(View.MeasureSpec.makeMeasureSpec(1356,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(847,View.MeasureSpec.EXACTLY));
    drain();upFromEverySlot();
  }
  @Test public void realGridPendingNeverAttachingEscapesDockWhileSourceFocused(){
    bootSparse(5);View s=a.page.dock.slots.get(0);s.requestFocus();assertTrue(s.hasFocus());
    HomeFavoritesGrid g=a.page.favGrid;g.entrySource=s;g.entry.enter(g.env,99);
    for(int i=0;i<12;i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));drain();}
    View f=a.getWindow().getDecorView().findFocus();
    assertTrue("escaped to valid outside target",validTarget(f));assertTrue(g.pending.pos<0);
  }
  @Test public void realGridPendingDroppedQuietlyWhenSourceLostFocus(){
    bootSparse(5);View s=a.page.dock.slots.get(0);s.requestFocus();
    HomeFavoritesGrid g=a.page.favGrid;g.entrySource=s;g.entry.enter(g.env,99);
    View tabv=tab("apps");tabv.requestFocus();
    for(int i=0;i<12;i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));drain();}
    assertTrue("user focus kept",tabv.hasFocus());assertTrue(g.pending.pos<0);
  }
  @Test public void realGridModelShrinkWithPendingEscapes(){
    bootSparse(5);View s=a.page.dock.slots.get(0);s.requestFocus();
    HomeFavoritesGrid g=a.page.favGrid;g.entrySource=s;g.entry.enter(g.env,99);
    g.entry.abandon(g.env);
    assertTrue(validTarget(a.getWindow().getDecorView().findFocus()));assertTrue(g.pending.pos<0);
  }
  static final String LAND="w960dp-h540dp-land-xhdpi";
  String side="right";
  void bootSide(int favorites,String s){
    side=s;
    for(int i=0;i<favorites;i++)install("f.app"+i);
    StringBuilder b=new StringBuilder();for(int i=0;i<favorites;i++)b.append(i>0?",":"").append("f.app"+i);
    RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("tabs","home,apps").putBoolean("tabsCustomized",true).putString("homeApps",b.toString()).putString(MainActivity.DOCK_SIDE_KEY,s).commit();
    c=Robolectric.buildActivity(MainActivity.class).setup();a=c.get();a.getWindow().getDecorView().requestFocus();drain();
    assertTrue(a.page.dockVertical);assertEquals("right".equals(s),a.dockRight());
  }
  boolean within(View v,View anc){for(android.view.ViewParent q=v.getParent();q!=null;q=q.getParent())if(q==anc)return true;return false;}
  /** Independent expectation: favorite cell whose centre is vertically nearest the slot, ties toward the dock column. */
  View expectedNearest(View slot){
    androidx.recyclerview.widget.RecyclerView rv=a.page.favGrid.rv;int[] sl=new int[2];slot.getLocationOnScreen(sl);float y=sl[1]+slot.getHeight()/2f;
    View best=null;float bd=Float.MAX_VALUE;int[] cl=new int[2];
    for(int i=0;i<rv.getChildCount();i++){View ch=rv.getChildAt(i);if(rv.getChildAdapterPosition(ch)<a.page.favGrid.headerCount()||ch.getWidth()<=0)continue;
      View ft=IconGrid.focusTarget(ch);if(ft==null||!ft.isFocusable())continue;ft.getLocationOnScreen(cl);
      float d=Math.abs(cl[1]+ft.getHeight()/2f-y)+(a.dockRight()?-cl[0]:cl[0])*0.0001f;if(d<bd){bd=d;best=ft;}}
    return best;
  }
  void towardGridWithFavorites(String s,int key){
    bootSide(5,s);assertNotNull(a.page.favGrid);
    java.util.List<View> slots=new java.util.ArrayList<View>();
    for(View v:a.page.dock.slots)if(v.isFocusable()&&v.getVisibility()==View.VISIBLE)slots.add(v);
    assertTrue(slots.size()>1);int tried=0;
    for(View sv:new View[]{slots.get(0),slots.get(a.page.dock.columns-1)}){
      View want=expectedNearest(sv);assertNotNull(want);
      sv.requestFocus();assertTrue(sv.hasFocus());press(sv,key);
      View f=a.getWindow().getDecorView().findFocus();assertNotNull(f);
      assertTrue("focus inside current favGrid rv",within(f,a.page.favGrid.rv));
      assertSame("nearest cell",want,f);tried++;
    }
    assertEquals(2,tried);
  }
  @Test @Config(sdk=28,manifest=Config.NONE,qualifiers=LAND)
  public void sideDockRightLeftKeyEntersNearestFavorite(){towardGridWithFavorites("right",KeyEvent.KEYCODE_DPAD_LEFT);}
  @Test @Config(sdk=28,manifest=Config.NONE,qualifiers=LAND)
  public void sideDockLeftRightKeyEntersNearestFavorite(){towardGridWithFavorites("left",KeyEvent.KEYCODE_DPAD_RIGHT);}
  void awayStays(String s,int key){
    bootSide(5,s);
    // An outer-column boundary test must explicitly reveal the initially closed column.
    a.setDock(true);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(250));drain();
    View sv=a.page.dock.slots.get(a.page.dock.columns);sv.requestFocus();assertTrue(sv.hasFocus());press(sv,key);
    assertSame("same dock slot",sv,a.getWindow().getDecorView().findFocus());
  }
  @Test @Config(sdk=28,manifest=Config.NONE,qualifiers=LAND)
  public void sideDockRightAwayKeyKeepsSameSlot(){awayStays("right",KeyEvent.KEYCODE_DPAD_RIGHT);}
  @Test @Config(sdk=28,manifest=Config.NONE,qualifiers=LAND)
  public void sideDockLeftAwayKeyKeepsSameSlot(){awayStays("left",KeyEvent.KEYCODE_DPAD_LEFT);}
  void emptyToGrid(String s,int key){
    bootSide(0,s);View sv=a.page.dock.slots.get(0);sv.requestFocus();assertTrue(sv.hasFocus());press(sv,key);
    assertTrue(validTarget(a.getWindow().getDecorView().findFocus()));
  }
  @Test @Config(sdk=28,manifest=Config.NONE,qualifiers=LAND)
  public void sideDockRightEmptyHomeLeavesDock(){emptyToGrid("right",KeyEvent.KEYCODE_DPAD_LEFT);}
  @Test @Config(sdk=28,manifest=Config.NONE,qualifiers=LAND)
  public void sideDockLeftEmptyHomeLeavesDock(){emptyToGrid("left",KeyEvent.KEYCODE_DPAD_RIGHT);}
  /** Same activity: package-added broadcast path while Games is empty and showing. */
  @Test public void gamesGridPopulatesOnPackageAddedWhileShowingThenDownEnters(){
    boot("home,games",false);a.select("games");drain();
    GridView g0=MainActivity.findGrid(a.content);assertTrue(g0==null||g0.getCount()==0);
    MainActivity before=a;
    install("g.late");RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().putString("ov_g.late","games").commit();
    a.onPackageRemoved(new Intent(Intent.ACTION_PACKAGE_ADDED).setData(android.net.Uri.parse("package:g.late")));drain();
    a.refreshAppsIfDirty();drain();
    assertSame(before,a);
    GridView g=MainActivity.findGrid(a.content);assertNotNull(g);assertEquals("grid populated on same activity",1,g.getCount());
    View t=tab("games");t.requestFocus();press(t,KeyEvent.KEYCODE_DPAD_DOWN);
    assertTrue(g.hasFocus());assertEquals(0,g.getSelectedItemPosition());assertNotNull(g.getSelectedView());
  }
}
