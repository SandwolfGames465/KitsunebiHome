package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
public class OsdParentNavigationTest {
 Application app; HomeKeyService svc;
 @Before public void before(){app=RuntimeEnvironment.getApplication();GlobalOsd.dismiss();OsdDialog.dismissAll();HomeKeyService.instance=null;HomeKeyService.connected=false;MainActivity.foreground=null;PlayerActivity.current=null;app.getSharedPreferences("k",0).edit().clear().commit();svc=Robolectric.setupService(HomeKeyService.class);svc.onServiceConnected();ShadowSettings.setCanDrawOverlays(true);}
 @After public void after(){GlobalOsd.dismiss();OsdDialog.dismissAll();svc.onDestroy();}
 OsdDialog top(){assertFalse(OsdDialog.OPEN.isEmpty());OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);assertTrue(d.isShowing());assertEquals(OsdWindow.type(app),d.shownType);assertNull(shadowOf(app).getNextStartedActivity());assertNull(MainActivity.foreground);return d;}
 boolean click(View v,String prefix){if(v instanceof TextView && ((TextView)v).getText().toString().startsWith(prefix)&&v.isClickable()){v.performClick();return true;}if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(click(g.getChildAt(i),prefix))return true;}return false;}
 void row(String p){assertTrue("row "+p,click(top().getWindow().getDecorView(),p));}
 void global(String section){assertTrue(GlobalOsd.open(app));String label=null;for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(app))if(section.equals(e.section))label=e.label;assertNotNull(section,label);assertTrue(click(GlobalOsd.panelForTest(),label));top();}
 void pair(OsdDialog d,int key){assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key)));assertTrue(d.dispatchKeyEvent(new KeyEvent(0,0,KeyEvent.ACTION_DOWN,key,2)));assertTrue(d.isShowing());assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));}
 void tail(OsdDialog d,int key){assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));assertTrue(d.isShowing());}
 @Test public void everyAvailableInternalTopReturnsExactlyOnce(){for(boolean saw:new boolean[]{true,false}){ShadowSettings.setCanDrawOverlays(saw);for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(app)){if(e.section.equals("system")||e.section.equals("amlogic"))continue;for(int key:new int[]{4,97,111}){global(e.section);OsdDialog d=top();pair(d,key);assertTrue(e.section,GlobalOsd.visible());View p=GlobalOsd.panelForTest();assertTrue(p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));assertTrue(GlobalOsd.visible());p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());}}}}
 @Test public void liveChildrenReturnToExactParent(){for(boolean saw:new boolean[]{true,false})for(String row:new String[]{"Playlist slots","Network buffer","Guide channel order","Corner clock","Closed Captions"})for(int key:new int[]{4,97,111}){ShadowSettings.setCanDrawOverlays(saw);global("live");OsdDialog parent=top();row(row);pair(top(),key);assertSame(parent,top());tail(parent,key);pair(parent,key);assertTrue(GlobalOsd.visible());GlobalOsd.dismiss();}}
 @Test public void librariesAllKindsConfirmAndDefaultPaths(){for(boolean saw:new boolean[]{true,false})for(int i=0;i<4;i++){ShadowSettings.setCanDrawOverlays(saw);app.getSharedPreferences("k",0).edit().putString("lib_"+LibrarySettings.KINDS[i],"content://test/source\tSaved source").commit();global("libraries");OsdDialog root=top();row(LibrarySettings.NAMES[i]);OsdDialog library=top();row("Saved source");pair(top(),4);assertSame(library,top());row("Saved source");top().getButton(-2).performClick();assertSame(library,top());assertTrue(app.getSharedPreferences("k",0).getString("lib_"+LibrarySettings.KINDS[i],"").contains("Saved"));top().getButton(-3).performClick();pair(top(),97);assertSame(library,top());pair(library,111);assertSame(root,top());pair(root,4);GlobalOsd.dismiss();}}
 @Test public void generalNestedCustomAndDataMenus(){for(boolean saw:new boolean[]{true,false})for(String child:new String[]{"Permissions","Remote buttons","Data usage widget","About / version"}){ShadowSettings.setCanDrawOverlays(saw);global("general");OsdDialog general=top();row(child);OsdDialog nested=top();if(child.equals("Data usage widget")){for(String pick:new String[]{"Period","Billing cycle"}){row(pick);pair(top(),4);assertSame(nested,top());}}if(child.equals("Remote buttons")){row("Remote artwork");pair(top(),97);assertSame(nested,top());row("Action:");pair(top(),111);assertSame(nested,top());}if(child.startsWith("About")){top().getButton(-3).performClick();pair(top(),4);assertSame(nested,top());}pair(nested,4);assertSame(general,top());pair(general,4);GlobalOsd.dismiss();}}
 @Test public void tabsNestedAndReplacementDoesNotGrow(){for(boolean saw:new boolean[]{true,false}){ShadowSettings.setCanDrawOverlays(saw);global("tabs");OsdDialog tabs=top();row("Dock columns");pair(top(),97);assertSame(tabs,top());row("Remove or reorder");OsdDialog manage=top();top().body.getChildAt(0).performClick();pair(top(),111);assertSame(manage,top());pair(manage,4);assertSame(tabs,top());OsdDialog.dismissAll();GlobalOsd.dismiss();global("libraries");OsdDialog libs=top();row("Video files");for(int n=0;n<4;n++)row(n%2==0?"Disable default":"Enable default");pair(top(),4);assertSame(libs,top());pair(libs,4);GlobalOsd.dismiss();}}
 @Test public void rootsActionsAndTeardownNeverReplay(){for(boolean saw:new boolean[]{true,false}){ShadowSettings.setCanDrawOverlays(saw);app.getSharedPreferences("k",0).edit().putBoolean("debugOverlay",false).commit();CaptionSettings.show(app);pair(top(),4);assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());global("general");row("Debug overlay");assertTrue(app.getSharedPreferences("k",0).getBoolean("debugOverlay",false));assertTrue(OsdDialog.OPEN.isEmpty());assertFalse(GlobalOsd.visible());global("libraries");OsdDialog stale=top();OsdDialog.dismissAll();stale.onBackPressed();assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());global("live");stale=top();GlobalOsd.dismiss();OsdDialog.dismissAll();stale.onBackPressed();assertFalse(GlobalOsd.visible());}}
 @Test public void permissionLossAndServiceTeardownCannotReopen(){global("live");row("Network buffer");OsdDialog stale=top();ShadowSettings.setCanDrawOverlays(false);svc.onUnbind(new Intent());stale.onBackPressed();assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());ShadowSettings.setCanDrawOverlays(true);stale.onBackPressed();assertFalse(GlobalOsd.visible());}

 @Test public void conditionalSoftmodTvClockWidgetsAndCustomAdb() {
  shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
  android.content.pm.ResolveInfo info=new android.content.pm.ResolveInfo();info.activityInfo=new android.content.pm.ActivityInfo();info.activityInfo.packageName="widgets";info.activityInfo.name="Picker";
  shadowOf(app.getPackageManager()).setSystemFeature("android.software.app_widgets",true);
  shadowOf(app.getPackageManager()).addResolveInfoForIntent(new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_PICK),info);
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);
   global("softmod");OsdDialog soft=top();row(AdbLoopback.LABEL);top().getButton(-1).performClick();assertSame(soft,top());pair(soft,4);GlobalOsd.dismiss();
   global("general");OsdDialog general=top();row("Permissions");OsdDialog permissions=top();row(AdbLoopback.LABEL);pair(top(),97);assertSame(permissions,top());pair(permissions,4);assertSame(general,top());
   app.getSharedPreferences("k",0).edit().putString("homew","19").commit();row("Widgets");OsdDialog widgets=top();row("Remove, resize");OsdDialog manage=top();row("Home");pair(top(),97);assertSame(manage,top());pair(manage,4);assertSame(widgets,top());row("Search bar widget");pair(top(),4);assertSame(widgets,top());pair(widgets,4);assertSame(general,top());pair(general,4);GlobalOsd.dismiss();
   shadowOf(app.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK,true);
   global("general");general=top();row("Clock format:");pair(top(),111);assertSame(general,top());pair(general,4);GlobalOsd.dismiss();shadowOf(app.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK,false);
  }
 }
 @Test public void directRootsNeverAdoptUnrelatedOpenDialogs() {
  global("live");OsdDialog live=top();CaptionSettings.show(new ContextWrapper(app));pair(top(),4);assertSame(live,top());assertFalse(GlobalOsd.visible());pair(live,4);GlobalOsd.dismiss();
 }
 @Test public void explicitDismissAndCanceledKeyDoNotNavigate() {
  global("libraries");OsdDialog d=top();d.dispatchKeyEvent(new KeyEvent(0,0,0,4,0));d.dispatchKeyEvent(new KeyEvent(0,0,1,4,0,0,0,0,KeyEvent.FLAG_CANCELED));assertSame(d,top());d.dismiss();assertTrue(OsdDialog.OPEN.isEmpty());assertFalse(GlobalOsd.visible());d.onBackPressed();assertFalse(GlobalOsd.visible());
 }
 @Test public void filesNestedConfirmationsAndAsyncDestinationOwnParent() throws Exception {
  MainActivity a=Robolectric.buildActivity(MainActivity.class).get();a.sp=app.getSharedPreferences("k",0);
  FilesPage files=new FilesPage(a);java.io.File f=new java.io.File(android.os.Environment.getExternalStorageDirectory(),"nav-test.mp4");f.getParentFile().mkdirs();f.createNewFile();FileOps.Entry entry=new FileOps.Entry(f,false,0,0,false);
  java.lang.reflect.Method menu=FilesPage.class.getDeclaredMethod("menu",FileOps.Entry.class);menu.setAccessible(true);
  for(String choice:new String[]{"Rename","Delete","Add to Libraries","Copy to","Move to"}) {
   menu.invoke(files,entry);OsdDialog root=top();row(choice);
   if(choice.endsWith("to")) {
    java.lang.reflect.Field io=FilesPage.class.getDeclaredField("IO");io.setAccessible(true);((java.util.concurrent.ExecutorService)io.get(null)).submit(new Runnable(){public void run(){}}).get();shadowOf(android.os.Looper.getMainLooper()).idle();
   }
   pair(top(),4);assertSame(root,top());pair(root,4);assertTrue(OsdDialog.OPEN.isEmpty());assertFalse(GlobalOsd.visible());
  }
  files.detach();f.delete();
 }

 @Test public void favoritesDefaultFoldersAndDataIpReturnWithoutActions() {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);
   LiveData.Channel channel=new LiveData.Channel();channel.id="nav";channel.name="Navigation fixture";channel.url="https://invalid.example/nav";synchronized(LiveData.channels){LiveData.channels.clear();LiveData.channels.add(channel);}
   global("live");OsdDialog live=top();row("Favorites");pair(top(),4);assertSame(live,top());pair(live,4);GlobalOsd.dismiss();
   global("libraries");OsdDialog libs=top();row("Kitsunebi default folders");OsdDialog defaults=top();top().getButton(-3).performClick();pair(top(),97);assertSame(defaults,top());pair(defaults,4);assertSame(libs,top());pair(libs,4);GlobalOsd.dismiss();
   global("general");row("Data usage widget");OsdDialog data=top();row("Show IP");pair(top(),111);assertSame(data,top());pair(data,4);pair(top(),4);GlobalOsd.dismiss();
  }
 }

 @Test public void successfulSourceRemovalRefreshesWithoutAddingDepth() {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);
   app.getSharedPreferences("k",0).edit().putString("lib_video","content://test/remove\tRemove fixture").commit();
   global("libraries");OsdDialog libs=top();row("Video files");OsdDialog old=top();row("Remove fixture");top().getButton(-1).performClick();
   assertEquals("",app.getSharedPreferences("k",0).getString("lib_video","missing"));
   assertNotSame(old,top());assertFalse(click(top().getWindow().getDecorView(),"Remove fixture"));
   pair(top(),4);assertSame(libs,top());pair(libs,4);GlobalOsd.dismiss();
  }
 }
}
