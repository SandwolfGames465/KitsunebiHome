package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Every enabled tab page is built at startup and survives ordinary and swipe navigation until a real invalidation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TabResidencyRobolectricTest {
  static final String TABS="home,apps,games,files,books";
  MainActivity a; ActivityController<MainActivity> c;
  com.sun.net.httpserver.HttpServer playlistServer;
  @Before public void before() throws Exception {
    Context app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
      .putString("homeApps","").putString("dock",",,,,").putBoolean("dataHidden",false)
      .putBoolean("tabsCustomized",true).putString("tabs",TABS).commit();
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
    for(int n=0;n<12;n++){
      String pkg="x.app"+n;ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.name="App"+n;ai.nonLocalizedLabel="App"+n;
      PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;ri.activityInfo.nonLocalizedLabel="App"+n;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
    new UpdaterStore(app).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();layout();idle();
  }
  @After public void after(){if(playlistServer!=null)playlistServer.stop(0);if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();layout();}
  void layout(){View v=a.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));v.layout(0,0,360,640);}
  void touch(int action,float x){MotionEvent e=MotionEvent.obtain(0,SystemClock.uptimeMillis(),action,x,100,0);a.pager.dispatchTouchEvent(e);e.recycle();}
  void swipe(int direction){touch(MotionEvent.ACTION_DOWN,direction>0?300:40);touch(MotionEvent.ACTION_MOVE,direction>0?240:100);touch(MotionEvent.ACTION_MOVE,direction>0?20:320);layout();touch(MotionEvent.ACTION_UP,direction>0?20:320);a.pager.settleNow();idle();}
  void others(){ for(String id:new String[]{"apps","games","files","books"}) { if(id.equals(a.cur)) continue; assertNotNull("preloaded "+id,a.retained.get(id)); } }
  @Test public void everyEnabledTabIsBuiltAtStartupAndStaysOffscreenInert(){
    assertEquals("home",a.cur);others();
    for(PageRecord r:a.retained.values()){assertNotNull(r.view);assertFalse(r.destroyed);assertFalse(r.active);assertNull(r.dataTick);assertTrue(MainActivity.offscreenOnly(r.view));if(r.dataIp!=null)assertFalse(r.dataIp.started); }
  }
  static android.view.View rv(android.view.View v){ if(v instanceof androidx.recyclerview.widget.RecyclerView||v.getClass().getName().contains("RecyclerView"))return v; if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){android.view.View f=rv(g.getChildAt(i));if(f!=null)return f;}} return null; }
  @Test public void detachedAppsRecyclerHasBoundCellsAfterRealLayout(){
    idle();PageRecord apps=a.retained.get("apps");assertTrue(MainActivity.offscreenOnly(apps.view));
    android.view.View r=rv(apps.view);assertNotNull("apps page has a recycler",r);
    assertTrue("detached recycler laid out at pager size",r.getWidth()>0&&r.getHeight()>0);
    assertTrue("detached recycler has real cells, not an empty list",((ViewGroup)r).getChildCount()>0);
  }
  @Test public void unrelatedSettingsOnlyInvalidateTheirOwnPages(){
    PageRecord files=a.retained.get("files"),books=a.retained.get("books"),apps=a.retained.get("apps");
    a.sp.edit().putStringSet("folders",new java.util.HashSet<String>(java.util.Arrays.asList("z"))).commit();a.pruneRetained();
    assertTrue("apps rebuilt for its own folder change",apps.destroyed);
    assertFalse("files survives an apps folder change",files.destroyed);assertFalse("books survives an apps folder change",books.destroyed);
    a.sp.edit().putString("lib_video","/x").commit();a.pruneRetained();
    assertTrue("files rebuilt for a library change",files.destroyed);
  }
  @Test public void activeFilesPageIsUntouchedByAppsSettingAndTabReorder(){
    a.select("files");idle();PageRecord files=a.page;FilesPage f=files.filesPage;int gen=f.generation;android.view.View view=files.view;
    a.sp.edit().putStringSet("folders",new java.util.HashSet<String>(java.util.Arrays.asList("q"))).commit();a.reloadFromPrefs();idle();
    assertSame(files,a.page);assertFalse(files.destroyed);assertSame(view,files.view);assertEquals(gen,f.generation);
    a.sp.edit().putString("tabs","home,games,apps,files,books").putBoolean("tabsCustomized",true).commit();a.reloadFromPrefs();idle();
    assertSame("tab reorder keeps the active page",files,a.page);assertFalse(files.destroyed);assertSame(view,files.view);assertEquals(gen,f.generation);assertEquals("files",a.cur);
  }
  @Test public void hiddenFilesPageNoticesMountAndUnchangedVisitKeepsGeneration(){
    PageRecord files=a.retained.get("files");FilesPage f=files.filesPage;int gen=f.generation;assertFalse(f.isAttachedToWindow());
    RuntimeEnvironment.getApplication().sendBroadcast(new Intent(Intent.ACTION_MEDIA_MOUNTED,android.net.Uri.parse("file:///sdcard")));idle();
    assertTrue("mount while hidden remembered",f.dirtyHidden);assertEquals("no work while hidden",gen,f.generation);
    a.select("files");idle();assertSame(files,a.page);assertFalse(f.dirtyHidden);assertTrue("refreshed once on return",f.generation>gen);
    int after=f.generation;a.select("home");idle();a.select("files");idle();assertEquals("unchanged visit keeps generation",after,f.generation);
  }
  @Test public void asyncLayoutRequestOnDetachedPageIsRelaidOutByEvent(){
    idle();PageRecord apps=a.retained.get("apps");assertTrue(apps.view.getParent() instanceof MainActivity.OffscreenHost);
    android.view.View r=rv(apps.view);assertNotNull(r);int before=a.offscreenRelayouts;
    ((android.view.ViewGroup)r.getParent()).getChildAt(0).requestLayout();r.requestLayout();
    assertTrue("host asked for a relayout",a.offscreenRelayouts==before);idle();
    assertTrue("coalesced relayout ran from the event",a.offscreenRelayouts>before);
    assertFalse("detached tree no longer waits for layout",r.isLayoutRequested());assertTrue(r.getWidth()>0);
    int n=a.offscreenRelayouts;idle();assertEquals("no periodic relayout",n,a.offscreenRelayouts);
  }
  @Test public void libraryKeysInvalidateOnlyTheirOwnPages(){
    PageRecord books=a.retained.get("books"),apps=a.retained.get("apps"),files=a.retained.get("files");
    a.sp.edit().putString("lib_music","x\ty").putBoolean("default_audiobooks",false).commit();a.pruneRetained();
    assertFalse(books.destroyed);assertFalse(apps.destroyed);assertFalse(files.destroyed);
  }
  void waitFor(java.util.concurrent.Callable<Boolean> ok) throws Exception {
    long end=System.currentTimeMillis()+8000;
    while(!ok.call()&&System.currentTimeMillis()<end){Thread.sleep(20);idle();}
    assertTrue("condition met before timeout",ok.call());
  }
  int cells(android.view.View root){
    if(root instanceof androidx.recyclerview.widget.RecyclerView)return ((androidx.recyclerview.widget.RecyclerView)root).getChildCount();
    int n=0;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)n+=cells(((ViewGroup)root).getChildAt(i));return n;
  }
  int items(android.view.View root){
    if(root instanceof androidx.recyclerview.widget.RecyclerView){androidx.recyclerview.widget.RecyclerView.Adapter ad=((androidx.recyclerview.widget.RecyclerView)root).getAdapter();return ad==null?0:ad.getItemCount();}
    int n=0;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)n+=items(((ViewGroup)root).getChildAt(i));return n;
  }
  @Test public void appsInstalledAfterStartupArePopulatedAndBoundOffscreenBeforeFirstVisit(){
    idle();PageRecord apps=a.retained.get("apps");assertTrue(MainActivity.offscreenOnly(apps.view));int before=items(apps.view);assertTrue(before>=12);
    ShadowPackageManager pm=Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
    for(int n=12;n<18;n++){
      ApplicationInfo ai=new ApplicationInfo();ai.packageName="x.late"+n;ai.name="Late"+n;ai.nonLocalizedLabel="Late"+n;
      PackageInfo pi=new PackageInfo();pi.packageName=ai.packageName;pi.applicationInfo=ai;pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=ai.packageName;ri.activityInfo.applicationInfo=ai;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
    for(int n=12;n<18;n++)a.onPackageRemoved(new Intent(Intent.ACTION_PACKAGE_ADDED,android.net.Uri.parse("package:x.late"+n)));
    try{waitFor(()->{a.refreshAppsIfDirty();return a.retained.get("apps")!=apps;});}catch(Exception e){throw new RuntimeException(e);}
    idle();idle();
    PageRecord rebuilt=a.retained.get("apps");assertNotNull("rebuilt in the background, never visited",rebuilt);assertNotSame(apps,rebuilt);assertFalse(rebuilt.active);
    assertTrue(MainActivity.offscreenOnly(rebuilt.view));
    assertTrue("late apps populate the detached grid: "+items(rebuilt.view),items(rebuilt.view)>=before+6);
    assertTrue("cells bound before first visit: "+cells(rebuilt.view),cells(rebuilt.view)>0);
  }
  @Test public void mediaFilesAndLiveTvLoadOffscreenBeforeFirstVisit() throws Exception {
    c.pause().stop().destroy();c=null;a=null;
    Context app=RuntimeEnvironment.getApplication();
    java.io.File dir=new java.io.File(app.getFilesDir(),"vids");dir.mkdirs();new java.io.File(dir,"a.mp4").createNewFile();new java.io.File(dir,"b.mp4").createNewFile();java.io.File md=new java.io.File(app.getFilesDir(),"tunes");md.mkdirs();new java.io.File(md,"song1.mp3").createNewFile();new java.io.File(md,"song2.mp3").createNewFile();
    playlistServer=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
    playlistServer.createContext("/playlist.m3u", exchange->{
      byte[] bytes=("#EXTM3U\n#EXTINF:-1 tvg-id=\"c1\",One\nhttp://127.0.0.1:9/one.ts\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(200,bytes.length);
      try(java.io.OutputStream stream=exchange.getResponseBody()){stream.write(bytes);}
    });
    playlistServer.start();
    String playlistUrl="http://127.0.0.1:"+playlistServer.getAddress().getPort()+"/playlist.m3u";
    app.getSharedPreferences("k",0).edit().putString("tabs","home,apps,video,music,files,livetv").putString("lib_music","file:"+md.getAbsolutePath()+"	Tunes").putBoolean("default_music",false).putString("lib_video","file:"+dir.getAbsolutePath()+"\tVids").putBoolean("default_video",false).putString("live_m3u_0",playlistUrl).commit();
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();layout();idle();
    for(String id:new String[]{"video","music","files","livetv"}){
      PageRecord r=a.retained.get(id);assertNotNull(id+" built at startup",r);assertFalse(r.active);assertTrue(id,MainActivity.offscreenOnly(r.view));
    }
    PageRecord video=a.retained.get("video"),files=a.retained.get("files");
    // Video build is synchronous by existing design and shows only the library label.
    assertTrue(textOf(video.view).contains("Vids"));
    // Music scans asynchronously: the actual .mp3 filenames from the configured folder appear offscreen before any visit.
    PageRecord music=a.retained.get("music");assertNotNull("music built at startup",music);assertFalse(music.active);
    waitFor(()->textOf(music.view).contains("song1")&&textOf(music.view).contains("song2"));
    assertFalse("scan finished",textOf(music.view).contains("Scanning..."));
    // Files: the generation advanced AND the real root entry row (disk icon + storage label) replaced the placeholder.
    waitFor(()->files.filesPage!=null&&files.filesPage.generation>0&&textOf(files.view).contains("\uD83D\uDCBE"));
    assertFalse(textOf(files.view).contains("No storage found"));assertFalse(textOf(files.view).contains("All files access is off"));
    PageRecord live=a.retained.get("livetv");
    // Live TV: playlist loaded AND the offscreen record owns a guide pager that has rendered the actual channel, before any visit.
    waitFor(()->LiveData.ready&&!LiveData.loading&&live.guidePager!=null&&live.guidePager.content!=null&&textOf(live.view).contains("One"));
    assertFalse(live.active);assertNotNull(live.guidePager);assertNotNull(live.guidePager.content);
    assertFalse(live.destroyed);assertFalse(video.destroyed);assertFalse(files.destroyed);
    assertSame("loading never invalidated pages",video,a.retained.get("video"));assertSame(files,a.retained.get("files"));assertSame(live,a.retained.get("livetv"));
  }
  String textOf(android.view.View v){
    StringBuilder sb=new StringBuilder();if(v instanceof android.widget.TextView)sb.append(((android.widget.TextView)v).getText()).append(' ');
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)sb.append(textOf(((ViewGroup)v).getChildAt(i)));return sb.toString();
  }
  @Test public void liveTvAndPlayerKeysAreScopedAndLoadBookkeepingNeverInvalidates(){
    PageRecord apps=a.retained.get("apps"),books=a.retained.get("books"),files=a.retained.get("files");
    a.sp.edit().putString("live_m3u_0","http://x/y.m3u").putString("live_epg_1","http://x/y.xml").putStringSet("live_favs",new java.util.HashSet<String>(java.util.Arrays.asList("c1")))
      .putBoolean("live_legacy_changed_0",true).putInt("liveGuideOrder",2).putInt("liveCacheMs",9000).commit();
    a.pruneRetained();
    assertFalse(apps.destroyed);assertFalse(books.destroyed);assertFalse(files.destroyed);
  }
  @Test public void openingAndClosingAFolderRebuildsPreloadedAppsPage(){
    a.sp.edit().putStringSet("folders",new java.util.HashSet<String>(java.util.Arrays.asList("Tools"))).putString("f_Tools","x.app0").commit();
    a.select("apps");layout();idle();
    PageRecord before=a.page;assertEquals("apps",before.id);
    a.openFolder="Tools";a.select(a.cur);layout();idle();
    PageRecord inFolder=a.page;assertNotSame("folder open must not reuse the generic Apps page",before,inFolder);
    a.select("games");layout();a.select("apps");layout();assertSame("plain revisit keeps the folder view",inFolder,a.page);
    a.openFolder=null;a.select(a.cur);layout();idle();
    assertNotSame("closing the folder must rebuild the generic Apps page",inFolder,a.page);
  }
  @Test public void ordinaryVisitsReuseSamePageRecordViewAndSurfaces(){
    PageRecord apps=a.retained.get("apps");android.view.View view=apps.view;java.util.List<IconSurface> s=new java.util.ArrayList<IconSurface>(apps.iconSurfaces);
    for(int n=0;n<3;n++){a.select("apps");layout();assertSame(apps,a.page);assertSame(view,apps.view);assertTrue(apps.active);a.select("games");layout();assertFalse(apps.active);assertFalse(apps.destroyed);assertSame(apps,a.retained.get("apps"));}
    assertEquals(s,apps.iconSurfaces);
  }
  @Test public void swipeVisitsReuseEveryPageRecord(){
    PageRecord home=a.page,apps=a.retained.get("apps"),games=a.retained.get("games");
    swipe(1);assertSame(apps,a.page);swipe(1);assertSame(games,a.page);swipe(-1);swipe(-1);assertSame(home,a.page);
    assertSame(apps,a.retained.get("apps"));assertSame(games,a.retained.get("games"));assertFalse(apps.destroyed);assertFalse(games.destroyed);
  }
  @Test public void filesPageKeepsGenerationAcrossHideAndShow(){
    a.select("files");layout();PageRecord files=a.page;FilesPage f=files.filesPage;int gen=f.generation;
    a.select("home");idle();assertFalse(f.detached);a.select("files");layout();assertSame(files,a.page);assertSame(f,a.page.filesPage);assertEquals(gen,f.generation);assertFalse(f.detached);
  }
  @Test public void reorderKeepsPagesRemovalDestroysAdditionBuilds(){
    PageRecord apps=a.retained.get("apps"),games=a.retained.get("games"),home=a.page;
    touch(MotionEvent.ACTION_DOWN,300);touch(MotionEvent.ACTION_MOVE,240);touch(MotionEvent.ACTION_MOVE,20);layout();
    assertSame("a drag owns the preloaded incoming Apps page",apps,a.pager.incoming());
    assertTrue(a.pager.isBusy());
    a.sp.edit().putString("tabs","home,games,apps,files,books").commit();a.reloadFromPrefs();idle();
    assertNull("configuration reload aborts the old drag",a.pager.incoming());assertNull(a.incoming);assertFalse(a.pager.isBusy());
    assertSame("abort keeps the unchanged active Home",home,a.page);assertFalse(home.destroyed);
    assertSame(apps,a.retained.get("apps"));assertSame(games,a.retained.get("games"));assertFalse(apps.destroyed);
    a.sp.edit().putString("tabs","home,games,files,books").commit();a.reloadFromPrefs();idle();
    assertTrue(apps.destroyed);assertNull(a.retained.get("apps"));assertSame(games,a.retained.get("games"));
    a.sp.edit().putString("tabs","home,games,apps,files,books").commit();a.reloadFromPrefs();idle();
    assertNotNull(a.retained.get("apps"));assertNotSame(apps,a.retained.get("apps"));
  }
  @Test public void genuineSettingChangeRebuildsEveryStalePageButBookkeepingDoesNot(){
    PageRecord apps=a.retained.get("apps");
    a.sp.edit().putInt("health_probe_cursor",3).commit();a.select("apps");layout();assertSame(apps,a.page);a.select("home");idle();
    DataUnits.put(a.sp,DataUnits.DEFAULT_ID,"unit",DataUnits.G);a.reloadFromPrefs();idle();
    assertTrue(apps.destroyed);assertNotSame(apps,a.retained.get("apps"));others();
  }
  @Test public void packageChangeDiscardsEveryPageThenRebuildsThem(){
    PageRecord apps=a.retained.get("apps"),games=a.retained.get("games");
    a.appsDirty=true;a.refreshAppsIfDirty();assertTrue(apps.destroyed);assertTrue(games.destroyed);
    PageRecord files=a.retained.get("files");assertNotNull(files);assertFalse("a package change must not rebuild unrelated pages",files.destroyed);
    idle();others();assertSame(files,a.retained.get("files"));assertNotSame(apps,a.retained.get("apps"));
  }
  @Test public void memoryTrimDropsRetainedPagesOnlyUnderCriticalPressure(){
    PageRecord apps=a.retained.get("apps");
    a.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);a.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND);a.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE);assertFalse("ordinary background trim must keep pages",apps.destroyed);assertFalse(a.retained.isEmpty());
    a.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);assertTrue(apps.destroyed);assertTrue(a.retained.isEmpty());assertFalse(a.page.destroyed);
    idle();assertTrue("no preload while low on memory",a.retained.isEmpty());
  }
  @Test public void destroyReleasesEveryRetainedPageAndNothingTicks(){
    java.util.List<PageRecord> all=new java.util.ArrayList<PageRecord>(a.retained.values());assertEquals(4,all.size());
    c.pause().stop().destroy();c=null;
    for(PageRecord r:all){assertTrue(r.destroyed);assertNull(r.dataTick);}
    assertTrue(a.retained.isEmpty());
  }
}
