package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Real pager touch/animation dispatch, not synthetic replacement page records. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HomePagerRetentionRobolectricTest {
  MainActivity a; ActivityController<MainActivity> c;
  @Before public void before() throws Exception {
    Context app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
      .putString("homeApps","").putString("dock",",,,,").putBoolean("dataHidden",false)
      .putBoolean("tabsCustomized",true).putString("tabs","home,apps,games,files,books").commit();
    new UpdaterStore(app).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();layout();
  }
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  void layout(){View v=a.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));v.layout(0,0,360,640);}
  void touch(int action,float x){MotionEvent e=MotionEvent.obtain(0,SystemClock.uptimeMillis(),action,x,100,0);a.pager.dispatchTouchEvent(e);e.recycle();}
  void move(int direction){touch(MotionEvent.ACTION_DOWN,direction>0?300:40);touch(MotionEvent.ACTION_MOVE,direction>0?240:100);touch(MotionEvent.ACTION_MOVE,direction>0?20:320);layout();}
  void commit(int direction){move(direction);touch(MotionEvent.ACTION_UP,direction>0?20:320);a.pager.settleNow();layout();}
  void retained(PageRecord home,TextView data,String text){assertSame(home,a.page);assertFalse(home.destroyed);assertSame(data,a.dataTv);assertEquals(text,data.getText().toString());assertTrue(home.active);assertNotNull(home.dataTick);assertEquals(1,a.pager.getChildCount());assertEquals(0,home.view.getTranslationX(),0);}
  @Test public void swipeAwayAndBackKeepsHomeWidgetWhileHiddenWorkStops(){
    PageRecord home=a.page;TextView data=a.dataTv;String text="Data usage: already measured";data.setText(text);
    commit(1);assertEquals("apps",a.cur);assertFalse("Home must remain valid after paging away",home.destroyed);
    assertFalse(home.active);assertNull(home.dataTick);assertFalse(home.dataIp.started);assertTrue(MainActivity.offscreenOnly(home.view));
    PageRecord apps=a.page;commit(-1);assertFalse("every tab page stays retained",apps.destroyed);retained(home,data,text);
  }
  @Test public void cancelledReturnAndDirectionReversalNeverDestroyRetainedHome(){
    PageRecord home=a.page;TextView data=a.dataTv;data.setText("preserved");commit(1);
    move(-1);PageRecord incoming=a.pager.incoming();assertSame(home,incoming);assertFalse(incoming.active);
    touch(MotionEvent.ACTION_CANCEL,320);a.pager.settleNow();layout();assertEquals("apps",a.cur);assertFalse(home.destroyed);assertTrue(MainActivity.offscreenOnly(home.view));
    move(-1);touch(MotionEvent.ACTION_MOVE,5);layout();assertEquals("games",a.pager.incoming().id);assertFalse(home.destroyed);
    touch(MotionEvent.ACTION_CANCEL,5);a.pager.settleNow();layout();commit(-1);retained(home,data,"preserved");
  }
  @Test public void tapNavigationAlsoReusesHomeAndRepeatedSwipesKeepOneHome(){
    PageRecord home=a.page;TextView data=a.dataTv;data.setText("retained");
    for(int n=0;n<3;n++){a.select("apps");layout();a.select("games");layout();a.select("home");layout();retained(home,data,"retained");}
  }
  @Test public void genuineSettingsInvalidateHiddenHomeButBookkeepingDoesNot(){
    PageRecord home=a.page;TextView data=a.dataTv;data.setText("retained");commit(1);
    a.sp.edit().putInt("health_probe_cursor",11).commit();commit(-1);retained(home,data,"retained");
    commit(1);DataUnits.put(a.sp,DataUnits.DEFAULT_ID,"unit",DataUnits.G);commit(-1);
    assertTrue(home.destroyed);assertNotSame(home,a.page);assertNotSame(data,a.dataTv);
  }
  @Test public void rebuildingWindowDiscardsOldConfigurationHome(){
    PageRecord home=a.page;commit(1);a.onConfigurationChanged(new android.content.res.Configuration(a.getResources().getConfiguration()));layout();a.select("home");layout();
    assertTrue(home.destroyed);assertNotSame(home,a.page);
  }
  @Test public void activityDestructionReleasesHiddenHome(){
    PageRecord home=a.page;commit(1);c.pause().stop().destroy();c=null;assertTrue(home.destroyed);assertNull(home.dataIp);
  }
  @Test public void packageRefreshDuringIncomingHomeInvalidatesOldIcons(){
    PageRecord home=a.page;commit(1);move(-1);assertSame(home,a.pager.incoming());
    a.appsDirty=true;a.refreshAppsIfDirty();layout();assertTrue(home.destroyed);
    a.select("home");layout();assertNotSame(home,a.page);
  }
  @Test public void retainedHomeCannotHoldASecondHostForTheSameWidgetId(){
    PageRecord home=a.page;home.widgetIds.add(17);commit(1);assertFalse(home.destroyed);
    PageRecord building=new PageRecord("widgets",99);a.building=building;
    try { assertFalse(a.duplicateWidget(17));assertTrue(home.destroyed);assertTrue(building.widgetIds.contains(17)); }
    finally { a.building=null; }
  }
  @Test public void leavingHomeSettlesDockAnimationAndNeverTicksWhileDetached(){
    PageRecord home=a.page;a.setDock(true);assertNotNull(home.dockAnimator);
    commit(1);assertFalse(home.active);assertNull(home.dockAnimator);assertNull(home.dataTick);
    assertEquals(View.VISIBLE,home.dockRow2.getVisibility());
    a.select("home");layout();assertSame(home,a.page);assertTrue(home.dockOpen);
    assertEquals(1,a.pager.getChildCount());
  }

}
