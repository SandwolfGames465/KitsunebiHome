package com.android.cts.kitsunebihome;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class AppsHeaderShadowRobolectricTest {
 ActivityController<MainActivity> controller;MainActivity a;
 @Before public void start() throws Exception {
  Context c=RuntimeEnvironment.getApplication();c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).commit();
  new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
  controller=Robolectric.buildActivity(MainActivity.class).setup();a=controller.get();
 }
 @After public void stop(){OsdDialog.dismissAll();controller.pause().stop().destroy();}
 void check(boolean custom){
  a.sp.edit().putBoolean("iconCustomApps",custom).commit();LinearLayout page=(LinearLayout)a.appsPage(false),top=(LinearLayout)page.getChildAt(0);
  TextView more=(TextView)top.getChildAt(0),order=(TextView)top.getChildAt(1);
  assertEquals("Get More Apps",more.getText().toString());assertEquals(custom?"Order: Custom":"Order: Alphabetical",order.getText().toString());
  for(TextView v:new TextView[]{more,order}){
   assertEquals(a.ORANGE,v.getCurrentTextColor());assertTrue(v.isFocusable());assertTrue(v.hasOnClickListeners());
   assertEquals(a.dp(2),v.getShadowRadius(),0);assertEquals(a.dp(1),v.getShadowDx(),0);assertEquals(a.dp(1),v.getShadowDy(),0);assertEquals(0xff000000,v.getShadowColor());
  }
  assertEquals(a.dp(10),more.getPaddingLeft());assertEquals(a.dp(12),order.getPaddingLeft());
 }
 @Test public void alphabeticalLinksKeepPlainTextAndGetShadow(){check(false);}
 @Test public void customOrderLinkKeepsItsTextAndGetsShadow(){check(true);}
 @Test public void folderBackAndGamesAreNotRestyled(){
  a.openFolder="Test";TextView back=(TextView)((LinearLayout)((LinearLayout)a.appsPage(false)).getChildAt(0)).getChildAt(0);
  assertEquals(0,back.getShadowRadius(),0);assertEquals("< Test",back.getText().toString());
  a.openFolder=null;assertEquals(0,((LinearLayout)((LinearLayout)a.appsPage(true)).getChildAt(0)).getChildCount());
 }
}
