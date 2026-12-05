package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

/** Runs the real permission-free Activity, not just its handoff Intent. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,28},manifest=Config.NONE,shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class FirstRunLearningPageRobolectricTest {
  ActivityController<MainActivity> main;ActivityController<PermActivity> permissions;ActivityController<RemoteButtonsActivity> learning;
  Context c(){return RuntimeEnvironment.getApplication();}
  @Before public void clear() throws Exception {
    for(String name:new String[]{"k","backend_setup","update_reboot_barrier","onboarding"})c().getSharedPreferences(name,0).edit().clear().commit();
    new UpdaterStore(c()).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    HomeKeyService.connected=false;HomeKeyService.instance=null;ShadowSettings.setCanDrawOverlays(false);RemoteLearning.cancel();RemoteMap.invalidate();OsdDialog.dismissAll();
  }
  @After public void close(){if(learning!=null)learning.pause().stop().destroy();if(permissions!=null)permissions.pause().stop().destroy();if(main!=null)main.pause().stop().destroy();OsdDialog.dismissAll();RemoteLearning.cancel();}
  PermActivity firstSetup(){
    main=Robolectric.buildActivity(MainActivity.class).setup();Intent i=Shadows.shadowOf(main.get()).getNextStartedActivity();assertEquals(PermActivity.class.getName(),i.getComponent().getClassName());
    permissions=Robolectric.buildActivity(PermActivity.class,i).setup();PermActivity p=permissions.get();BackendSetup.select(p,BackendHandoff.Mode.NORMAL);p.render();return p;
  }
  RemoteButtonsActivity handoff(PermActivity p){
    p.completeSetup();Intent i=Shadows.shadowOf(p).getNextStartedActivity();assertEquals(RemoteButtonsActivity.class.getName(),i.getComponent().getClassName());
    learning=Robolectric.buildActivity(RemoteButtonsActivity.class,i).setup();RemoteButtonsActivity a=learning.get();
    assertFalse(a.isFinishing());assertNotNull(a.learningPage);assertNotNull(find(a.learningPage.list,"Remote buttons"));
    assertFalse(Settings.canDrawOverlays(a));assertFalse(OsdDialog.visible());assertFalse(RemoteLearning.active());
    assertFalse(c().getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,true));return a;
  }
  TextView find(View v,String text){if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){TextView t=find(g.getChildAt(n),text);if(t!=null)return t;}}return null;}
  void press(RemoteButtonsActivity a,int key,long time){a.dispatchKeyEvent(new KeyEvent(time,time,KeyEvent.ACTION_DOWN,key,0));a.dispatchKeyEvent(new KeyEvent(time,time+20,KeyEvent.ACTION_UP,key,0));}
  @Test public void skippedOverlayStillShowsRealPageAndCanLearnAndFinish(){
    PermActivity p=firstSetup();p.skipped.add("overlay");p.render();RemoteButtonsActivity a=handoff(p);
    a.learningPage.beginLearn("settings");press(a,KeyEvent.KEYCODE_F7,1000);assertNull(a.learningPage.learnFor);assertEquals(KeyEvent.KEYCODE_F7,RemoteMap.code(a,"settings"));
    assertFalse(RemoteMap.enabled(a,"settings"));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    find(a.learningPage.list,"Done").performClick();assertTrue(a.isFinishing());assertFalse(RemoteLearning.active());
  }
  @Test public void deniedOverlayAfterSettingsReturnStillShowsRealPage(){
    PermActivity p=firstSetup();assertTrue(p.request("overlay"));Intent settings=Shadows.shadowOf(p).getNextStartedActivity();assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,settings.getAction());
    permissions.pause().resume();assertFalse(p.granted("overlay"));handoff(p);
  }
  @Test public void lifecycleResumeKeepsPageWithoutOverlayOrAnotherLaunch(){
    RemoteButtonsActivity a=handoff(firstSetup());RemoteButtonsMenu page=a.learningPage;learning.pause().stop().restart().start().resume();
    assertSame(page,a.learningPage);assertFalse(a.isFinishing());assertNull(Shadows.shadowOf(a).getNextStartedActivity());assertFalse(OsdDialog.visible());
  }
  @Test public void backClosesPageAndReturningHomeDoesNotRepeatSetup(){
    RemoteButtonsActivity a=handoff(firstSetup());a.onBackPressed();assertTrue(a.isFinishing());learning.pause().stop().destroy();learning=null;
    main.pause().stop().restart().start().resume();assertNull(Shadows.shadowOf(main.get()).getNextStartedActivity());
  }
  @Test public void backWhileLearningCancelsBeforeBackCanExit(){
    RemoteButtonsActivity a=handoff(firstSetup());a.learningPage.beginLearn("settings");int old=RemoteMap.code(a,"settings");
    press(a,KeyEvent.KEYCODE_BACK,1000);assertNull(a.learningPage.learnFor);assertEquals(old,RemoteMap.code(a,"settings"));assertFalse(a.isFinishing());
    press(a,KeyEvent.KEYCODE_BACK,2000);assertTrue(a.isFinishing());
  }
  @Test public void recreationRebuildsOnlyTheCurrentPageAndHonorsMarker(){
    RemoteButtonsActivity a=handoff(firstSetup());RemoteButtonsMenu old=a.learningPage;learning.recreate();a=learning.get();
    assertNotSame(old,a.learningPage);assertFalse(a.isFinishing());assertNotNull(find(a.learningPage.list,"Remote buttons"));
    assertFalse(c().getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,true));assertNull(Shadows.shadowOf(a).getNextStartedActivity());assertFalse(OsdDialog.visible());
  }
  @Test public void processReconstructionWithSameStoredMarkerDoesNotRelaunch(){
    RemoteButtonsActivity a=handoff(firstSetup());find(a.learningPage.list,"Done").performClick();
    learning.pause().stop().destroy();learning=null;permissions.pause().stop().destroy();permissions=null;main.pause().stop().destroy();main=null;
    // Reconstruct process-owned state while keeping durable preferences, as on process restart.
    RemoteMap.invalidate();RemoteLearning.cancel();HomeKeyService.instance=null;HomeKeyService.connected=false;
    main=Robolectric.buildActivity(MainActivity.class).setup();assertNull(Shadows.shadowOf(main.get()).getNextStartedActivity());
    assertFalse(c().getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,true));
  }
  @Test public void permissionFreePageCanOpenActionChoiceAndCleansItOnDestroy(){
    RemoteButtonsActivity a=handoff(firstSetup());a.learningPage.choices("Test choice",new String[]{"One"},(d,n)->{});
    assertNotNull(a.learningPage.pageChoice);assertTrue(a.learningPage.pageChoice.isShowing());assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION,a.learningPage.pageChoice.getWindow().getAttributes().type);
    Dialog child=a.learningPage.pageChoice;learning.pause().stop().destroy();learning=null;assertFalse(child.isShowing());assertFalse(RemoteLearning.active());
  }
  @Test @Config(sdk=21) public void standalonePageAlsoWorksOnMinimumApiWithoutAnOsd(){
    learning=Robolectric.buildActivity(RemoteButtonsActivity.class,new Intent(c(),RemoteButtonsActivity.class).putExtra("first",true)).setup();
    RemoteButtonsActivity a=learning.get();assertNotNull(a.learningPage);assertFalse(a.isFinishing());assertFalse(OsdDialog.visible());
    a.learningPage.beginLearn("settings");press(a,KeyEvent.KEYCODE_F7,1000);assertEquals(KeyEvent.KEYCODE_F7,RemoteMap.code(a,"settings"));a.onBackPressed();assertTrue(a.isFinishing());
  }
}
