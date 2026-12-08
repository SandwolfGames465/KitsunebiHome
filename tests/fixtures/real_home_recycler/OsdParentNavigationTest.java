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
 void dismiss(){OsdDialog.dismissAll();GlobalOsd.dismiss();}
 @Before public void before(){app=RuntimeEnvironment.getApplication();dismiss();OsdDialog.dismissAll();HomeKeyService.instance=null;HomeKeyService.connected=false;MainActivity.foreground=null;PlayerActivity.current=null;app.getSharedPreferences("k",0).edit().clear().commit();svc=Robolectric.setupService(HomeKeyService.class);svc.onServiceConnected();ShadowSettings.setCanDrawOverlays(true);}
 @After public void after(){dismiss();OsdDialog.dismissAll();svc.onDestroy();}
 OsdDialog top(){assertFalse(OsdDialog.OPEN.isEmpty());OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);assertTrue(d.isShowing());assertEquals(OsdWindow.type(app),d.shownType);assertNull(shadowOf(app).getNextStartedActivity());assertNull(MainActivity.foreground);return d;}
 boolean click(View v,String prefix){if(v instanceof TextView && ((TextView)v).getText().toString().startsWith(prefix)&&v.isClickable()){v.performClick();return true;}if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(click(g.getChildAt(i),prefix))return true;}return false;}
 View rowView(View v,String text){if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View r=rowView(g.getChildAt(i),text);if(r!=null)return r;}}return null;}
 void row(String p){assertTrue("row "+p,click(top().getWindow().getDecorView(),p));}
 void global(String section){OsdDialog.dismissAll();assertTrue(GlobalOsd.open(app));String label=null;for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(app))if(section.equals(e.section))label=e.label;
  if(label!=null){assertTrue(click(GlobalOsd.panelForTest(),label));}
  else {assertTrue(click(GlobalOsd.panelForTest(),"Kitsunebi Settings"));label=null;for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(app))if(section.equals(e.section))label=e.label;assertNotNull(section,label);row(label);}
  top();}
 void pair(OsdDialog d,int key){assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key)));assertTrue(d.dispatchKeyEvent(new KeyEvent(0,0,KeyEvent.ACTION_DOWN,key,2)));assertTrue(d.isShowing());assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));}
 void tail(OsdDialog d,int key){assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));assertTrue(d.isShowing());}
 @Test public void everyAvailableInternalTopReturnsExactlyOnce(){for(boolean saw:new boolean[]{true,false}){ShadowSettings.setCanDrawOverlays(saw);for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(app)){if(e.section.equals("system")||e.section.equals("amlogic"))continue;for(int key:new int[]{4,97,111}){global(e.section);OsdDialog d=top();pair(d,key);assertTrue(e.section,GlobalOsd.visible());View p=GlobalOsd.panelForTest();assertTrue(p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));assertTrue(GlobalOsd.visible());p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());}}}}
 @Test public void liveChildrenReturnToExactParent(){for(boolean saw:new boolean[]{true,false})for(String row:new String[]{"Playlist slots","Network buffer","Guide channel order","Corner clock","Closed Captions"})for(int key:new int[]{4,97,111}){ShadowSettings.setCanDrawOverlays(saw);global("live");OsdDialog parent=top();row(row);pair(top(),key);assertSame(parent,top());tail(parent,key);pair(parent,key);assertNotNull(rowView(top().body,"General Settings"));pair(top(),key);assertTrue(GlobalOsd.visible());dismiss();}}
 @Test public void librariesAllKindsConfirmAndDefaultPaths(){for(boolean saw:new boolean[]{true,false})for(int i=0;i<4;i++){ShadowSettings.setCanDrawOverlays(saw);app.getSharedPreferences("k",0).edit().putString("lib_"+LibrarySettings.KINDS[i],"content://test/source\tSaved source").commit();global("libraries");OsdDialog root=top();row(LibrarySettings.NAMES[i]);OsdDialog library=top();row("Saved source");pair(top(),4);assertSame(library,top());row("Saved source");top().getButton(-2).performClick();assertSame(library,top());assertTrue(app.getSharedPreferences("k",0).getString("lib_"+LibrarySettings.KINDS[i],"").contains("Saved"));top().getButton(-3).performClick();pair(top(),97);assertSame(library,top());pair(library,111);assertSame(root,top());pair(root,4);dismiss();}}
 @Test public void generalNestedCustomAndDataMenus(){for(boolean saw:new boolean[]{true,false})for(String child:new String[]{"Permissions","Remote buttons","Data usage widget","About / version"}){ShadowSettings.setCanDrawOverlays(saw);global("general");OsdDialog general=top();row(child);OsdDialog nested=top();if(child.equals("Data usage widget")){for(String pick:new String[]{"Period","Billing cycle"}){row(pick);pair(top(),4);assertSame(nested,top());}}if(child.equals("Remote buttons")){row("Remote artwork");pair(top(),97);assertSame(nested,top());row("Action:");pair(top(),111);assertSame(nested,top());}if(child.startsWith("About")){top().getButton(-3).performClick();pair(top(),4);assertSame(nested,top());}pair(nested,4);assertSame(general,top());pair(general,4);dismiss();}}
 @Test public void tabsNestedAndReplacementDoesNotGrow(){for(boolean saw:new boolean[]{true,false}){ShadowSettings.setCanDrawOverlays(saw);global("tabs");OsdDialog tabs=top();row("Dock columns");pair(top(),97);assertSame(tabs,top());row("Remove or reorder");OsdDialog manage=top();top().body.getChildAt(0).performClick();pair(top(),111);assertSame(manage,top());pair(manage,4);assertSame(tabs,top());OsdDialog.dismissAll();dismiss();global("libraries");OsdDialog libs=top();row("Video files");for(int n=0;n<4;n++)row(n%2==0?"Disable default":"Enable default");pair(top(),4);assertSame(libs,top());pair(libs,4);dismiss();}}
 @Test public void rootsActionsAndTeardownNeverReplay(){for(boolean saw:new boolean[]{true,false}){ShadowSettings.setCanDrawOverlays(saw);app.getSharedPreferences("k",0).edit().putBoolean("debugOverlay",false).commit();CaptionSettings.show(app);pair(top(),4);assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());global("general");row("Debug overlay");assertTrue(app.getSharedPreferences("k",0).getBoolean("debugOverlay",false));assertTrue(OsdDialog.OPEN.isEmpty());assertFalse(GlobalOsd.visible());global("libraries");OsdDialog stale=top();OsdDialog.dismissAll();stale.onBackPressed();assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());global("live");stale=top();dismiss();OsdDialog.dismissAll();stale.onBackPressed();assertFalse(GlobalOsd.visible());}}
 @Test public void permissionLossAndServiceTeardownCannotReopen(){global("live");row("Network buffer");OsdDialog stale=top();ShadowSettings.setCanDrawOverlays(false);svc.onUnbind(new Intent());stale.onBackPressed();assertFalse(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());ShadowSettings.setCanDrawOverlays(true);stale.onBackPressed();assertFalse(GlobalOsd.visible());}

 @Test public void conditionalSoftmodTvClockWidgetsAndCustomAdb() {
  shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
  android.content.pm.ResolveInfo info=new android.content.pm.ResolveInfo();info.activityInfo=new android.content.pm.ActivityInfo();info.activityInfo.packageName="widgets";info.activityInfo.name="Picker";
  shadowOf(app.getPackageManager()).setSystemFeature("android.software.app_widgets",true);
  shadowOf(app.getPackageManager()).addResolveInfoForIntent(new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_PICK),info);
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);
   global("softmod");OsdDialog soft=top();row(AdbLoopback.LABEL);top().getButton(-1).performClick();assertSame(soft,top());pair(soft,4);dismiss();
   global("general");OsdDialog general=top();row("Permissions");OsdDialog permissions=top();row(AdbLoopback.LABEL);pair(top(),97);assertSame(permissions,top());pair(permissions,4);assertSame(general,top());
   app.getSharedPreferences("k",0).edit().putString("homew","19").commit();row("Widgets");OsdDialog widgets=top();row("Remove, resize");OsdDialog manage=top();row("Home");pair(top(),97);assertSame(manage,top());pair(manage,4);assertSame(widgets,top());row("Search bar widget");pair(top(),4);assertSame(widgets,top());pair(widgets,4);assertSame(general,top());pair(general,4);dismiss();
   shadowOf(app.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK,true);
   global("general");general=top();row("Clock format:");pair(top(),111);assertSame(general,top());pair(general,4);dismiss();shadowOf(app.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK,false);
  }
 }
 @Test public void directRootsNeverAdoptUnrelatedOpenDialogs() {
  global("live");OsdDialog live=top();CaptionSettings.show(new ContextWrapper(app));pair(top(),4);assertSame(live,top());assertFalse(GlobalOsd.visible());pair(live,4);dismiss();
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
   global("live");OsdDialog live=top();row("Favorites");pair(top(),4);assertSame(live,top());pair(live,4);dismiss();
   global("libraries");OsdDialog libs=top();row("Kitsunebi default folders");OsdDialog defaults=top();top().getButton(-3).performClick();pair(top(),97);assertSame(defaults,top());pair(defaults,4);assertSame(libs,top());pair(libs,4);dismiss();
   global("general");row("Data usage widget");OsdDialog data=top();row("Show IP");pair(top(),111);assertSame(data,top());pair(data,4);pair(top(),4);dismiss();
  }
 }

 @Test public void successfulSourceRemovalRefreshesWithoutAddingDepth() {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);
   app.getSharedPreferences("k",0).edit().putString("lib_video","content://test/remove\tRemove fixture").commit();
   global("libraries");OsdDialog libs=top();row("Video files");OsdDialog old=top();row("Remove fixture");top().getButton(-1).performClick();
   assertEquals("",app.getSharedPreferences("k",0).getString("lib_video","missing"));
   assertNotSame(old,top());assertFalse(click(top().getWindow().getDecorView(),"Remove fixture"));
   pair(top(),4);assertSame(libs,top());pair(libs,4);dismiss();
  }
 }
 public static class BareMain extends MainActivity {
  @Override public void select(String s) { cur=s; }
  @Override void refreshTabs() {}
 }
 public static class BarePlayer extends PlayerActivity { @Override void initVlc() {} }
 BareMain bareMain(){BareMain a=Robolectric.buildActivity(BareMain.class).get();a.sp=app.getSharedPreferences("k",0);a.tabs.clear();a.tabs.add("home");a.tabs.add("apps");return a;}
 void fileCall(FilesPage files,String name,Class<?>[] types,Object... args) throws Exception {java.lang.reflect.Method m=FilesPage.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(files,args);}
 void drainFiles() throws Exception {java.lang.reflect.Field io=FilesPage.class.getDeclaredField("IO");io.setAccessible(true);((java.util.concurrent.ExecutorService)io.get(null)).submit(new Runnable(){public void run(){}}).get();shadowOf(android.os.Looper.getMainLooper()).idle();}
 @Test public void tabsAddAndMainLocalMenusActuallyReturn() {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);app.getSharedPreferences("k",0).edit().putString("tabs","home,apps").putBoolean("tabsCustomized",true).commit();
   global("tabs");OsdDialog tabs=top();row("Add tab");pair(top(),4);assertSame(tabs,top());row("Remove or reorder");OsdDialog manage=top();row("Apps");pair(top(),97);assertSame(manage,top());pair(manage,111);assertSame(tabs,top());pair(tabs,4);dismiss();
   BareMain a=bareMain();a.tabMenu("apps");pair(top(),4);assertTrue(OsdDialog.OPEN.isEmpty());a.addTab();pair(top(),97);assertTrue(OsdDialog.OPEN.isEmpty());
   android.content.pm.ApplicationInfo info=new android.content.pm.ApplicationInfo();info.packageName=app.getPackageName();info.nonLocalizedLabel="Fixture app";
   a.itemMenu(info);OsdDialog item=top();row("Add to folder");OsdDialog folders=top();row("(new folder)");pair(top(),111);assertSame(folders,top());pair(folders,97);assertSame(item,top());pair(item,4);assertFalse(a.isFinishing());
   a.removeMedia("video",0);pair(top(),4);a.dockMenu(info,0);pair(top(),97);
  }
 }
 @Test public void wallpaperPlaylistAndExplicitAddSourceRoutes() {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);BareMain a=bareMain();new LauncherWallpaper(a).menu();pair(top(),4);assertTrue(OsdDialog.OPEN.isEmpty());
   global("live");OsdDialog live=top();row("Playlist slots");top().getButton(-2).performClick();assertSame(live,top());pair(live,4);dismiss();
   for(String kind:LibrarySettings.KINDS) {a.addMedia(kind);assertNotNull(shadowOf(a).getNextStartedActivityForResult());shadowOf(app).getNextStartedActivity();assertTrue(OsdDialog.OPEN.isEmpty());}
  }
 }
 @Test public void filesDestinationDepthConfirmAndNewFolder() throws Exception {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);BareMain a=bareMain();FilesPage files=new FilesPage(a);
   java.io.File dir=new java.io.File(android.os.Environment.getExternalStorageDirectory(),"navigation-fixture");dir.mkdirs();java.io.File child=new java.io.File(dir,"child");child.mkdirs();java.io.File src=new java.io.File(dir,"fixture.mp4");src.createNewFile();FileOps.Entry entry=new FileOps.Entry(src,false,0,0,false);
   java.lang.reflect.Field folder=FilesPage.class.getDeclaredField("dir");folder.setAccessible(true);folder.set(files,dir);
   fileCall(files,"newFolder",new Class<?>[]{});top().getButton(-2).performClick();assertTrue(OsdDialog.OPEN.isEmpty());
   for(boolean move:new boolean[]{false,true}) {
    fileCall(files,"menu",new Class<?>[]{FileOps.Entry.class},entry);OsdDialog root=top();row(move?"Move to":"Copy to");drainFiles();OsdDialog browser=top();row("\uD83D\uDCC1 child");drainFiles();OsdDialog nested=top();row("\u2714");OsdDialog confirm=top();pair(confirm,111);assertSame(nested,top());row("\u2714");top().getButton(-2).performClick();assertSame(nested,top());pair(nested,97);assertSame(browser,top());pair(browser,4);assertSame(root,top());pair(root,4);
   }
   files.detach();src.delete();child.delete();dir.delete();
  }
 }
 @Test public void nullButtonsNavigateOnlyWhenDesignatedAndDismissListenerOnce() {
  for(boolean saw:new boolean[]{true,false})for(String label:new String[]{"Done","Back","Close"}) {
   ShadowSettings.setCanDrawOverlays(saw);final int[] count={0};
   new OsdDialog.Builder(app).setTitle("Root").setItems(new String[]{"Child"},new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){new OsdDialog.Builder(app).setTitle("Child").setPositiveButton(label,null).show();}}).show();
   OsdDialog root=top();row("Child");OsdDialog child=top();child.setOnDismissListener(new DialogInterface.OnDismissListener(){public void onDismiss(DialogInterface d){count[0]++;}});child.getButton(-1).performClick();shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(1,count[0]);
   if(label.equals("Close"))assertTrue(OsdDialog.OPEN.isEmpty());else{assertSame(root,top());pair(root,4);}
  }
 }
 @Test public void playerLocalSignalCaptionPickerAndTopBackNeverExitPlayer() {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);
   Intent intent=new Intent(app,BarePlayer.class).putExtra("uris",new String[]{"https://invalid.example/test"}).putExtra("titles",new String[]{"Fixture"});
   org.robolectric.android.controller.ActivityController<BarePlayer> ctl=Robolectric.buildActivity(BarePlayer.class,intent).create().start().resume().visible();BarePlayer p=ctl.get();
   try {
    p.live=true;p.menu=new PlayerMenu(p,new FrameLayout(p));p.captions=new CaptionController(CaptionSettings.store(p));p.captions.attach(new CaptionController.Port(){public CaptionController.Track[] tracks(){return new CaptionController.Track[]{new CaptionController.Track(1,"One"),new CaptionController.Track(2,"Two")};}public int current(){return -1;}public boolean select(int id){return true;}});
    for(int key:new int[]{4,97,111})for(int mode:new int[]{2,3}) {
     p.showTop(0);if(mode==2)p.menuSelect();else {p.menu.move(1);p.menuSelect();}assertEquals(mode,p.menuMode);
     p.dispatchKeyEvent(new KeyEvent(0,key));KeyEvent canceled=new KeyEvent(1,key);canceled=KeyEvent.changeFlags(canceled,KeyEvent.FLAG_CANCELED);p.dispatchKeyEvent(canceled);assertEquals(mode,p.menuMode);
     p.dispatchKeyEvent(new KeyEvent(0,key));p.dispatchKeyEvent(new KeyEvent(0,0,0,key,2));assertEquals(mode,p.menuMode);p.dispatchKeyEvent(new KeyEvent(1,key));assertEquals(1,p.menuMode);assertTrue(p.menu.open());p.dispatchKeyEvent(new KeyEvent(1,key));assertTrue(p.menu.open());
     p.dispatchKeyEvent(new KeyEvent(0,key));p.dispatchKeyEvent(new KeyEvent(1,key));assertFalse(p.menu.open());assertFalse(p.isFinishing());
    }
   } finally {PlayerActivity.current=null;ctl.pause().stop().destroy();}
  }
 }
 @Test public void explicitFileCopyAndConflictAreStatusNotNewNavigationDialogs() throws Exception {
  for(boolean saw:new boolean[]{true,false}) {
   ShadowSettings.setCanDrawOverlays(saw);BareMain a=bareMain();FilesPage files=new FilesPage(a);
   java.io.File dir=new java.io.File(android.os.Environment.getExternalStorageDirectory(),"nav-copy-fixture");dir.mkdirs();java.io.File dest=new java.io.File(dir,"dest");dest.mkdirs();java.io.File src=new java.io.File(dir,"sample.mp4");src.createNewFile();FileOps.Entry entry=new FileOps.Entry(src,false,0,0,false);
   java.lang.reflect.Field f=FilesPage.class.getDeclaredField("dir");f.setAccessible(true);f.set(files,dir);
   for(int n=0;n<2;n++) {
    fileCall(files,"menu",new Class<?>[]{FileOps.Entry.class},entry);row("Copy to");drainFiles();row("\uD83D\uDCC1 dest");drainFiles();row("\u2714");top().getButton(-1).performClick();assertTrue(OsdDialog.OPEN.isEmpty());drainFiles();drainFiles();assertTrue(OsdDialog.OPEN.isEmpty());assertTrue(src.exists());assertTrue(new java.io.File(dest,src.getName()).exists());
   }
   files.detach();new java.io.File(dest,src.getName()).delete();dest.delete();src.delete();dir.delete();
  }
 }
 @Test public void blankAndExistingKeyTailTakePriorityOverPlayerMenuBack() {
  Intent intent=new Intent(app,BarePlayer.class).putExtra("uris",new String[]{"https://invalid.example/test"});
  org.robolectric.android.controller.ActivityController<BarePlayer> ctl=Robolectric.buildActivity(BarePlayer.class,intent).create();BarePlayer p=ctl.get();
  try {
   p.menu=new PlayerMenu(p,new FrameLayout(p));p.live=true;p.showTop(0);p.blank=true;
   p.dispatchKeyEvent(new KeyEvent(0,4));assertFalse(p.blank);assertTrue(p.menu.open());p.dispatchKeyEvent(new KeyEvent(1,4));assertTrue(p.menu.open());assertFalse(p.isFinishing());
   p.blankTail.remember(new KeyEvent(0,97));p.dispatchKeyEvent(new KeyEvent(1,97));assertTrue(p.menu.open());
  } finally {PlayerActivity.current=null;ctl.destroy();}
 }
}
