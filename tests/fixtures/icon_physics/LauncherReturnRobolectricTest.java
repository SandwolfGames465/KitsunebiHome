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
    assertEquals("home",a.cur);assertNotSame(apps,a.page);assertTrue(apps.destroyed);
    PageRecord home=a.page;controller.newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));assertSame(home,a.page);
  }
}
