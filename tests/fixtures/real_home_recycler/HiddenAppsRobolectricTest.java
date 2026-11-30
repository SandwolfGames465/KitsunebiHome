package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;
import java.util.concurrent.*;
import org.robolectric.util.ReflectionHelpers;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, manifest=Config.NONE, qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class HiddenAppsRobolectricTest {
  static final String APP="test.hidden.app", GAME="test.hidden.game", OTHER="test.hidden.other";
  static final String HOME=APP+","+GAME+","+OTHER;
  static final String DOCK=APP+",,"+OTHER+",,,"+GAME;
  // API 34's manifest-free runtime has no storage volumes. Keep real Activity
  // lifecycle calls, but model the unrelated all-files permission as denied.
  @Implements(value=android.os.Environment.class)
  public static class StorageAccessShadow extends ShadowEnvironment {
    @Implementation(minSdk=30) protected static boolean isExternalStorageManager() { return false; }
  }
  Context app;
  MainActivity a;
  ActivityController<MainActivity> controller;
  Intent launcher() { return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER); }

  @Before public void before() {
    ShadowSettings.setCanDrawOverlays(true);
    app=RuntimeEnvironment.getApplication();
    // API 21 checks the manifest permission, not Settings.canDrawOverlays().
    Shadows.shadowOf((android.app.Application)app).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);
    app.getSharedPreferences("k",0).edit().clear()
      .putBoolean("permOnboarded",true).putBoolean("dataHidden",true).putBoolean("showRecents",true)
      .putString("tabs","home,apps,games").putBoolean("tabsCustomized",true)
      .putString("homeApps",HOME).putString("dock",DOCK).putString("recents",HOME).commit();
    install(APP,"Secret App",false); install(GAME,"Secret Game",true); install(OTHER,"Visible Other",false);
    boot();
  }
  void install(String pkg, String label, boolean game) {
    ApplicationInfo ai=new ApplicationInfo();
    ai.packageName=pkg; ai.name=pkg; ai.nonLocalizedLabel=label; ai.enabled=true; ai.flags=ApplicationInfo.FLAG_INSTALLED;
    if(game) ai.flags|=ApplicationInfo.FLAG_IS_GAME;
    ResolveInfo ri=new ResolveInfo(); ri.activityInfo=new ActivityInfo();
    ri.activityInfo.packageName=pkg; ri.activityInfo.name=pkg+".Main";
    ri.activityInfo.applicationInfo=ai; ri.activityInfo.enabled=true; ri.activityInfo.exported=true;
    PackageInfo info=new PackageInfo(); info.packageName=pkg; info.applicationInfo=ai;
    info.activities=new ActivityInfo[]{ri.activityInfo};
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
    // Robolectric 4.14.1 installPackage does not clear deletePackage's tombstone.
    // Clear it only as part of simulating this package's actual reinstall.
    pm.getDeletedPackages().remove(pkg);
    pm.installPackage(info);
    pm.addResolveInfoForIntent(launcher(),ri);
    // getLaunchIntentForPackage queries MAIN/LAUNCHER scoped to the package;
    // the unscoped query override used by loadApps does not match that Intent.
    pm.addResolveInfoForIntent(launcher().setPackage(pkg),ri);
    Intent launch=app.getPackageManager().getLaunchIntentForPackage(pkg);
    assertNotNull("fixture package has a launcher before any hiding: "+pkg,launch);
    assertEquals(pkg,launch.getComponent().getPackageName());
  }
  void boot() {
    controller=Robolectric.buildActivity(MainActivity.class); a=controller.get();
    controller.setup().visible(); drain(); layout();
    while(Shadows.shadowOf(a).getNextStartedActivity()!=null) {}
  }
  void stop() {
    OsdDialog.dismissAll();
    if(controller!=null) { controller.pause().stop().destroy(); controller=null; }
    if(a!=null) a.h.removeCallbacksAndMessages(null);
  }
  @After public void after() { stop(); }
  void drain() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
  void layout() {
    a.root.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY));
    a.root.layout(0,0,960,540);
  }
  void page(String id) { a.select(id); drain(); layout(); }
  static View find(View v,String text) {
    if(v instanceof TextView && ((TextView)v).getText().toString().contains(text)) return v;
    if(v instanceof ViewGroup) { ViewGroup g=(ViewGroup)v; for(int i=0;i<g.getChildCount();i++) { View f=find(g.getChildAt(i),text); if(f!=null)return f; } }
    return null;
  }
  static <T> T type(View v,Class<T> cls) {
    if(cls.isInstance(v)) return cls.cast(v);
    if(v instanceof ViewGroup) { ViewGroup g=(ViewGroup)v; for(int i=0;i<g.getChildCount();i++) { T f=type(g.getChildAt(i),cls); if(f!=null)return f; } }
    return null;
  }
  OsdDialog dialog() {
    assertFalse("production OSD must actually be open: "+OsdWindow.lastFailure,OsdDialog.OPEN.isEmpty());
    OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
    assertTrue("production OSD must be showing",d.isShowing());
    assertEquals(OsdWindow.type(app),d.shownType);
    return d;
  }
  void click(String text) { View v=find(dialog().getListView(),text); assertNotNull(text,v); assertTrue(v.performClick()); drain(); layout(); }
  ApplicationInfo info(String pkg) throws Exception { return a.getPackageManager().getApplicationInfo(pkg,0); }
  Set<String> loaded() { a.loadApps(); Set<String> out=new HashSet<String>(); for(ApplicationInfo ai:a.allApps)out.add(ai.packageName); return out; }
  List<String> favorites() { List<String> out=new ArrayList<String>(); if(a.favGrid!=null)for(ApplicationInfo ai:a.favGrid.apps)out.add(ai.packageName); return out; }
  void hide(String pkg) throws Exception { a.itemMenu(info(pkg)); click("Hide"); assertTrue(HiddenApps.get(a.sp).contains(pkg)); }
  void pinsUnchanged() {
    assertEquals(HOME,a.sp.getString("homeApps","")); assertEquals(DOCK,a.sp.getString("dock",""));
    assertEquals(HOME,a.sp.getString("recents",""));
  }
  void completed(ThreadPoolExecutor worker,long before,String operation) throws Exception {
    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
    // Observation only. Enqueuing a sentinel can evict the actual query/open
    // from SearchPanel's capacity-one DiscardOldestPolicy queue.
    while(worker.getCompletedTaskCount()==before&&System.nanoTime()<deadline)Thread.sleep(1);
    assertEquals(operation+" must finish on the real worker",before+1,worker.getCompletedTaskCount());
    assertTrue(operation+" leaves no queued query",worker.getQueue().isEmpty());
  }
  Intent search(String query) throws Exception {
    while(Shadows.shadowOf(a).getNextStartedActivity()!=null) {}
    // Explicitly keep this integration fixture offline. Search clicks a web
    // fallback Intent; autocomplete must never send typed input over HTTP.
    app.getSharedPreferences("search",0).edit().putBoolean("suggestions",false).putBoolean("google",false).commit();
    // Let the real package-scoped prefs broadcast refresh MainActivity first.
    // Do not force-load apps here and conceal a broken production sync path.
    drain();a.openSearch(); OsdDialog d=dialog();
    try {
      EditText input=type(d.getListView(),EditText.class);
      assertNotNull("real search EditText",input); input.setText(query);
      SearchRows rows=type(d.getListView(),SearchRows.class);assertNotNull("real result rows",rows);
      // Observe, never replace, the real panel worker behind its row opener.
      // Observe its real completion count without submitting a competing task.
      // Even zero APP results must await the real apps+files query completion.
      Object opener=ReflectionHelpers.getField(rows,"opener");
      SearchPanel panel=ReflectionHelpers.getField(opener,"this$0");
      assertSame("rows belong to the real open dialog",d,ReflectionHelpers.getField(panel,"dialog"));
      ThreadPoolExecutor worker=ReflectionHelpers.getField(panel,"local");
      long queried=worker.getCompletedTaskCount();
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(220,TimeUnit.MILLISECONDS);
      completed(worker,queried,"local query");
      drain();
      // The real panel publishes its initial relevance mix 110ms after dispatch.
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(110,TimeUnit.MILLISECONDS);
      View target=null;boolean hidden=HiddenApps.get(a.sp).contains(APP);
      for(int n=0;n<rows.getChildCount();n++){
        View row=rows.getChildAt(n);assertTrue(row.getTag() instanceof SearchModel.Entry);
        SearchModel.Entry entry=(SearchModel.Entry)row.getTag();
        if(hidden)assertNotEquals("hidden package excluded from every published row",APP,entry.pkg);
        if(hidden&&entry.kind==SearchModel.WEB&&query.equals(entry.target))target=row;
        if(!hidden&&entry.kind==SearchModel.APP&&APP.equals(entry.pkg))target=row;
      }
      assertNotNull("current production result row for "+query,target);
      assertTrue(target.isFocusable());
      long opened=worker.getCompletedTaskCount();
      assertTrue(target.performClick());
      // WEB opens synchronously. APP must finish its genuine visibility check
      // before its posted UI callback may call the real MainActivity.launch.
      if(!hidden)completed(worker,opened,"APP opening");
      drain();
      Intent result=Shadows.shadowOf(a).getNextStartedActivity();
      assertNotNull("search must start an Activity for "+query,result);return result;
    } finally {d.dismiss();drain();}
  }

  @Test public void hideFromAppsLongPressPreservesOtherMenuActions() throws Exception {
    page("apps");
    RecyclerView rv=type(a.page.view,RecyclerView.class); assertNotNull(rv);
    assertEquals(2,rv.getAdapter().getItemCount());
    View cell=rv.getLayoutManager().findViewByPosition(0); assertNotNull(cell); assertTrue(cell.performLongClick());
    assertNotNull(find(dialog().getListView(),"Move to Games"));
    assertNotNull(find(dialog().getListView(),"Add to Home"));
    assertNotNull(find(dialog().getListView(),"Uninstall"));
    assertNotNull(find(dialog().getListView(),"Hide")); click("Hide");
    rv=type(a.page.view,RecyclerView.class); assertNotNull(rv); assertEquals(1,rv.getAdapter().getItemCount());
    assertFalse(loaded().contains(APP)); assertTrue(loaded().contains(OTHER)); pinsUnchanged();
  }
  @Test public void gamesLongPressAndControllerMenuKeepHideReachable() {
    page("games"); GridView grid=type(a.page.view,GridView.class); assertNotNull(grid); assertEquals(1,grid.getAdapter().getCount());
    View game=grid.getAdapter().getView(0,null,grid); assertTrue(game.performLongClick());
    assertNotNull(find(dialog().getListView(),"Move to Apps")); click("Hide");
    grid=type(a.page.view,GridView.class); assertEquals(0,grid.getAdapter().getCount());
    assertTrue(HiddenApps.get(a.sp).contains(GAME));
    page("apps"); RecyclerView rv=type(a.page.view,RecyclerView.class); View cell=rv.getLayoutManager().findViewByPosition(0);
    assertNotNull(cell); assertTrue(cell.requestFocus());
    View actualFocus=a.getWindow().getDecorView().findFocus();
    assertNotNull("real mounted tree must have focus",actualFocus);
    // IconGrid's outer FrameLayout is not focusable; its mounted app child is.
    ViewParent focusedParent=actualFocus.getParent();
    while(focusedParent!=null && focusedParent!=cell) focusedParent=focusedParent.getParent();
    assertSame("actual focus must belong to this mounted app cell",cell,focusedParent);
    // Mirror actual verified focus, not the nonfocusable RecyclerView wrapper.
    Shadows.shadowOf(a).setCurrentFocus(actualFocus);
    assertSame(actualFocus,a.getCurrentFocus());
    assertTrue(a.onKeyDown(KeyEvent.KEYCODE_BUTTON_START,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_START)));
    assertNotNull(find(dialog().getListView(),"Hide")); pinsUnchanged();
  }
  @Test public void hiddenAppsDisappearFromHomeFavoritesRecentsAndBothDockRows() throws Exception {
    hide(APP); hide(GAME); page("home");
    assertEquals(Arrays.asList(OTHER),favorites());
    assertNull(find(a.page.view,"Secret App")); assertNull(find(a.page.view,"Secret Game"));
    assertNull(find(a.dockRow1.getChildAt(0),"Secret App"));
    assertNull(find(a.dockRow2.getChildAt(0),"Secret Game"));
    assertNotNull(find(a.dockRow1.getChildAt(2),"Visible Other")); pinsUnchanged();
  }
  @Test public void searchSkipsHiddenPackageAndRestoresItAfterUnhide() throws Exception {
    hide(APP); Intent i=search("Secret App");
    assertEquals(Intent.ACTION_VIEW,i.getAction()); assertTrue(i.getDataString().startsWith("https://duckduckgo.com/"));
    HiddenApps.setHidden(a,APP,false); i=search("Secret App");
    assertNotNull(i.getComponent()); assertEquals(APP,i.getComponent().getPackageName());
  }
  @Test public void generalSettingsCheckedListRestoresExactSavedPositions() throws Exception {
    hide(APP); hide(GAME);
    LauncherControls.general(a); click("Hidden apps"); assertTrue(dialog().isShowing());
    View row=find(dialog().getListView(),"Secret App"); assertNotNull(row); assertTrue(row.isFocusable()); assertTrue(row.isClickable());
    assertTrue(((TextView)row).getText().toString().startsWith("\u2611 "));
    row.performClick(); drain(); assertFalse(HiddenApps.get(a.sp).contains(APP)); assertTrue(HiddenApps.get(a.sp).contains(GAME));
    click("Secret Game"); dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick(); drain(); page("home");
    assertEquals(Arrays.asList(APP,GAME,OTHER),favorites());
    assertNotNull(find(a.dockRow1.getChildAt(0),"Secret App"));
    assertNotNull(find(a.dockRow2.getChildAt(0),"Secret Game")); pinsUnchanged();
  }
  @Test public void hideDoesNotUninstallDisableOrChangeComponentState() throws Exception {
    int appState=a.getPackageManager().getApplicationEnabledSetting(APP);
    android.content.ComponentName component=new android.content.ComponentName(APP,APP+".Main");
    int componentState=a.getPackageManager().getComponentEnabledSetting(component);
    hide(APP);
    assertTrue(info(APP).enabled); assertTrue((info(APP).flags&ApplicationInfo.FLAG_INSTALLED)!=0);
    assertEquals(appState,a.getPackageManager().getApplicationEnabledSetting(APP));
    assertEquals(componentState,a.getPackageManager().getComponentEnabledSetting(component));
    assertNotNull(a.getPackageManager().getLaunchIntentForPackage(APP));
    assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test public void hiddenPreferencesSurviveActivityRestartAndReturnInOrder() throws Exception {
    hide(APP); pinsUnchanged(); stop(); boot(); assertFalse(loaded().contains(APP)); page("home");
    assertEquals(Arrays.asList(GAME,OTHER),favorites());
    HiddenApps.setHidden(a,APP,false); stop(); boot(); page("home");
    assertEquals(Arrays.asList(APP,GAME,OTHER),favorites()); pinsUnchanged();
  }
  @Test @Config(sdk=21) public void api21VisibilityPersistence() throws Exception {
    hide(APP); stop(); boot(); assertFalse(loaded().contains(APP));
    HiddenApps.setHidden(a,APP,false); page("home"); assertEquals(Arrays.asList(APP,GAME,OTHER),favorites()); pinsUnchanged();
  }
  @Test @Config(sdk=34, shadows=StorageAccessShadow.class) public void api34VisibilityPersistence() throws Exception {
    hide(GAME); stop(); boot(); page("games");
    assertEquals(0,type(a.page.view,GridView.class).getAdapter().getCount());
    HiddenApps.setHidden(a,GAME,false); page("games"); assertEquals(1,type(a.page.view,GridView.class).getAdapter().getCount());
  }
  @Test public void missingHiddenPackageStaysManagedAndReinstallStaysHidden() throws Exception {
    hide(APP);
    ShadowPackageManager pm=Shadows.shadowOf(a.getPackageManager());
    pm.removeResolveInfosForIntent(launcher(),APP);
    pm.removeResolveInfosForIntent(launcher().setPackage(APP),APP); pm.deletePackage(APP); a.loadApps();
    assertTrue(HiddenApps.get(a.sp).contains(APP));
    HiddenApps.show(a); View missing=find(dialog().getListView(),APP+" (not installed)"); assertNotNull(missing);
    OsdDialog.dismissAll(); install(APP,"Secret App",false);
    assertTrue("reinstall really restored Android package state",(info(APP).flags&ApplicationInfo.FLAG_INSTALLED)!=0);
    assertEquals("Secret App",info(APP).loadLabel(a.getPackageManager()).toString());
    assertFalse(loaded().contains(APP)); page("home"); assertFalse(favorites().contains(APP)); pinsUnchanged();
    HiddenApps.show(a); click("Secret App"); page("home"); assertEquals(Arrays.asList(APP,GAME,OTHER),favorites());
  }
  @Test public void missingPackageCanBeUnhiddenWithoutBeingInstalled() {
    HiddenApps.setHidden(a,"missing.package",true); HiddenApps.show(a); click("missing.package (not installed)");
    assertFalse(HiddenApps.get(a.sp).contains("missing.package"));
  }
  @Test public void gameFilterAndCategoryOverrideRemainIndependent() throws Exception {
    page("apps"); assertEquals(2,type(a.page.view,RecyclerView.class).getAdapter().getItemCount());
    a.sp.edit().putBoolean("hideGamesFromApps",false).apply(); page("apps");
    assertEquals(3,type(a.page.view,RecyclerView.class).getAdapter().getItemCount());
    hide(GAME); page("apps"); assertEquals(2,type(a.page.view,RecyclerView.class).getAdapter().getItemCount());
    page("games"); assertEquals(0,type(a.page.view,GridView.class).getAdapter().getCount());
    a.sp.edit().putString("ov_"+GAME,"apps").apply(); HiddenApps.setHidden(a,GAME,false); page("apps");
    assertEquals(3,type(a.page.view,RecyclerView.class).getAdapter().getItemCount());
    page("games"); assertEquals(0,type(a.page.view,GridView.class).getAdapter().getCount());
  }
  @Test public void folderMembershipIsPreservedButHiddenEntriesDoNotRender() throws Exception {
    a.sp.edit().putStringSet("folders",new HashSet<String>(Arrays.asList("Tools"))).putString("f_Tools",APP+","+OTHER).apply();
    hide(APP); a.openFolder="Tools"; page("apps");
    RecyclerView rv=type(a.page.view,RecyclerView.class); assertNotNull(rv); assertEquals(1,rv.getAdapter().getItemCount());
    assertEquals(APP+","+OTHER,a.sp.getString("f_Tools",""));
    HiddenApps.setHidden(a,APP,false); page("apps");
    assertEquals(2,type(a.page.view,RecyclerView.class).getAdapter().getItemCount());
  }
  @Test public void removingAnotherFavoriteCannotResurrectHiddenPin() throws Exception {
    hide(APP); page("home"); a.removeHomeFavorite(OTHER);
    assertEquals(Arrays.asList(GAME),favorites()); assertTrue(a.favApps().contains(APP));
  }
  @Test public void snapshotMutationDoesNotAlterPersistedSetAndSelfCannotBeHidden() {
    HiddenApps.setHidden(a,APP,true); Set<String> snapshot=HiddenApps.get(a.sp); snapshot.clear();
    assertTrue(HiddenApps.get(a.sp).contains(APP));
    HiddenApps.setHidden(a,a.getPackageName(),true); HiddenApps.setHidden(a,"",true); HiddenApps.setHidden(a,null,true);
    assertEquals(Collections.singleton(APP),HiddenApps.get(a.sp));
  }
  @Test public void contextOnlyUnhideUsesExistingOverlayWithoutLaunchingAnActivity() throws Exception {
    hide(APP); HiddenApps.show(app); click("Secret App");
    assertFalse(HiddenApps.get(a.sp).contains(APP));
    assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    page("home"); assertEquals(Arrays.asList(APP,GAME,OTHER),favorites());
  }
  @Test public void emptyHiddenListHasClearInstructions() {
    HiddenApps.show(a);
    assertNotNull(find(dialog().getListView(),"No hidden apps."));
    assertNotNull(dialog().getButton(DialogInterface.BUTTON_POSITIVE));
  }
}
