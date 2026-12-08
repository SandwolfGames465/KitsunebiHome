package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;

/** Real launcher lifecycle, prefs, menus, pager, key routing and real recycled guide.
 * Only the guide's asynchronous network loader is replaced by an in-memory grid.
 * Slot contents intentionally use unreachable URLs; no playlist fetch is required.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome", qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveTabGateRobolectricTest {
  static final String SAVED="home,music,livetv,apps";
  public static class Host extends MainActivity {
    final ArrayList<LiveData.Channel> testChannels=new ArrayList<LiveData.Channel>();
    @Override public boolean hasWindowFocus() { return true; }
    @Override public View getCurrentFocus() { return getWindow().getDecorView().findFocus(); }
    @Override PageRecord buildRecord(String id) {
      if (!"livetv".equals(id)) return super.buildRecord(id);
      PageRecord rec=new PageRecord(id,++pageGen);
      PageRecord previous=building; building=rec;
      FrameLayout body=new FrameLayout(this);
      try { body.addView(LiveGuide.grid(this,rec,new Runnable[]{new Runnable(){public void run(){}}},testChannels),new FrameLayout.LayoutParams(-1,-1)); }
      finally { building=previous; }
      rec.view=body; return rec;
    }
  }
  Context app; SharedPreferences sp; ActivityController<Host> controller; Host a;
  @Before public void before() {
    app=RuntimeEnvironment.getApplication(); ShadowSettings.setCanDrawOverlays(true);
    sp=app.getSharedPreferences("k",0);
    sp.edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true)
      .putBoolean("hideDock",true).putString("homeApps","")
      .putBoolean("tabsCustomized",true).putString("tabs",SAVED).commit();
    LiveData.channels.clear(); LiveData.progs.clear(); LiveData.ready=false; LiveData.loading=false;
    GuideFocus.clear(); GuideFocus.disarmAny(); LiveGuide.filter="all";
    new File(app.getFilesDir(),"live_last_channel").delete();
    new File(app.getFilesDir(),"remote_profiles.json").delete();RemoteMap.invalidate();
  }
  @After public void after() { stop(); OsdDialog.dismissAll(); GlobalOsd.dismiss(); GuideFocus.disarmAny(); }
  void stop() { if(controller!=null) {controller.pause().stop().destroy();controller=null;} if(a!=null)a.h.removeCallbacksAndMessages(null); }
  void boot() {
    controller=Robolectric.buildActivity(Host.class); a=controller.get(); controller.setup().visible();
    for(int i=0;i<4;i++) {LiveData.Channel ch=new LiveData.Channel();ch.id="ch-"+i;ch.name="Station "+i;ch.number=""+(i+1);ch.slot=0;ch.url="https://unreachable.invalid/"+i;a.testChannels.add(ch);}
    new android.app.Instrumentation().setInTouchMode(false); drain(); layout();
    while(Shadows.shadowOf(a).getNextStartedActivity()!=null) {}
  }
  void drain() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
  void layout() {
    View decor=a.getWindow().getDecorView();
    decor.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY));
    decor.layout(0,0,960,540); drain();
  }
  void slot(int n,boolean configured) { LiveData.setSlot(app,n,configured?"https://unreachable.invalid/slot"+n+".m3u":"",""); }
  String saved() { return sp.getString("tabs",null); }
  void reload() { a.reloadFromPrefs();drain();layout(); }
  boolean key(int code) {return a.onKeyDown(code,new KeyEvent(KeyEvent.ACTION_DOWN,code));}
  void visible(boolean expected) {
    assertEquals(expected,TabState.load(app).liveTvOk);assertEquals(expected,TabState.load(app).tabs.contains("livetv"));
    assertEquals(expected,a.tabs.contains("livetv"));
    boolean label=false;for(int i=0;i<a.tabRow.getChildCount();i++) if("livetv".equals(a.tabRow.getChildAt(i).getTag()))label=true;
    assertEquals(expected,label);
  }
  View find(View v,String label) {
    if(v instanceof TextView && ((TextView)v).getText().toString().contains(label))return v;
    if(v instanceof ViewGroup) {ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),label);if(found!=null)return found;}}
    return null;
  }
  OsdDialog dialog() {assertFalse(OsdDialog.OPEN.isEmpty());return OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);}
  void click(String label) {View v=find(dialog().getWindow().getDecorView(),label);assertNotNull(label,v);assertTrue(v.performClick());drain();}
  void edits(View view,List<EditText> fields) {
    if(view instanceof EditText)fields.add((EditText)view);
    if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)edits(g.getChildAt(i),fields);}
  }
  @Test public void zeroConfiguredHidesTabButRetainsSavedFullOrder() {boot();visible(false);assertEquals(SAVED,saved());assertEquals(Arrays.asList(SAVED.split(",")),a.fullTabs);}
  @Test public void oneSlotInAnyOfThreeIsSufficientWithoutCacheGuideOrNetwork() {
    boot();for(int i=0;i<LiveData.SLOTS;i++){slot(i,true);reload();visible(true);assertTrue(LiveData.channels.isEmpty());assertEquals("",LiveData.epg(app,i));slot(i,false);reload();visible(false);}
  }
  @Test public void twoConfiguredSlotsAndThenThreeStayVisible() {slot(0,true);slot(1,true);boot();visible(true);slot(2,true);reload();visible(true);slot(0,false);reload();visible(true);slot(1,false);reload();visible(true);slot(2,false);reload();visible(false);}
  @Test public void guideOnlyWhitespaceAndStaleChannelsDoNotConfigurePlaylist() {
    sp.edit().putString("live_m3u_0"," \t\n").putString("live_epg_1","https://unreachable.invalid/epg.xml").commit();
    LiveData.Channel stale=new LiveData.Channel();stale.id="stale";LiveData.channels.add(stale);LiveData.ready=true;boot();visible(false);
  }
  @Test public void configurationGateIgnoresLoadStateAndChannelCount() {slot(2,true);LiveData.ready=false;LiveData.loading=true;boot();visible(true);LiveData.loading=false;LiveData.ready=true;reload();visible(true);}
  @Test public void finalRemovalAndReadditionRestoreExactCustomPosition() {
    slot(1,true);boot();visible(true);assertEquals(2,a.tabs.indexOf("livetv"));slot(1,false);reload();visible(false);
    a.saveTabs();TabState.load(app).save();drain();assertEquals(SAVED,saved());slot(2,true);reload();visible(true);assertEquals(Arrays.asList(SAVED.split(",")),a.tabs);
  }
  @Test public void leadingHiddenLiveTabSurvivesBothSavePaths() {
    sp.edit().putString("tabs","livetv,home,music,apps").commit();boot();a.saveTabs();TabState.load(app).save();drain();assertEquals("livetv,home,music,apps",saved());slot(0,true);reload();assertEquals("livetv",a.tabs.get(0));
  }
  @Test public void hiddenTabKeepsItsPredecessorWhenVisibleTabsAreReordered() {
    boot();Collections.swap(a.tabs,0,1);a.saveTabs();assertEquals("music,livetv,home,apps",saved());slot(0,true);reload();assertEquals(Arrays.asList("music","livetv","home","apps"),a.tabs);
  }
  @Test public void explicitRemovalWhileConfiguredStillRemovesRatherThanReinserts() {
    slot(0,true);boot();a.tabs.remove("livetv");a.saveTabs();assertEquals("home,music,apps",saved());slot(0,false);reload();slot(1,true);reload();assertFalse(a.tabs.contains("livetv"));
  }
  @Test public void selectedLiveTabFallsBackAndDestroysItsRecordWithoutClearingLastChannel() {
    slot(0,true);boot();a.select("livetv");PageRecord live=a.page;LiveData.rememberTuned(a,"ch-2");slot(0,false);reload();visible(false);assertEquals("home",a.cur);assertEquals("home",a.page.id);assertTrue(live.destroyed);assertFalse(a.pager.busy());assertEquals("ch-2",LiveData.lastTuned(a));
  }
  @Test public void externalSelectionAndOpenActionCannotCreateHiddenLivePageOrRewriteOrder() {
    boot();a.select("livetv");assertEquals("home",a.cur);a.runLauncherAction("openLiveTv");assertEquals("home",a.cur);a.onNewIntent(new Intent().putExtra("openTab","livetv"));drain();assertEquals("home",a.cur);visible(false);assertEquals(SAVED,saved());
  }
  @Test public void guideAndTvAtZeroDoNotResurrectTabLaunchActivityOrTouchLastChannel() {
    boot();a.select("music");LiveData.rememberTuned(a,"ch-3");assertTrue(key(KeyEvent.KEYCODE_GUIDE));assertTrue(key(KeyEvent.KEYCODE_TV));assertEquals("music",a.cur);visible(false);assertEquals(SAVED,saved());assertEquals("ch-3",LiveData.lastTuned(a));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test public void remoteAfterConfigurationRefreshRestoresSavedPositionInsteadOfAppending() {
    boot();slot(2,true);assertTrue(key(KeyEvent.KEYCODE_GUIDE));visible(true);assertEquals("livetv",a.cur);assertEquals(Arrays.asList(SAVED.split(",")),a.tabs);assertEquals(SAVED,saved());assertNull(Shadows.shadowOf(a).getNextStartedActivity());assertTrue(key(KeyEvent.KEYCODE_TV));assertEquals("livetv",a.cur);
  }
  void dispatchMappedPress(int code) {
    KeyEvent down=new KeyEvent(KeyEvent.ACTION_DOWN,code),up=new KeyEvent(KeyEvent.ACTION_UP,code);
    assertEquals("guide",RemoteMap.actionFor(a,down));
    String before=a.cur;assertTrue(a.dispatchKeyEvent(down));assertEquals(before,a.cur);
    assertTrue(a.dispatchKeyEvent(up));drain();
  }
  void zeroConfigMappedPress(int code) throws Exception {
    boot();a.select("music");LiveData.rememberTuned(a,"ch-3");
    File last=new File(app.getFilesDir(),"live_last_channel");byte[] original=Files.readAllBytes(last.toPath());
    assertTrue(GlobalOsd.open(a));View panel=GlobalOsd.panelForTest();
    org.robolectric.shadows.ShadowProcess.clearKilledProcesses();
    org.robolectric.shadows.ShadowProcess.setProcessName(app.getPackageName()+":player");
    try {
      dispatchMappedPress(code);
      assertFalse(org.robolectric.shadows.ShadowProcess.wasKilled(android.os.Process.myPid()));
    } finally {org.robolectric.shadows.ShadowProcess.setProcessName("");}
    assertEquals("music",a.cur);visible(false);assertEquals(SAVED,saved());
    assertEquals("ch-3",LiveData.lastTuned(a));assertArrayEquals(original,Files.readAllBytes(last.toPath()));
    assertSame(panel,GlobalOsd.panelForTest());assertTrue(GlobalOsd.visible());
    assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    assertNull(Shadows.shadowOf((android.app.Application)app).getNextStartedActivity());
    assertEquals("Configure a playlist in Control Panel / Live TV Settings",org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
  }
  @Test public void mappedGuideDispatchAtZeroKeepsMusicOverlayAndChannelWithoutActivityOrPlayerKill() throws Exception {
    RemoteMap.setEnabled(app,"guide",true);zeroConfigMappedPress(KeyEvent.KEYCODE_GUIDE);
  }
  @Test public void defaultTvDispatchAtZeroKeepsMusicOverlayAndChannelWithoutActivityOrPlayerKill() throws Exception {
    assertTrue(RemoteMap.enabled(app,"live"));assertEquals("guide",RemoteMap.action(app,"live"));zeroConfigMappedPress(KeyEvent.KEYCODE_TV);
  }
  void configuredMappedPress(int code) {
    boot();a.select("music");LiveData.rememberTuned(a,"ch-2");slot(2,true);
    // No manual reload. Dispatch must reload the newly configured playlist itself.
    dispatchMappedPress(code);visible(true);assertEquals("livetv",a.cur);
    assertEquals(Arrays.asList(SAVED.split(",")),a.tabs);assertEquals(SAVED,saved());assertEquals("ch-2",LiveData.lastTuned(a));
    assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    assertNull(Shadows.shadowOf((android.app.Application)app).getNextStartedActivity());
  }
  @Test public void mappedGuideDispatchAfterConfigurationRefreshPreservesSavedPositionWithoutActivity() {
    RemoteMap.setEnabled(app,"guide",true);configuredMappedPress(KeyEvent.KEYCODE_GUIDE);
  }
  @Test public void defaultTvDispatchAfterConfigurationRefreshPreservesSavedPositionWithoutActivity() {
    configuredMappedPress(KeyEvent.KEYCODE_TV);
  }
  @Test public void backgroundMappedGuideAndTvAtZeroConsumeWithoutActivityOrChannelReset() {
    RemoteMap.setEnabled(app,"guide",true);boot();a.select("music");LiveData.rememberTuned(a,"ch-1");controller.pause();assertNull(MainActivity.foreground);
    for(int code:new int[]{KeyEvent.KEYCODE_GUIDE,KeyEvent.KEYCODE_TV}) {
      assertTrue(RemoteActions.dispatch(app,new KeyEvent(KeyEvent.ACTION_DOWN,code)));
      assertTrue(RemoteActions.dispatch(app,new KeyEvent(KeyEvent.ACTION_UP,code)));
    }
    assertEquals("music",a.cur);assertEquals(SAVED,saved());assertEquals("ch-1",LiveData.lastTuned(a));
    assertNull(Shadows.shadowOf((android.app.Application)app).getNextStartedActivity());assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    controller.resume();
  }
  @Test public void backgroundConfiguredTvDispatchRetainsExistingOpenTabIntent() {
    slot(1,true);boot();a.select("music");controller.pause();assertNull(MainActivity.foreground);
    assertTrue(RemoteActions.dispatch(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_TV)));
    assertNull(Shadows.shadowOf((android.app.Application)app).getNextStartedActivity());
    assertTrue(RemoteActions.dispatch(app,new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_TV)));
    Intent launched=Shadows.shadowOf((android.app.Application)app).getNextStartedActivity();assertNotNull(launched);
    assertEquals(MainActivity.class.getName(),launched.getComponent().getClassName());assertEquals("livetv",launched.getStringExtra("openTab"));
    int flags=Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP;
    assertEquals(flags,launched.getFlags()&flags);assertEquals(SAVED,saved());controller.resume();
  }
  @Test public void remoteStillExplicitlyAddsTabRemovedByUserWhenConfigured() {
    slot(0,true);sp.edit().putString("tabs","home,apps").commit();boot();assertTrue(key(KeyEvent.KEYCODE_TV));assertEquals("livetv",a.cur);assertEquals("home,apps,livetv",saved());
  }
  @Test public void navigationSkipsHiddenTabAndReincludesItOnRefresh() {boot();a.select("music");assertEquals("apps",a.neighbor(1));slot(0,true);reload();assertEquals("livetv",a.neighbor(1));}
  @Test public void resumeRestoresGatedTabWithoutSavingFilteredOrder() {boot();controller.pause();slot(0,true);controller.resume();drain();visible(true);controller.pause();slot(0,false);controller.resume();drain();visible(false);assertEquals(SAVED,saved());}
  @Test public void zeroConfigControlPanelSettingsAndPlaylistEditorRemainReachable() {
    boot();boolean offered=false;for(LauncherControls.MenuEntry entry:LauncherControls.kitsunebiModel(app))if("live".equals(entry.section))offered=true;assertTrue(offered);
    LauncherControls.open(a,"live");assertNotNull(find(dialog().getWindow().getDecorView(),"Live TV Settings"));click("Playlist slots");
    List<EditText> fields=new ArrayList<EditText>();edits(dialog().getWindow().getDecorView(),fields);assertEquals(6,fields.size());fields.get(4).setText("https://unreachable.invalid/third.m3u");click("Save");reload();visible(true);assertEquals(2,a.tabs.indexOf("livetv"));assertEquals(SAVED,saved());
  }
  @Test public void addMenusDoNotOfferUnconfiguredLiveTv() {
    sp.edit().putString("tabs","home,music").commit();boot();a.addTab();assertNull(find(dialog().getWindow().getDecorView(),"livetv"));OsdDialog.dismissAll();TabManagement.addTab(a);assertNull(find(dialog().getWindow().getDecorView(),"livetv"));
  }
  void dragTowardNextTab() {
    long t=android.os.SystemClock.uptimeMillis();
    MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,800,30,0);
    MotionEvent move=MotionEvent.obtain(t,t+20,MotionEvent.ACTION_MOVE,300,30,0);
    try {a.pager.onTouchEvent(down);a.pager.onTouchEvent(move);} finally {down.recycle();move.recycle();}
  }
  @Test public void pagerNeverBuildsHiddenLiveNeighbor() {
    boot();a.select("music");layout();dragTowardNextTab();assertNotNull(a.pager.incoming());assertEquals("apps",a.pager.incoming().id);a.pager.abort();
  }
  @Test public void configurationRemovalAbortsAnIncomingLivePage() {
    slot(0,true);boot();a.select("music");layout();dragTowardNextTab();PageRecord live=a.pager.incoming();assertNotNull(live);assertEquals("livetv",live.id);
    slot(0,false);reload();assertTrue(live.destroyed);assertNull(a.pager.incoming());assertNull(a.incoming);assertFalse(a.pager.busy());assertEquals("music",a.cur);visible(false);
  }
  @Test public void freshDefaultKeepsFullLivePositionWhileFiltered() {
    sp.edit().remove("tabs").putBoolean("tabsCustomized",false).commit();boot();visible(false);assertNull(saved());a.saveTabs();assertTrue(saved().contains("apps,games,livetv,files"));slot(0,true);reload();visible(true);assertEquals(a.tabs.indexOf("games")+1,a.tabs.indexOf("livetv"));
  }
  @Test public void persistedNeverCustomizedDefaultMigratesInActivityAndOverlayWithoutSaving() {
    String old=TabOrder.PREVIOUS_DEFAULT+",widgets";
    sp.edit().putString("tabs",old).remove("tabsCustomized").commit();boot();
    assertEquals(Arrays.asList("home","apps","games","files"),a.tabs.subList(0,4));
    assertEquals(Arrays.asList("home","apps","games","livetv","files"),a.fullTabs.subList(0,5));
    assertEquals(a.tabs,TabState.load(app).tabs);assertEquals(old,saved());
    assertFalse(sp.contains("searchWidget"));
    slot(0,true);reload();visible(true);
    assertEquals(Arrays.asList("home","apps","games","livetv","files"),a.tabs.subList(0,5));
    assertEquals(old,saved());assertFalse(sp.getBoolean("tabsCustomized",false));
  }
  @Test public void explicitCustomizationEvenAtPreviousDefaultKeepsOrderAndFilesDisabled() {
    sp.edit().putString("tabs",TabOrder.PREVIOUS_DEFAULT).putBoolean("tabsCustomized",true).commit();
    slot(0,true);boot();assertEquals(Arrays.asList(TabOrder.PREVIOUS_DEFAULT.split(",")),a.tabs);
    assertEquals(a.tabs,TabState.load(app).tabs);assertFalse(a.tabs.contains("files"));
    assertEquals(TabOrder.PREVIOUS_DEFAULT,saved());
  }
  @Test public void unmarkedNonDefaultOrderIsNeverMistakenForPersistedDefault() {
    String custom="home,notifications,documents,photos,apps";
    sp.edit().putString("tabs",custom).remove("tabsCustomized").commit();boot();
    assertEquals(Arrays.asList(custom.split(",")),a.tabs);assertEquals(a.tabs,TabState.load(app).tabs);
    assertEquals(custom,saved());
  }
  @Test public void diskLastChannelAndActualGuideRestorationSurviveHideReadd() throws Exception {
    slot(0,true);boot();LiveData.rememberTuned(a,"ch-2");File file=new File(a.getFilesDir(),"live_last_channel");byte[] original=Files.readAllBytes(file.toPath());
    a.select("livetv");layout();slot(0,false);reload();assertArrayEquals(original,Files.readAllBytes(file.toPath()));assertEquals("ch-2",LiveData.lastTuned(a));
    slot(1,true);reload();a.select("livetv");layout();GuidePager guide=a.guidePager;assertNotNull(guide);
    guide.requestRow(0,false,GuideTimeline.floorSlot(System.currentTimeMillis()),null,null,true);layout();layout();GuideFocus.clear();
    FrameLayout body=(FrameLayout)a.page.view;
    LiveGuide.restoreFocus(a,a.page,body,body,body,1,new int[]{1},a.testChannels);layout();layout();
    View focused=a.getCurrentFocus();assertNotNull(focused);View row=guide.findContainingItemView(focused);assertNotNull(row);assertEquals(2,guide.getChildAdapterPosition(row)-1);assertEquals("ch-2",a.page.guideLastTuned);assertArrayEquals(original,Files.readAllBytes(file.toPath()));
  }
}
