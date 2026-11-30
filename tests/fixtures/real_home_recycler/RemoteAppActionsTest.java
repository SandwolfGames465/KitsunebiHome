package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.view.KeyEvent;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real production routing/storage/PackageManager fixture, not evidence of Fire TV key delivery. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class RemoteAppActionsTest {
  Application app;
  @Before public void before() {
    app=RuntimeEnvironment.getApplication(); RemoteMap.invalidate(); PlayerActivity.current=null;
  }
  void install(String p, boolean tv, String label) {
    ApplicationInfo ai=new ApplicationInfo(); ai.packageName=p; ai.enabled=true; ai.nonLocalizedLabel=label;
    PackageInfo pi=new PackageInfo(); pi.packageName=p; pi.applicationInfo=ai;
    Shadows.shadowOf(app.getPackageManager()).installPackage(pi);
    ActivityInfo activity=new ActivityInfo(); activity.name=p+".Launch"; activity.packageName=p;
    activity.applicationInfo=ai; activity.exported=true; activity.enabled=true;
    ResolveInfo ri=new ResolveInfo(); ri.activityInfo=activity;
    String category=tv?Intent.CATEGORY_LEANBACK_LAUNCHER:Intent.CATEGORY_LAUNCHER;
    Shadows.shadowOf(app.getPackageManager()).addResolveInfoForIntent(
      new Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(p),ri);
  }
  KeyEvent key(int action) { return new KeyEvent(100,101,action,KeyEvent.KEYCODE_UNKNOWN,0,0,5,771); }
  @Test public void newEntriesPreserveParallelArraysAndSystemDefaults() {
    assertEquals(RemoteMap.NAMES.length,RemoteMap.LABELS.length);
    assertEquals(RemoteMap.NAMES.length,RemoteMap.HELP.length);
    assertEquals(RemoteMap.NAMES.length,RemoteMap.DEF_CODE.length);
    assertEquals(RemoteMap.NAMES.length,RemoteMap.DEF_ON.length);
    assertEquals(RemoteMap.NAMES.length,RemoteMap.DEF_ACTION.length);
    for(String n:new String[]{"youtube","netflix","disney","paramount","prime_video","hulu"}) {
      assertFalse(RemoteMap.enabled(app,n)); assertEquals("system",RemoteMap.action(app,n));
    }
  }
  @Test public void rejectsIntentPayloadsAndMalformedPackages() {
    for(String a:new String[]{"app:","app: a.b","app:a..b","app:.a","app:a.","app:a/b",
      "app:a.b#Intent;end","app:a:b","app:1abc.def","intent:a.b","app:a.b?x","app:a\nb"}) {
      assertNull(a,RemoteAppActions.packageName(a)); assertFalse(RemoteActions.canHandle(app,a));
    }
    assertEquals("android",RemoteAppActions.packageName("app:android"));
    assertEquals("example.app_2",RemoteAppActions.packageName("app:example.app_2"));
  }
  @Test public void pickerChoicesAreSortedLaunchableAppsIncludingTvOnly() {
    install("fixture.tv",true,"Alpha"); install("fixture.phone",false,"Zulu");
    ApplicationInfo noUi=new ApplicationInfo();noUi.packageName="fixture.service";noUi.enabled=true;
    PackageInfo pi=new PackageInfo();pi.packageName=noUi.packageName;pi.applicationInfo=noUi;
    Shadows.shadowOf(app.getPackageManager()).installPackage(pi);
    java.util.List<RemoteAppActions.App> list=RemoteAppActions.apps(app);
    int tv=-1,phone=-1;
    for(int i=0;i<list.size();i++){
      if(list.get(i).packageName.equals("fixture.tv"))tv=i;
      if(list.get(i).packageName.equals("fixture.phone"))phone=i;
      assertNotEquals("fixture.service",list.get(i).packageName);
    }
    assertTrue(tv>=0);assertTrue(phone>tv);
  }
  @Test public void packageActionSurvivesRestartAndDoesNotChangeLearnedBindingOrEnableIt() throws Exception {
    install("fixture.tv",true,"TV");
    assertTrue(RemoteMap.learn(app,"prime_video",key(KeyEvent.ACTION_DOWN)));
    String before=RemoteMap.describe(app,"prime_video");
    RemoteMap.setAction(app,"prime_video","app:fixture.tv");
    assertFalse(RemoteMap.enabled(app,"prime_video"));
    assertEquals(before,RemoteMap.describe(app,"prime_video"));
    RemoteMap.invalidate();
    assertEquals("app:fixture.tv",RemoteMap.action(app,"prime_video"));
    assertEquals(before,RemoteMap.describe(app,"prime_video"));
    RemoteMap.setAction(app,"prime_video","choose_app"); // UI sentinel is never a persisted action.
    assertEquals("app:fixture.tv",RemoteMap.action(app,"prime_video"));
    RemoteMap.setAction(app,"prime_video","app:bad/pkg");
    assertEquals("app:fixture.tv",RemoteMap.action(app,"prime_video"));
    RemoteMap.setEnabled(app,"prime_video",true);
    assertTrue(RemoteActions.dispatch(app,key(KeyEvent.ACTION_DOWN)));
    assertNull(Shadows.shadowOf(app).getNextStartedActivity());
    assertTrue(RemoteActions.dispatch(app,key(KeyEvent.ACTION_UP)));
    Intent i=Shadows.shadowOf(app).getNextStartedActivity();
    assertNotNull(i);assertEquals("fixture.tv",i.getComponent().getPackageName());
    assertTrue((i.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
  }
  @Test public void canceledReleaseNeverLaunchesAndUnavailableAppFallsThroughWithoutErasingBinding() {
    install("fixture.phone",false,"Phone");
    RemoteMap.learn(app,"hulu",key(KeyEvent.ACTION_DOWN));
    RemoteMap.setEnabled(app,"hulu",true);RemoteMap.setAction(app,"hulu","app:fixture.phone");
    KeyEvent canceled=KeyEvent.changeFlags(key(KeyEvent.ACTION_UP),KeyEvent.FLAG_CANCELED);
    assertTrue(RemoteActions.dispatch(app,canceled));
    assertNull(Shadows.shadowOf(app).getNextStartedActivity());
    Shadows.shadowOf(app.getPackageManager()).removePackage("fixture.phone");
    assertFalse(RemoteActions.canHandle(app,"app:fixture.phone"));
    assertFalse(RemoteActions.dispatch(app,key(KeyEvent.ACTION_UP)));
    assertEquals("app:fixture.phone",RemoteMap.action(app,"hulu"));
    assertTrue(RemoteMap.configured(app,"hulu"));
    assertTrue(RemoteAppActions.label(app,"app:fixture.phone").contains("unavailable"));
  }
  @Test public void routingUsesThePackageNotAnyStaleCachedComponent() {
    install("fixture.tv",true,"TV");
    assertTrue(RemoteActions.canHandle(app,"app:fixture.tv"));
    RemoteActions.run(app,"app:fixture.tv");
    Intent i=Shadows.shadowOf(app).getNextStartedActivity();
    assertEquals("fixture.tv",i.getComponent().getPackageName());
    assertFalse(i.hasExtra("goHome"));assertFalse(i.hasExtra("openTab"));
  }
  @Test public void blockedOrDisabledLaunchDoesNotDismissOsdOrEraseThePackageAction() {
    install("fixture.phone",false,"Phone");
    Context blocked=new ContextWrapper(app) {
      @Override public void startActivity(Intent i) { throw new SecurityException("blocked by policy"); }
    };
    long before=org.robolectric.util.ReflectionHelpers.getStaticField(GlobalOsd.class,"returnGeneration");
    assertFalse(RemoteAppActions.launch(blocked,"app:fixture.phone"));
    long after=org.robolectric.util.ReflectionHelpers.getStaticField(GlobalOsd.class,"returnGeneration");
    assertEquals(before,after);
    RemoteMap.setAction(app,"hulu","app:fixture.phone");
    app.getPackageManager().setApplicationEnabledSetting("fixture.phone",PackageManager.COMPONENT_ENABLED_STATE_DISABLED,0);
    assertFalse(RemoteActions.canHandle(app,"app:fixture.phone"));
    assertEquals("app:fixture.phone",RemoteMap.action(app,"hulu"));
  }

}
