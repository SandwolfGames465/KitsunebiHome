package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.*;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(shadows=LauncherReturnRobolectricTest.Storage.class,sdk={21,30},manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class LauncherReturnRobolectricTest {
  @Implements(Environment.class)
  public static class Storage extends ShadowEnvironment {
    @Implementation(minSdk=30) protected static boolean isExternalStorageManager(){return true;}
  }
  ActivityController<MainActivity> controller; MainActivity a;
  @Before public void before() {
    RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().clear()
      .putBoolean("permOnboarded",true).putBoolean("dataHidden",false).commit();
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
  }
  @After public void after(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();}
  @Test public void unchangedHomeAndRecentsKeepExactPageAndWidgetViews() {
    PageRecord old=a.page;View data=old.dataTv;int gen=old.generation;
    for(int n=0;n<3;n++) {
      controller.pause().stop().newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
      controller.restart().start().resume().visible();
      assertSame(old,a.page);assertEquals(gen,a.page.generation);assertFalse(old.destroyed);
      assertSame(data,a.page.dataTv);assertNotNull(a.page.dataTick);
    }
    controller.pause().resume();assertSame(old,a.page);
  }
  @Test public void changedPreferencesRebuildOnlyOnceAndKeepUnchangedResumeStable() {
    PageRecord old=a.page;
    controller.pause().stop();a.sp.edit().putBoolean("dataHidden",true).commit();
    controller.restart().start().resume().visible();assertNotSame(old,a.page);assertTrue(old.destroyed);
    PageRecord updated=a.page;controller.pause().stop().restart().start().resume();assertSame(updated,a.page);
  }
  @Test public void homeFromAppsSwitchesOnceThenKeepsHome() {
    a.select("apps");PageRecord apps=a.page;
    controller.newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
    assertEquals("home",a.cur);assertNotSame(apps,a.page);assertFalse("Apps page is retained, not destroyed",apps.destroyed);assertSame(apps,a.retained.get("apps"));
    PageRecord home=a.page;controller.newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));assertSame(home,a.page);
  }

  private Intent homeIntent() { return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME); }
  private void pressHome() {
    Runnable tick=a.dataTick;
    final android.widget.TextView widget=a.dataTv;
    final int[] updates={0};
    android.text.TextWatcher watch=new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
      public void onTextChanged(CharSequence s,int start,int before,int count) { updates[0]++; }
      public void afterTextChanged(android.text.Editable s) { }
    };
    widget.addTextChangedListener(watch);
    controller.pause().newIntent(homeIntent()).resume();
    widget.removeTextChangedListener(watch);
    assertSame("Already-Home must keep the running data callback",tick,a.dataTick);
    assertEquals("Home must not reset/update the widget text",0,updates[0]);
  }

  private void assertRetained(PageRecord old, Object widget, int generation) {
    assertSame("Home page must survive an already-Home return", old,a.page);
    assertSame("Data widget must not restart at starting...", widget,a.dataTv);
    assertEquals("No new Home generation",generation,a.page.generation); // pageGen also counts preloaded sibling pages
    assertFalse(old.destroyed);
  }

  @Test public void lateChannelRegistryWriteDoesNotRebuildOnFirstHome() {
    PageRecord old=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    assertEquals(0,a.sp.getInt("chanNumVer",0));
    // Real asynchronous playlist-load bookkeeping, after the Home view snapshot.
    LiveData.assignNumbers(a,java.util.Collections.<LiveData.Channel>emptyList());
    assertEquals(ChannelNumbers.VERSION,a.sp.getInt("chanNumVer",0));
    pressHome();assertRetained(old,widget,generation);
    pressHome();assertRetained(old,widget,generation);
  }

  @Test public void healthProgressBetweenPressesDoesNotRebuildHome() {
    PageRecord old=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    a.sp.edit().putInt("health_probe_cursor",3).putInt(ChannelHealthJob.SWEEP_ACTIVE,1)
      .putInt(ChannelHealthJob.SWEEP_CURSOR,1).putInt(ChannelHealthJob.SWEEP_TOTAL,4).commit();
    pressHome();assertRetained(old,widget,generation);
    a.sp.edit().putInt(ChannelHealthJob.SWEEP_ACTIVE,0).putInt(ChannelHealthJob.SWEEP_CURSOR,0)
      .putLong(ChannelHealthJob.SWEEP_DONE_AT,123L).commit();
    pressHome();assertRetained(old,widget,generation);
  }

  @Test public void housekeepingAfterColdCreateSurvivesStopStartAndHome() {
    controller.pause().stop().destroy();
    android.content.SharedPreferences sp=RuntimeEnvironment.getApplication().getSharedPreferences("k",0);
    sp.edit().clear().putBoolean("dataHidden",false).commit();
    controller=Robolectric.buildActivity(MainActivity.class).create();a=controller.get();
    assertTrue(a.sp.getBoolean("permOnboarded",false));
    PageRecord old=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    controller.start().resume().visible();assertRetained(old,widget,generation);
    controller.pause().stop().newIntent(homeIntent()).restart().start().resume();
    assertRetained(old,widget,generation);
    pressHome();assertRetained(old,widget,generation);
  }

  @Test public void explicitHomeTargetIsAlsoIdempotent() {
    PageRecord old=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    controller.pause().newIntent(homeIntent().putExtra("openTab","home")).resume();
    assertRetained(old,widget,generation);
    pressHome();assertRetained(old,widget,generation);
  }

  @Test public void closingUnchangedControlPanelThenHomeKeepsWidgets() {
    PageRecord old=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    LauncherControls.open((android.content.Context)a,"general");
    android.app.Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertNotNull(dialog);assertTrue(dialog.isShowing());dialog.dismiss();
    a.sp.edit().putInt("health_probe_cursor",7).commit();
    pressHome();assertRetained(old,widget,generation);
    pressHome();assertRetained(old,widget,generation);
  }

  @Test public void realWidgetPreferencesStillRefreshOnce() {
    PageRecord old=a.page;
    DataUnits.put(a.sp,DataUnits.DEFAULT_ID,"unit",DataUnits.G);
    a.sp.edit().putInt("health_probe_cursor",9).commit();
    controller.pause().newIntent(homeIntent()).resume();
    assertNotSame(old,a.page);assertTrue(old.destroyed);
    assertEquals(DataUnits.G,DataUnits.unit(a.sp,DataUnits.DEFAULT_ID));
    PageRecord updated=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    pressHome();assertRetained(updated,widget,generation);
  }

  @Test public void tvPublicationBookkeepingDoesNotResetHome() {
    PageRecord old=a.page;Object widget=a.dataTv;int generation=a.page.generation;
    a.sp.edit().putLong("previewChannelId",77L).commit();
    pressHome();assertRetained(old,widget,generation);
    pressHome();assertRetained(old,widget,generation);
  }

}
