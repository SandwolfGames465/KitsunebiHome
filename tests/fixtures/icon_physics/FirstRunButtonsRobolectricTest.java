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
public class FirstRunButtonsRobolectricTest {
  ActivityController<MainActivity> main;ActivityController<PermActivity> permissions;
  Context c(){return RuntimeEnvironment.getApplication();}
  @Before public void clear() throws Exception {
    for(String file:new String[]{"k","backend_setup","update_reboot_barrier","onboarding"})c().getSharedPreferences(file,0).edit().clear().commit();
    new UpdaterStore(c()).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
  }
  @After public void stop(){if(permissions!=null)permissions.pause().stop().destroy();if(main!=null)main.pause().stop().destroy();}
  Intent fresh(){
    main=Robolectric.buildActivity(MainActivity.class).setup();
    Intent i=Shadows.shadowOf(main.get()).getNextStartedActivity();assertNotNull(i);assertEquals(PermActivity.class.getName(),i.getComponent().getClassName());
    assertTrue(c().getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,false));return i;
  }
  PermActivity open(Intent i){permissions=Robolectric.buildActivity(PermActivity.class,i).setup();return permissions.get();}
  void expectLearning(PermActivity a){
    Intent i=Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(i);assertEquals(RemoteButtonsActivity.class.getName(),i.getComponent().getClassName());assertTrue(i.getBooleanExtra("first",false));
    assertFalse(c().getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,true));assertTrue(a.isFinishing());
  }
  TextView find(View v,String text){if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){TextView t=find(g.getChildAt(n),text);if(t!=null)return t;}}return null;}
  @Test public void freshInstallWaitsForPermissionsThenDoneOpensLearningOnce(){
    Intent first=fresh();assertNull(Shadows.shadowOf(main.get()).getNextStartedActivity());
    PermActivity a=open(first);assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    BackendSetup.select(a,BackendHandoff.Mode.NORMAL);a.render();TextView done=find(a.list,"Done");assertNotNull(done);done.performClick();expectLearning(a);
    a.completeSetup();assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test public void setupModeCloseCanSkipPermissionsWithoutSkippingButtonDetection(){
    PermActivity a=open(fresh());TextView close=find(a.list,"Close");assertNotNull(close);close.performClick();expectLearning(a);
  }
  @Test public void backFromFirstSetupAlsoHandsOff(){PermActivity a=open(fresh());a.onBackPressed();expectLearning(a);}
  @Test public void recreationDoesNotLaunchEarlyOrLosePendingHandoff(){
    PermActivity a=open(fresh());permissions.recreate();a=permissions.get();assertNull(Shadows.shadowOf(a).getNextStartedActivity());a.completeSetup();expectLearning(a);
  }
  @Test public void ordinaryPermissionSettingsNeverRedirectEvenIfFirstSetupPending(){
    c().getSharedPreferences("onboarding",0).edit().putBoolean(PermActivity.BUTTON_SETUP_PENDING,true).commit();
    PermActivity a=open(new Intent(c(),PermActivity.class));a.completeSetup();assertNull(Shadows.shadowOf(a).getNextStartedActivity());assertTrue(c().getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,false));
  }
  @Test public void existingInstallBackendMigrationDoesNotBecomeFreshButtonSetup(){
    c().getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();
    main=Robolectric.buildActivity(MainActivity.class).setup();Intent i=Shadows.shadowOf(main.get()).getNextStartedActivity();assertNotNull(i);
    PermActivity a=open(i);a.completeSetup();assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test public void completionWithNoPendingFlowNeverRepeatsLearning(){
    PermActivity a=open(new Intent(c(),PermActivity.class).putExtra("first",true));a.completeSetup();assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test public void handoffDoesNotChangeSelectedBackendOrRequestNewPrivileges(){
    PermActivity a=open(fresh());BackendSetup.select(a,BackendHandoff.Mode.NORMAL);BackendHandoff.Snapshot before=BackendSetup.snapshot(a);
    a.completeSetup();expectLearning(a);BackendHandoff.Snapshot after=BackendSetup.snapshot(a);assertEquals(before.effective,after.effective);assertEquals(before.operation,after.operation);
  }
}
