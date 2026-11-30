package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import java.io.IOException;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowApplication;

/** Real Service, Activity, receiver and Intent behavior under Robolectric API 28. Not hardware tests. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome") @LooperMode(LooperMode.Mode.PAUSED)
public class RemoteRobolectricTest {
  Application app; ComponentName appMe;
  RemoteControl.Proc savedProc; int fakeUid=10001; String fakeCmd;
  @Before public void before(){
    app=RuntimeEnvironment.getApplication(); appMe=new ComponentName(app,HomeKeyService.class);
    RemoteMap.invalidate(); RemoteLearning.cancel(); HomeKeyService.connected=false; PlayerActivity.current=null;
    savedProc=RemoteControl.proc; fakeCmd=app.getPackageName()+":player";
    RemoteControl.proc=new RemoteControl.Proc(){
      public String cmdline(int pid) throws IOException { if(fakeCmd==null) throw new IOException("gone"); return fakeCmd; }
      public int uid(int pid){ return fakeUid; } public int myUid(){ return 10001; } public int myPid(){ return 4242; } };
  }
  @After public void after(){ RemoteControl.proc=savedProc; RemoteLearning.cancel(); }
  static KeyEvent key(int action,int code,int scan,int dev,long down){ return new KeyEvent(down,down+5,action,code,0,0,dev,scan); }
  HomeKeyService service(){ return Robolectric.buildService(HomeKeyService.class).create().get(); }

  @Test public void enabledParsesShortLongMalformedAndSubstrings(){
    String pkg="com.android.cts.kitsunebihome"; ComponentName me=new ComponentName(pkg,HomeKeyService.class.getName());
    assertTrue(HomeKeyService.listed(pkg+"/"+HomeKeyService.class.getName(),me));
    assertTrue(HomeKeyService.listed(pkg+"/.HomeKeyService",me));
    assertTrue(HomeKeyService.listed("a.b/.C:"+pkg+"/.HomeKeyService:x.y/z.W",me));
    assertFalse(HomeKeyService.listed(null,me)); assertFalse(HomeKeyService.listed("",me));
    assertFalse(HomeKeyService.listed("::garbage:/:x",me));
    assertFalse(HomeKeyService.listed("other.pkg/"+pkg+".HomeKeyService",me));
    assertFalse(HomeKeyService.listed(pkg+"/.HomeKeyServiceX",me));
    assertFalse(HomeKeyService.listed("x"+pkg+"/.HomeKeyService",me));
    Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,appMe.flattenToString());
    assertTrue(HomeKeyService.enabled(app));
    Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"other/.HomeKeyService");
    assertFalse(HomeKeyService.enabled(app));
  }
  @Test public void connectionFlagFollowsLifecycle(){
    Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"");
    HomeKeyService s=service(); assertFalse(HomeKeyService.enabled(app));
    s.onServiceConnected(); assertTrue(HomeKeyService.connected); assertTrue(HomeKeyService.enabled(app));
    s.onUnbind(new Intent()); assertFalse(HomeKeyService.connected); assertFalse(HomeKeyService.enabled(app));
    s.onServiceConnected(); assertTrue(HomeKeyService.connected);
    s.onDestroy(); assertFalse(HomeKeyService.connected);
  }
  @Test public void learningCapturesUnknownKeyScanAndDeviceThenSwallowsTail(){
    HomeKeyService s=service(); final KeyEvent[] got=new KeyEvent[1]; int[] n={0};
    RemoteLearning.begin(new RemoteLearning.Listener(){ public void captured(KeyEvent e){ got[0]=e; n[0]++; } });
    assertTrue(s.onKeyEvent(key(KeyEvent.ACTION_DOWN,0,77,5,1000)));
    assertNotNull(got[0]); assertEquals(0,got[0].getKeyCode()); assertEquals(77,got[0].getScanCode()); assertEquals(5,got[0].getDeviceId());
    assertFalse(RemoteLearning.active());
    assertTrue("repeat swallowed",s.onKeyEvent(key(KeyEvent.ACTION_DOWN,0,77,5,1000)));
    assertTrue("up swallowed",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,77,5,1000)));
    assertFalse("tail ends after up",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,77,5,1000)));
    assertEquals(1,n[0]);
    assertFalse("other keys not swallowed",s.onKeyEvent(key(KeyEvent.ACTION_DOWN,29,30,5,2000)));
  }
  @Test public void learnedUnknownKeyRunsInputsFromUnfocusedServiceOnlyForThatDevice(){
    HomeKeyService s=service();
    assertTrue(RemoteMap.learn(app,"inputs",key(KeyEvent.ACTION_DOWN,0,77,5,1))); RemoteMap.setEnabled(app,"inputs",true);
    assertTrue(s.onKeyEvent(key(KeyEvent.ACTION_DOWN,0,77,5,10)));
    assertNull("nothing runs on down",Shadows.shadowOf(app).getNextStartedActivity());
    assertTrue(s.onKeyEvent(key(KeyEvent.ACTION_UP,0,77,5,10)));
    Intent i=Shadows.shadowOf(app).getNextStartedActivity();
    assertNotNull(i); assertTrue(i.getBooleanExtra("showInputs",false));
    assertEquals(MainActivity.class.getName(),i.getComponent().getClassName());
    assertFalse("other device not consumed",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,77,6,20)));
  }
  @Test public void learnedKeyIsFreshAfterAnotherProcessWritesTheFile(){
    HomeKeyService s=service();
    assertFalse(s.onKeyEvent(key(KeyEvent.ACTION_UP,0,88,3,1)));
    RemoteMap.learn(app,"guide",key(KeyEvent.ACTION_DOWN,0,88,3,1)); RemoteMap.setEnabled(app,"guide",true);
    RemoteMap.cache=null;
    assertTrue(s.onKeyEvent(key(KeyEvent.ACTION_UP,0,88,3,2)));
    Intent i=Shadows.shadowOf(app).getNextStartedActivity(); assertEquals("livetv",i.getStringExtra("openTab"));
  }
  void markerFor(String t){ RemoteControl.writeMarker(app,t); }
  @Test public void channelKeyReachesPlayerProcessThroughPermissionBroadcastOnly(){
    HomeKeyService s=service();
    assertTrue(RemoteMap.learn(app,"channel_up",key(KeyEvent.ACTION_DOWN,0,66,2,1))); RemoteMap.setEnabled(app,"channel_up",true);
    assertFalse("no player: falls to system",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,66,2,10)));
    assertTrue(Shadows.shadowOf(app).getBroadcastIntents().isEmpty());
    markerFor("4242 1");
    assertTrue(s.onKeyEvent(key(KeyEvent.ACTION_DOWN,0,66,2,20)));
    assertTrue(Shadows.shadowOf(app).getBroadcastIntents().isEmpty());
    assertTrue(s.onKeyEvent(key(KeyEvent.ACTION_UP,0,66,2,20)));
    java.util.List<Intent> sent=Shadows.shadowOf(app).getBroadcastIntents(); assertEquals(1,sent.size());
    assertEquals(RemoteControl.BROADCAST,sent.get(0).getAction()); assertEquals(app.getPackageName(),sent.get(0).getPackage());
    assertEquals("channel_up",sent.get(0).getStringExtra("action"));
    assertNull("player never auto-launched",Shadows.shadowOf(app).getNextStartedActivity());
    markerFor("4242 0"); Shadows.shadowOf(app).clearBroadcastIntents();
    assertFalse("non-live player cannot channel",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,66,2,30)));
    markerFor("4242 1"); fakeUid=1; assertFalse("foreign uid",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,66,2,40)));
    fakeUid=10001; fakeCmd=app.getPackageName(); assertFalse("main process name",s.onKeyEvent(key(KeyEvent.ACTION_UP,0,66,2,50)));
    assertTrue(Shadows.shadowOf(app).getBroadcastIntents().isEmpty());
  }
  @Test public void blankScreenTurnsAnyPrivateCommandIntoUnblankOnly(){
    final java.util.List<String> ran=new java.util.ArrayList<String>(); final boolean[] blank={true};
    RemoteControl.Target t=new RemoteControl.Target(){ public boolean live(){return true;} public boolean blank(){return blank[0];} public void run(String a){ran.add(a);} };
    Intent up=new Intent(RemoteControl.BROADCAST).putExtra("action","channel_up");
    assertTrue(RemoteControl.handle(up,t)); assertEquals(java.util.Arrays.asList("unblank"),ran);
    blank[0]=false; assertTrue(RemoteControl.handle(up,t)); assertEquals(java.util.Arrays.asList("unblank","channel_up"),ran);
  }
  @Test public void receiverLifecycleAndMarkerOwnership(){
    final String[] ran={null};
    BroadcastReceiver r=new BroadcastReceiver(){ public void onReceive(Context c,Intent i){
      RemoteControl.handle(i,new RemoteControl.Target(){ public boolean live(){return true;} public boolean blank(){return false;} public void run(String a){ran[0]=a;} }); } };
    RemoteControl.register(app,r,null,true);
    boolean found=false; for(ShadowApplication.Wrapper w:Shadows.shadowOf(app).getRegisteredReceivers()) if(w.getBroadcastReceiver()==r){ found=true; assertEquals(RemoteControl.PERMISSION,w.broadcastPermission); }
    assertTrue(found);
    assertTrue(RemoteControl.playerAvailable(app,"info"));
    r.onReceive(app,new Intent(RemoteControl.BROADCAST).putExtra("action","channel_down")); assertEquals("channel_down",ran[0]);
    ran[0]=null; r.onReceive(app,new Intent(RemoteControl.BROADCAST).putExtra("action","home")); assertNull(ran[0]);
    markerFor("9999 1"); RemoteControl.unregister(app,r);
    assertTrue("newer marker survives older unregister",new java.io.File(app.getFilesDir(),"player_control.txt").exists());
    for(ShadowApplication.Wrapper w:Shadows.shadowOf(app).getRegisteredReceivers()) assertNotSame(r,w.getBroadcastReceiver());
    RemoteControl.register(app,r,null,true); RemoteControl.unregister(app,r);
    assertFalse(new java.io.File(app.getFilesDir(),"player_control.txt").exists());
  }

  // ---- uninstall flow ----
  static class Fake implements Uninstall.Launcher {
    boolean resolves=true; RuntimeException deleteFails; RuntimeException detailsFails; java.util.List<Intent> started=new java.util.ArrayList<Intent>();
    public boolean resolves(Intent i){ return resolves; }
    public void start(Intent i){ started.add(i); if(Intent.ACTION_DELETE.equals(i.getAction())&&deleteFails!=null) throw deleteFails; if(!Intent.ACTION_DELETE.equals(i.getAction())&&detailsFails!=null) throw detailsFails; }
  }
  @Test public void uninstallSuccessUsesDeleteWithPackageUriAndNewTask(){
    Fake f=new Fake(); assertEquals(Uninstall.DELETE,Uninstall.request(f,"x.y"));
    assertEquals(1,f.started.size()); Intent i=f.started.get(0);
    assertEquals(Intent.ACTION_DELETE,i.getAction()); assertEquals("package:x.y",i.getData().toString());
    assertTrue((i.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
  }
  @Test public void uninstallFallsBackToDetailsWhenUnresolvedOrDeleteThrows(){
    Fake f=new Fake(); f.resolves=false; assertEquals(Uninstall.DETAILS,Uninstall.request(f,"x.y"));
    assertEquals(1,f.started.size()); assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,f.started.get(0).getAction());
    assertEquals("package:x.y",f.started.get(0).getData().toString()); assertTrue((f.started.get(0).getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
    f=new Fake(); f.deleteFails=new ActivityNotFoundException(); assertEquals(Uninstall.DETAILS,Uninstall.request(f,"x.y")); assertEquals(2,f.started.size());
    f=new Fake(); f.deleteFails=new SecurityException(); assertEquals(Uninstall.DETAILS,Uninstall.request(f,"x.y")); assertEquals(2,f.started.size());
  }
  @Test public void uninstallReportsFailureOnlyAfterBothAreTried(){
    Fake f=new Fake(); f.deleteFails=new ActivityNotFoundException(); f.detailsFails=new ActivityNotFoundException();
    assertEquals(Uninstall.FAILED,Uninstall.request(f,"x.y")); assertEquals(2,f.started.size());
    f=new Fake(); f.resolves=false; f.detailsFails=new SecurityException(); assertEquals(Uninstall.FAILED,Uninstall.request(f,"x.y")); assertEquals(1,f.started.size());
  }

  // ---- real MainActivity lifecycle ----
  @Test public void packageRemovedWhileStoppedRefreshesOnResumeAndKeepsPins(){
    app.getSharedPreferences("k",0).edit().putString("homeApps","gone.pkg").putBoolean("permOnboarded",true).putBoolean("dataHidden",true).putString("tabs","home,apps").putBoolean("tabsCustomized",true).apply();
    PackageManager pm=app.getPackageManager(); Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    ApplicationInfo ai=new ApplicationInfo(); ai.packageName="gone.pkg"; ai.name="gone.pkg"; ai.nonLocalizedLabel="gone";
    PackageInfo pi=new PackageInfo(); pi.packageName="gone.pkg"; pi.applicationInfo=ai; Shadows.shadowOf(pm).installPackage(pi);
    ResolveInfo ri=new ResolveInfo(); ri.activityInfo=new ActivityInfo(); ri.activityInfo.packageName="gone.pkg"; ri.activityInfo.name="gone.Main"; ri.activityInfo.applicationInfo=ai;
    Shadows.shadowOf(pm).addResolveInfoForIntent(launcher,ri);
    org.robolectric.android.controller.ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup().visible();
    MainActivity a=c.get(); assertTrue(has(a,"gone.pkg")); assertNotNull(a.removedReceiver);
    c.pause().stop(); assertNotNull("receiver survives stop",a.removedReceiver);
    Shadows.shadowOf(pm).removeResolveInfosForIntent(launcher,"gone.pkg"); Shadows.shadowOf(pm).deletePackage("gone.pkg");
    app.sendBroadcast(new Intent(Intent.ACTION_PACKAGE_REMOVED,android.net.Uri.parse("package:gone.pkg")));
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertTrue("deferred while stopped",a.appsDirty); assertTrue(has(a,"gone.pkg"));
    c.start().resume(); Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertFalse(a.appsDirty); assertFalse("list refreshed on resume",has(a,"gone.pkg"));
    assertEquals("pins untouched","gone.pkg",a.sp.getString("homeApps",""));
    Intent replacing=new Intent(Intent.ACTION_PACKAGE_REMOVED,android.net.Uri.parse("package:x")).putExtra(Intent.EXTRA_REPLACING,true);
    assertFalse(MainActivity.shouldRefreshRemoved(replacing)); a.onPackageRemoved(replacing); assertFalse(a.appsDirty);
    app.sendBroadcast(new Intent(Intent.ACTION_PACKAGE_REMOVED,android.net.Uri.parse("package:other"))); Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertFalse("foreground refresh is immediate",a.appsDirty);
    c.pause().stop().destroy(); assertNull("unregistered on destroy",a.removedReceiver);
  }
  static boolean has(MainActivity a,String pkg){ for(ApplicationInfo i:a.allApps) if(pkg.equals(i.packageName)) return true; return false; }
}
