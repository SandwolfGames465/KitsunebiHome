package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.Intent;
import android.provider.Settings;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.robolectric.Shadows.shadowOf;

/** Global gear-key overlay through the real HomeKeyService.onKeyEvent under Robolectric API 28. Not Onn hardware proof. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class GlobalOsdTest {
  Application app; HomeKeyService svc; static long clock=1000;
  @Before public void before(){
    app=RuntimeEnvironment.getApplication(); GlobalOsd.dismiss();
    RemoteMap.invalidate();
    svc=Robolectric.setupService(HomeKeyService.class);
  }
  @After public void after(){ GlobalOsd.dismiss(); RemoteLearning.cancel(); }
  static KeyEvent k(int action,int code){ long t=clock+=10; return new KeyEvent(t,t,action,code,0); }
  boolean press(int code){ boolean d=svc.onKeyEvent(k(KeyEvent.ACTION_DOWN,code)); boolean u=svc.onKeyEvent(k(KeyEvent.ACTION_UP,code)); return d&&u; }
  void map(int code,String action){
    String name=code==KeyEvent.KEYCODE_SETTINGS?"settings":"down";
    RemoteMap.set(app,name,true,code); RemoteMap.setAction(app,name,action);
  }

  @Test public void withoutGrantFallsBackToLauncherOsdOnly(){
    ShadowSettings.setCanDrawOverlays(false);
    assertFalse(GlobalOsd.open(app)); assertFalse(GlobalOsd.visible());
    RemoteActions.run(svc,"settings");
    Intent i=shadowOf(app).getNextStartedActivity();
    assertNotNull(i); assertTrue(i.getBooleanExtra("showOsd",false)); assertFalse(GlobalOsd.visible());
  }
  @Test public void grantedOpensApplicationOverlayWithoutLaunchingActivity(){
    ShadowSettings.setCanDrawOverlays(true);
    RemoteActions.run(svc,"settings");
    assertTrue(GlobalOsd.visible()); assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void revokedPermissionDismissesOnNextKey(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    ShadowSettings.setCanDrawOverlays(false);
    svc.onKeyEvent(k(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
    assertFalse(GlobalOsd.visible());
  }
  @Test public void navigationKeysPassToOverlayNotMapping(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    map(KeyEvent.KEYCODE_DPAD_DOWN,"channel_down");
    assertFalse(svc.onKeyEvent(k(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
    assertFalse(svc.onKeyEvent(k(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN)));
    assertTrue(GlobalOsd.visible());
  }
  @Test public void gearKeyWhileVisibleSwallowedAndDoesNotReopenOrToggle(){
    ShadowSettings.setCanDrawOverlays(true); map(KeyEvent.KEYCODE_SETTINGS,"settings");
    assertTrue(press(KeyEvent.KEYCODE_SETTINGS));
    assertTrue(GlobalOsd.visible());
  }
  @Test public void gearKeyOpensWhenMappedAndGranted(){
    ShadowSettings.setCanDrawOverlays(true); map(KeyEvent.KEYCODE_SETTINGS,"settings");
    assertTrue(press(KeyEvent.KEYCODE_SETTINGS)); assertTrue(GlobalOsd.visible());
  }
  @Test public void learningHasPriorityAndDismissesOverlay(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    RemoteLearning.begin(new RemoteLearning.Listener(){ public void captured(KeyEvent e){} });
    assertTrue(svc.onKeyEvent(k(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));
    assertFalse(GlobalOsd.visible());
  }
  @Test public void unbindAndDestroyDismiss(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    svc.onUnbind(new Intent()); assertFalse(GlobalOsd.visible());
    assertTrue(GlobalOsd.open(app)); svc.onDestroy(); assertFalse(GlobalOsd.visible());
  }
  @Test public void noDuplicateWindowsAndReopenAfterBack(){
    ShadowSettings.setCanDrawOverlays(true);
    assertTrue(GlobalOsd.open(app)); assertTrue(GlobalOsd.open(app));
    GlobalOsd.dismiss(); assertFalse(GlobalOsd.visible());
    assertTrue(GlobalOsd.open(app));
  }
  @Test public void openWhileVisibleRevalidatesAndFallsBackWhenRevoked(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    ShadowSettings.setCanDrawOverlays(false);
    assertFalse(GlobalOsd.open(app)); assertFalse(GlobalOsd.visible());
    RemoteActions.run(svc,"settings");
    assertTrue(shadowOf(app).getNextStartedActivity().getBooleanExtra("showOsd",false));
  }
  static KeyEvent ev(int action,int code,int repeat){ long t=clock+=10; return new KeyEvent(t,t,action,code,repeat); }
  @Test public void panelBackDownSwallowedUpClosesOnceNoReopen(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    View p=GlobalOsd.panelForTest();
    assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0)));
    assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,1)));
    assertTrue(GlobalOsd.visible());
    assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0)));
    assertFalse(GlobalOsd.visible());
    assertNull(shadowOf(app).getNextStartedActivity());
    assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0))); // stray up: no reopen
    assertFalse(GlobalOsd.visible());
  }
  @Test public void escapeAndButtonBCloseOnUp(){
    ShadowSettings.setCanDrawOverlays(true);
    int[] codes={KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_BUTTON_B};
    for(int c:codes){
      assertTrue(GlobalOsd.open(app)); View p=GlobalOsd.panelForTest();
      assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_DOWN,c,0))); assertTrue(GlobalOsd.visible());
      assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_UP,c,0))); assertFalse("code "+c,GlobalOsd.visible());
    }
  }
  @Test public void gearRepeatsWhileVisibleNeverClose(){
    ShadowSettings.setCanDrawOverlays(true); map(KeyEvent.KEYCODE_SETTINGS,"settings");
    assertTrue(GlobalOsd.open(app));
    for(int r=0;r<4;r++) assertTrue(svc.onKeyEvent(ev(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_SETTINGS,r)));
    assertTrue(svc.onKeyEvent(ev(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_SETTINGS,0)));
    assertTrue(GlobalOsd.visible());
  }
  @Test public void blankScreenKeyOnlyRestoresAndNeverReachesOverlay() throws Exception {
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    final RemoteControl.Proc old=RemoteControl.proc;
    RemoteControl.proc=new RemoteControl.Proc(){
      public String cmdline(int pid){ return app.getPackageName()+":player"; }
      public int uid(int pid){ return 1000; } public int myUid(){ return 1000; } public int myPid(){ return 1; } };
    try {
      java.io.File dirf=app.getFilesDir(); dirf.mkdirs();
      java.nio.file.Files.write(new java.io.File(dirf,RemoteControl.MARKER).toPath(),"4242 1".getBytes());
      java.nio.file.Files.write(new java.io.File(dirf,RemoteControl.BLANK).toPath(),"4242".getBytes());
      assertTrue(RemoteControl.blankActive(app));
      long t=clock+=10;
      assertTrue(svc.onKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN,0)));
      assertTrue(svc.onKeyEvent(new KeyEvent(t,t+5,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN,0))); // tail consumed
    } finally { RemoteControl.proc=old; }
  }
  @Test @Config(qualifiers="w640dp-h360dp-land-hdpi") public void boundsFitLandscape240dpi(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    android.util.DisplayMetrics m=app.getResources().getDisplayMetrics();
    assertEquals(240,m.densityDpi); assertTrue(m.widthPixels>m.heightPixels);
    WindowManager.LayoutParams lp=GlobalOsd.paramsForTest();
    assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY-0,lp.type-(android.os.Build.VERSION.SDK_INT>=26?0:WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY-lp.type));
    assertTrue(lp.width<=(int)(m.widthPixels*0.92f)); assertTrue(lp.height<=(int)(m.heightPixels*0.85f));
    assertTrue(lp.width>0&&lp.height>0); assertEquals(Gravity.CENTER,lp.gravity);
    assertEquals(0,lp.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
  }
  ViewGroup body(){ return (ViewGroup)((ViewGroup)((ViewGroup)GlobalOsd.panelForTest()).getChildAt(1)).getChildAt(0); }
  @Test public void firstRowFocusedCenterSelectsSharedModelSectionAndDismisses(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    java.util.List<LauncherControls.MenuEntry> model=LauncherControls.topLevelModel(app);
    ViewGroup b=body(); assertEquals(model.size(),b.getChildCount());
    for(int i=0;i<model.size();i++) assertEquals(model.get(i).label,((android.widget.TextView)b.getChildAt(i)).getText().toString());
    assertTrue(b.getChildAt(0).isFocused());
    View p=b.getChildAt(0);
    assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0)));
    assertTrue(p.dispatchKeyEvent(ev(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0)));
    assertFalse(GlobalOsd.visible());
    Intent i=shadowOf(app).getNextStartedActivity();
    assertEquals(Settings.ACTION_SETTINGS,i.getAction());
  }
  @Test public void centerOnSecondRowOpensMainWithSectionExtra(){
    ShadowSettings.setCanDrawOverlays(true); assertTrue(GlobalOsd.open(app));
    String section=LauncherControls.topLevelModel(app).get(1).section;
    View row=body().getChildAt(1); row.requestFocus(); assertTrue(row.isFocused());
    View p=row;
    p.dispatchKeyEvent(ev(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
    p.dispatchKeyEvent(ev(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));
    assertFalse(GlobalOsd.visible());
    Intent i=shadowOf(app).getNextStartedActivity();
    assertEquals(MainActivity.class.getName(),i.getComponent().getClassName());
    assertEquals(section,i.getStringExtra(GlobalOsd.EXTRA_SECTION));
  }
  @Test public void sectionAllowlist(){
    assertTrue(GlobalOsd.allowedSection("softmod")); assertFalse(GlobalOsd.allowedSection("evil")); assertFalse(GlobalOsd.allowedSection(null));
  }
}
