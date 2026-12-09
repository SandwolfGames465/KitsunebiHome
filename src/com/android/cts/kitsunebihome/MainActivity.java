package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.appwidget.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.input.InputManager;
import android.net.Uri;
import android.net.TrafficStats;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
  static MainActivity foreground;
  static int ORANGE = Accent.ORANGE; static final int DARK = 0xff232f3e, GRAY = 0xffe3e6e6;
  SharedPreferences sp;
  UpdaterSetup updaterSetup;
  IconDrag iconDrag;
  View iconMenuView;
  IconDrag icons() { if (iconDrag == null) iconDrag = new IconDrag(this); return iconDrag; }
  void cancelIconTouch(MotionEvent e) { super.dispatchTouchEvent(e); }
  LinearLayout root, tabRow, content, hint;
  /** Landscape only: horizontal shell (insets owner) holding the content column (root) and the full-height dock host. Null in portrait. */
  LinearLayout shell; FrameLayout dockHost; boolean builtRight = true;
  StatusIp statusIp;
  boolean windowStarted;
  PublicIpLookup widgetIpLookup = PublicIpLookup.SHARED;
  TabPager pager; PageRecord incoming; HorizontalScrollView tabScroll;
  String cur = "home";
  GuidePager guidePager;
  PageRecord page, building; int pageGen;
  /** Every built tab page that is not on screen, keyed by tab id. Never evicted by use, only by real invalidation or system memory trim. */
  final java.util.LinkedHashMap<String, PageRecord> retained = new java.util.LinkedHashMap<String, PageRecord>();
  boolean preloading, preloadConflict, preloadQueued, lowMemory;
  final Set<String> preloadDeferred = new HashSet<String>();
  FilesPage filesPage;
  List<String> tabs = new ArrayList<String>();
  AppCatalog appCatalog;
  AppCatalog catalog() {
    if (appCatalog == null) appCatalog = new AppCatalog(this, () -> {
      appsDirty = true;
      if (foreground == this) refreshAppsIfDirty();
    });
    return appCatalog;
  }
  List<ApplicationInfo> allApps = new ArrayList<ApplicationInfo>();
  int appsVersion;
  Set<String> gameSet = new HashSet<String>();
  AppWidgetHost host; AppWidgetManager awm; boolean widgetsOk = true, recoOk = true; List<String> fullTabs = new ArrayList<String>();
  Handler h = new Handler(Looper.getMainLooper());
  Runnable dataTick; long lastBytes, lastT; int interval = 3000;
  boolean land;
  TabletLayout tablet;
  TabletLayout tabletDimensions() { return TabletLayout.from(this); }
  private android.hardware.display.DisplayManager.DisplayListener displayListener;
  private boolean displayRecheck;
  /** Display metrics can change without a configuration callback; rebuild only when the tablet classification really differs. */
  void displayChanged(int displayId) {
    if (isFinishing() || isDestroyed() || displayRecheck || displayId != TabletLayout.displayId(this)) return;
    displayRecheck = true;
    h.post(new Runnable() { public void run() {
      displayRecheck = false;
      if (isFinishing() || isDestroyed() || root == null) return;
      if (!TabletLayout.same(tabletDimensions(), tablet)) build();
    }});
  }
  private void watchDisplays() {
    android.hardware.display.DisplayManager dm = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
    if (dm == null) return;
    displayListener = new android.hardware.display.DisplayManager.DisplayListener() {
      public void onDisplayAdded(int id) {}
      public void onDisplayRemoved(int id) {}
      public void onDisplayChanged(int id) { displayChanged(id); }
    };
    dm.registerDisplayListener(displayListener, h);
  }
  private void unwatchDisplays() {
    android.hardware.display.DisplayManager dm = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
    if (dm != null && displayListener != null) dm.unregisterDisplayListener(displayListener);
    displayListener = null;
  }
  // reopen media tabs after permission result

  public int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    PresentationDefaults.ensure(this);
    BackendSetup.snapshot(this);
    SetupPermissionRunner.maybeResume(this);
    watchDisplays();
    UpdaterController.get(this);
    Accent.refresh(this); Accent.watch(this, new Accent.Changed() { public void run() { if (!isFinishing() && !isDestroyed()) accentChanged(); }});
    sp = getSharedPreferences("k", 0);
    DataWidgetVisibility.ensure(sp);
    DocumentLibraries.ensure(sp);
    SearchIndex.get(this).start();
    awm = AppWidgetManager.getInstance(this);
    host = new ClearableHost(this, 1024);
    widgetsOk = detectWidgets();
    recoOk = detectReco();
    String savedTabs = sp.getString("tabs", null); boolean custom = sp.getBoolean("tabsCustomized", false), recoOn = sp.getBoolean("recoEnabled", false);
    boolean televisionDefaults = DevicePresentation.television(this);
    fullTabs.addAll(TabOrder.resolve(savedTabs, custom, recoOn, true, true, true, televisionDefaults));
    tabs.addAll(TabOrder.resolve(savedTabs, custom, recoOn, widgetsOk, recoOk, TabState.detectLiveTv(this), televisionDefaults));
    loadGameList();
    build();
    Intent launch = getIntent();
    if (launch != null && (launch.hasExtra("showOsd") || launch.hasExtra(GlobalOsd.EXTRA_SECTION) || launch.hasExtra("showInputs") || launch.hasExtra("openTab"))) onNewIntent(launch);
    boolean firstInstall = !sp.getBoolean("permOnboarded", false);
    if (firstInstall || !BackendSetup.snapshot(this).answered) {
      // Onboarding bookkeeping is not a launcher appearance preference or cache signature.
      if (firstInstall) getSharedPreferences("onboarding", 0).edit()
        .putBoolean(PermActivity.BUTTON_SETUP_PENDING, true).apply();
      sp.edit().putBoolean("permOnboarded", true).apply();
      startActivity(new Intent(this, PermActivity.class).putExtra("first", true));
    }
  }

  boolean detectWidgets() {
    try {
      PackageManager pm = getPackageManager();
      boolean feat = pm.hasSystemFeature("android.software.app_widgets") || Build.VERSION.SDK_INT < 29;
      boolean pick = pm.resolveActivity(new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK), 0) != null;
      boolean bind = pm.resolveActivity(new Intent("android.appwidget.action.APPWIDGET_BIND"), 0) != null;
      return feat && (pick || bind);
    } catch (Throwable t) { return false; }
  }

  /** TV provider present via PackageManager authority lookup (not a permission or leanback test). Fails closed. */
  boolean detectReco() {
    try { return Build.VERSION.SDK_INT >= 21 && getPackageManager().resolveContentProvider("android.media.tv", 0) != null; }
    catch (Throwable t) { return false; }
  }

  android.content.BroadcastReceiver syncReceiver;
  /** Overlay menus write prefs only. The launcher picks changes up here, from the protected broadcast and on resume. */
  private HybridPresentationPrompt hybridPrompt;
  private boolean builtTelevision;
  private void askHybridPresentation() {
    if (hybridPrompt == null) hybridPrompt = new HybridPresentationPrompt(this);
    hybridPrompt.maybeShow();
  }
  void reloadFromPrefs() {
    if (tabRow == null) return;
    if (builtTelevision != DevicePresentation.television(this)) { build(); return; }
    // The SAW-only player fallback may have written preferences in :player.
    // Refresh the shared cached instance when returning from that process.
    sp = getSharedPreferences("k", Context.MODE_MULTI_PROCESS);
    TabState t = TabState.load(this);
    boolean dirty = prefsDirty();
    if (shell != null && builtRight != dockRight()) { build(); return; }
    if (!builtHeader.equals(headerSig())) { build(); return; }
    if (t.tabs.equals(tabs) && !dirty) return;
    tabs.clear(); tabs.addAll(t.tabs); fullTabs = new ArrayList<String>(t.full);
    // Cancel gestures against the old tab/configuration before keeping a valid active page.
    if (pager != null) pager.abort();
    if (!tabs.contains(cur)) cur = "home";
    refreshTabs(); selectKeepingValid(cur); if (wallpaper != null) wallpaper.refresh(false); if (statusIp != null) statusIp.refresh();
  }
  private String lastPrefSig = "";
  private String preferenceSignature() { return preferenceSignature(null); }
  /** Pages whose output depends on a key. null means every page (unknown keys are global, so a stale page is never kept). */
  private static String[] scopeOf(String k) {
    if (k.equals("homeApps") || k.equals("dock") || k.equals("dockCols") || k.equals("hideDock") || k.equals("dataHidden") || k.equals("dataMode")
        || k.equals("cycleDay") || k.equals("cycleUser") || k.equals("showRecents") || k.equals("recents") || k.startsWith("wh_") || k.startsWith("homew")) return new String[]{"home"};
    if (k.equals("folders") || k.equals("pinnedFolders") || k.equals("iconLocalFolders") || k.equals("iconCustomApps") || k.equals("hideGamesFromApps")
        || k.equals("appsOrder") || k.startsWith("f_") || k.startsWith("ov_")) return new String[]{"home","apps","games"};
    if (k.startsWith("lib_") || k.startsWith("default_")) {
      String kind = k.substring(k.indexOf('_') + 1);
      if (kind.equals("video")) return new String[]{"video","files"};
      if (kind.equals("music") || kind.equals("audiobooks") || kind.equals("books") || kind.equals("documents")) return new String[]{kind};
      return null;
    }
    // Producers: LiveData.save/favs, ChannelOrder, LiveGuide. Consumers: LiveData.load/LiveGuide only.
    if (k.equals("hideOffAir") || k.equals("liveGuideOrder") || k.equals("live_favs") || k.startsWith("live_m3u_") || k.startsWith("live_epg_") || k.startsWith("live_legacy_")) return new String[]{"livetv"};
    // Read only by the player (LivePlaybackSettings); no tab page renders it.
    if (k.equals("liveCacheMs")) return new String[0];
    return null;
  }
  private String preferenceSignature(String pageId) {
    // All menu preferences matter, including data-widget period/IP, media paths
    // and new settings. A short allowlist silently dropped those updates.
    java.util.TreeMap<String,Object> snapshot = new java.util.TreeMap<String,Object>(sp.getAll());
    // Mounted clocks update their text in place. Rebuilding here steals guide focus.
    snapshot.remove(ClockFormat.KEY);
    // Runtime bookkeeping is not a menu/layout change. Health jobs and playlist
    // loads write these after select() took its snapshot, so the first HOME
    // resume used to destroy an otherwise unchanged page (the second did not).
    snapshot.remove("permOnboarded");
    // Tab membership/order is handled per id by pruneRetained; reordering must not rebuild every page.
    snapshot.remove("tabs");
    snapshot.remove("tabsCustomized");
    snapshot.remove("health_probe_cursor");
    snapshot.remove(ChannelHealthJob.SWEEP_ACTIVE);
    snapshot.remove(ChannelHealthJob.SWEEP_CURSOR);
    snapshot.remove(ChannelHealthJob.SWEEP_TOTAL);
    snapshot.remove(ChannelHealthJob.SWEEP_DONE_AT);
    snapshot.remove("chanNumbers");
    snapshot.remove("chanNumVer");
    snapshot.remove("previewChannelId");
    if (pageId != null) {
      for (Iterator<String> it = snapshot.keySet().iterator(); it.hasNext();) {
        String[] scope = scopeOf(it.next());
        if (scope != null && !Arrays.asList(scope).contains(pageId)) it.remove();
      }
    }
    // Apps/Games content also depends on the open folder (navigation state, not a pref).
    if ("apps".equals(pageId) || "games".equals(pageId)) return snapshot.toString() + "|openFolder=" + openFolder;
    return snapshot.toString();
  }
  private boolean prefsDirty() {
    String n = preferenceSignature(); boolean d = !n.equals(lastPrefSig); lastPrefSig = n; return d;
  }

  /** Explicit external launches from overlay menus that need an Activity (pickers, wallpaper). Only run on user selection. */
  void runLauncherAction(String action) {
    if ("wallpaper".equals(action)) { if (wallpaper != null) wallpaper.menu(); }
    else if ("pickHome".equals(action)) { select("home"); pickWidget(false); }
    else if ("pickWidgetsTab".equals(action)) { if (!tabs.contains("widgets")) { tabs.add("widgets"); saveTabs(); } select("widgets"); pickWidget(false); }
    else if ("pickSearch".equals(action)) { pickSearch = true; pickWidgetReal(false); }
    else if ("openLiveTv".equals(action)) { reloadFromPrefs(); select("livetv"); }
    else if (flip48() && "getMoreApps".equals(action)) getMore();
    else if (flip48() && "appsOrder".equals(action)) iconSortMenu();
  }

  void saveTabs() {
    StringBuilder sb = new StringBuilder();
    fullTabs = TabOrder.merge(fullTabs, tabs, widgetsOk, recoOk, TabState.detectLiveTv(this));
    for (String s : fullTabs) { if (sb.length() > 0) sb.append(','); sb.append(s); }
    sp.edit().putString("tabs", sb.toString()).putBoolean("tabsCustomized", true).apply();
  }

  void loadGameList() {
    try {
      BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("games.txt")));
      String l; while ((l = r.readLine()) != null) if (l.trim().length() > 0) gameSet.add(l.trim());
      r.close();
    } catch (Exception e) {}
  }

  void loadApps() {
    AppCatalog cache = catalog(); cache.ensure();
    allApps.clear(); Set<String> hidden = HiddenApps.get(sp);
    for (ApplicationInfo i : cache.sorted) if (!hidden.contains(i.packageName)) allApps.add(i);
    appsVersion++;
  }

  boolean isGame(ApplicationInfo a) {
    String ov = sp.getString("ov_" + a.packageName, null);
    if (ov != null) return ov.equals("games");
    if (Build.VERSION.SDK_INT >= 26 && a.category == ApplicationInfo.CATEGORY_GAME) return true;
    if ((a.flags & ApplicationInfo.FLAG_IS_GAME) != 0) return true;
    return gameSet.contains(a.packageName);
  }

  public GradientDrawable rr(int c, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }

  /** Search-only pill: 24dp stock fill, orange focus outline. Local, not the global focusBg. */
  Drawable searchPill(int base) {
    StateListDrawable s = new StateListDrawable();
    GradientDrawable f = rr(Accent.fill(0x33), 24); f.setStroke(dp(3), ORANGE);
    s.addState(new int[]{android.R.attr.state_focused}, new LayerDrawable(new Drawable[]{rr(base, 24), f}));
    s.addState(new int[]{android.R.attr.state_pressed}, new LayerDrawable(new Drawable[]{rr(base, 24), rr(0x22000000, 24)}));
    s.addState(new int[]{}, rr(base, 24));
    return s;
  }

  public Drawable focusBg(int base) {
    StateListDrawable s = new StateListDrawable();
    GradientDrawable f = rr(Accent.fill(0x33), 8); f.setStroke(dp(3), ORANGE);
    s.addState(new int[]{android.R.attr.state_focused}, f);
    s.addState(new int[]{android.R.attr.state_pressed}, rr(0x22000000, 8));
    s.addState(new int[]{}, rr(base, 8));
    return s;
  }

  LauncherWallpaper wallpaper;
  View dockAvoidance; // alias of active record
  ImageView shopButton;

  /** Builds a real page into its own record. Builders write only record-owned state; no effects until activate. */
  PageRecord buildRecord(String id) {
    PageRecord rec = new PageRecord(id, ++pageGen);
    PageRecord prev = building; building = rec;
    View v;
    try {
    if (id.equals("home")) v = homePage();
    else if (id.equals("apps")) v = appsPage(false);
    else if (id.equals("games")) v = appsPage(true);
    else if (id.equals("widgets")) v = widgetsPage();
    else if (id.equals("recommendations")) v = recoPage();
    else if (id.equals("notifications")) v = NotificationsPage.build(this);
    else if (id.equals("livetv")) v = LiveGuide.build(this);
    else if (id.equals("video") || id.equals("music") || id.equals("audiobooks")) v = MediaPage.build(this, id);
    else if (id.equals("files")) v = filesPage();
    else if (id.startsWith("w:")) v = widgetFull(Integer.parseInt(id.substring(2)));
    else if (id.equals("books") || id.equals("documents")) v = DocumentPage.build(this, id);
    else v = stub(id);
    } finally { building = prev; }
    rec.view = v;
    rec.preferenceSignature = preferenceSignature(id);
    return rec;
  }
  /** A retained record is reusable only while alive, built for the current preferences, and its tab still exists. */
  boolean reusable(PageRecord r) {
    return r != null && !r.destroyed && tabs.contains(r.id) && r.preferenceSignature.equals(preferenceSignature(r.id));
  }
  /** Returns the retained page for id (removing it from retention) or builds a new one. */
  PageRecord obtainRecord(String id) {
    PageRecord r = retained.remove(id);
    if (r != null) {
      if (reusable(r)) { unhostRetained(r); return r; }
      r.destroy(this);
    }
    return buildRecord(id);
  }
  PageRecord retainedHome() { return retained.get("home"); }
  /** Destroys retained pages that are stale (preferences changed) or whose tab was removed. */
  void pruneRetained() {
    for (PageRecord r : new ArrayList<PageRecord>(retained.values())) {
      if (!reusable(r)) { retained.remove(r.id); r.destroy(this); }
    }
  }
  void discardRetainedHome() { discardRetained(); }
  void discardRetained() {
    List<PageRecord> all = new ArrayList<PageRecord>(retained.values()); retained.clear();
    for (PageRecord r : all) r.destroy(this);
  }
  void discardRetained(String id) {
    PageRecord r = retained.remove(id);
    if (r != null) r.destroy(this);
  }
  /** Caller has detached the view. Retention never leaves callbacks running offscreen. */
  void releaseRecord(PageRecord r, boolean retain) {
    if (r == null) return;
    unbind(r); r.deactivate(this); dockDetach(r);
    if (retain && !r.destroyed && reusable(r)) {
      if (r.dockAnimator != null) r.dockAnimator.end();
      for (IconSurface surface : r.iconSurfaces) { surface.refresh++; surface.springs.clear(); }
      hostRetained(r); PageRecord prev = retained.put(r.id, r);
      if (prev != null && prev != r) prev.destroy(this);
    } else r.destroy(this);
  }
  /** Builds every enabled tab that has no retained page yet, one per handler turn, so startup stays responsive. Offscreen only: no activation, ticks or focus. */
  void preloadAll() {
    if (preloadQueued || lowMemory || root == null) return;
    preloadQueued = true;
    h.post(new Runnable() { public void run() {
      preloadQueued = false;
      if (isFinishing() || isDestroyed() || lowMemory || pager == null) return;
      if (pager.isBusy() || iconDrag != null && iconDrag.active) { h.postDelayed(new Runnable() { public void run() { preloadAll(); }}, 250); return; }
      pruneRetained();
      for (String id : new ArrayList<String>(tabs)) {
        if (id.equals(cur) || retained.containsKey(id) || preloadDeferred.contains(id) || TabOrder.unavailable(id, widgetsOk, recoOk, TabState.detectLiveTv(MainActivity.this))) continue;
        PageRecord rec = null;
        preloading = true; preloadConflict = false;
        try { rec = buildRecord(id); } finally { preloading = false; }
        if (preloadConflict) { rec.destroy(MainActivity.this); preloadDeferred.add(id); }
        else {
          hostRetained(rec); measureOffscreen(rec);
          PageRecord prev = retained.put(id, rec); if (prev != null) prev.destroy(MainActivity.this);
        }
        preloadAll(); return;
      }
    }});
  }
  /** Lays a detached page out at the pager size so recyclers bind their first cells before the first visit. */
  void measureOffscreen(PageRecord rec) {
    int w = pager.getWidth(), hh = pager.getHeight();
    if (w <= 0 || hh <= 0 || rec.view == null) return;
    View m = rec.view.getParent() instanceof OffscreenHost ? (View) rec.view.getParent() : rec.view;
    m.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY));
    m.layout(0, 0, w, hh);
  }
  int offscreenRelayouts; private boolean relayoutQueued, relayouting;
  /** Parent of a retained, detached page. Any descendant requestLayout (async data binding) reaches it and schedules one coalesced relayout; no polling. */
  final class OffscreenHost extends FrameLayout {
    OffscreenHost(Context c) { super(c); }
    @Override public void requestLayout() { super.requestLayout(); scheduleOffscreenRelayout(); }
  }
  static boolean offscreenOnly(View v) { ViewParent p = v.getParent(); return p == null || p instanceof OffscreenHost; }
  void hostRetained(PageRecord r) {
    if (r.view == null || r.view.getParent() instanceof OffscreenHost) return;
    OffscreenHost hh = new OffscreenHost(this); hh.addView(r.view, new FrameLayout.LayoutParams(-1, -1));
  }
  void unhostRetained(PageRecord r) {
    if (r.view != null && r.view.getParent() instanceof OffscreenHost) { ((OffscreenHost) r.view.getParent()).removeView(r.view); }
  }
  void scheduleOffscreenRelayout() {
    if (relayoutQueued || relayouting || h == null) return;
    relayoutQueued = true;
    h.post(new Runnable() { public void run() { relayoutQueued = false; if (!isFinishing() && !isDestroyed()) { offscreenRelayouts++; measureRetained(); } }});
  }
  /** Pager size arrives or changes after startup preload: lay out every retained page again so recyclers bind cells at the real size. */
  void measureRetained() {
    relayouting = true;
    try { for (PageRecord r : new ArrayList<PageRecord>(retained.values())) if (!r.destroyed && r.view != null && offscreenOnly(r.view)) measureOffscreen(r); }
    finally { relayouting = false; }
  }
  @Override public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_COMPLETE) { lowMemory = true; discardRetained(); }
  }
  /** Rebinds the activity aliases to the ACTIVE record (read-only mirrors for existing input code). */
  void bind(PageRecord r) {
    favGrid = r.favGrid; dockRow1 = r.dockRow1; dockRow2 = r.dockRow2; dockOpen = r.dockOpen; dockAnimator = r.dockAnimator;
    dockAvoidance = r.dockAvoidance; dataTv = r.dataTv; guidePager = r.guidePager; filesPage = r.filesPage; dataTick = r.dataTick;
    dockAttach(r);
  }
  /** Clears aliases only if they still point at the given record's objects. */
  void unbind(PageRecord r) {
    if (favGrid == r.favGrid) favGrid = null; if (dockRow1 == r.dockRow1) dockRow1 = null; if (dockRow2 == r.dockRow2) dockRow2 = null;
    if (dockAnimator == r.dockAnimator) dockAnimator = null; if (dockAvoidance == r.dockAvoidance) dockAvoidance = null;
    if (dataTv == r.dataTv) dataTv = null; if (guidePager == r.guidePager) guidePager = null;
    if (filesPage == r.filesPage) filesPage = null; if (dataTick == r.dataTick) dataTick = null;
  }
  View unavailableIfDuplicate(int id) {
    PageRecord r = owner(); boolean dup = awm != null && widgetsOk && awm.getAppWidgetInfo(id) != null;
    if (!dup) return null;
    TextView t = new TextView(this); t.setText("Widget unavailable"); t.setTextColor(0xffffffff); t.setPadding(dp(12), dp(8), dp(12), dp(8)); t.setLayoutParams(new LinearLayout.LayoutParams(-1, -2)); return t;
  }
  /** Makes an already built neighbor the visible page: same root view, no rebuild. Old record stays alive but inactive. */
  void promote(PageRecord next) {
    PageRecord old = page;
    if (old == next || next.destroyed) return;
    preloadDeferred.clear();
    if (old != null) old.deactivate(this);
    page = next; cur = next.id; refreshTabs();
    bind(next); next.activate(this); prefsDirty();
    pruneRetained(); preloadAll();
  }
  PageRecord owner() { return building != null ? building : page; }
  /** Read-only duplicate detection: true when this widget id is already hosted by another alive record or earlier in this page. */
  boolean duplicateWidget(int id) {
    if (id == sp.getInt("searchWidget", -1)) return true; // header search slot owns this host view
    PageRecord r = owner();
    if (page != null && page != r && page.alive() && page.widgetIds.contains(id)) { if (preloading) preloadConflict = true; return true; }
    if (incoming != null && incoming != r && incoming.alive() && incoming.widgetIds.contains(id)) { if (preloading) preloadConflict = true; return true; }
    if (preloading && r != null) {
      // Background preload never steals a widget host view from a live page.
      for (PageRecord x : retained.values()) if (x != r && x.alive() && x.widgetIds.contains(id)) { preloadConflict = true; return true; }
      if (page != null && page != r && page.alive() && page.widgetIds.contains(id)) { preloadConflict = true; return true; }
    }
    // A newly requested host view takes precedence over a detached cached page.
    for (PageRecord x : new ArrayList<PageRecord>(retained.values())) if (x != r && x.widgetIds.contains(id)) discardRetained(x.id);
    if (r == null) return false;
    if (r.widgetIds.contains(id)) return true;
    r.widgetIds.add(id); return false;
  }

  /** Accent changed live: no rebuild (would drop focus/page/scroll/widgets). Draw-time views repaint; built views pick it up at their next natural rebuild. */
  void accentChanged() { View d = getWindow().getDecorView(); invalidateTree(d); }
  static void invalidateTree(View v) { v.invalidate(); if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) invalidateTree(g.getChildAt(i)); } }

  /** Exposes the public protected clearViews() so a full structural rebuild drops stale retained host views. */
  static final class ClearableHost extends AppWidgetHost {
    ClearableHost(Context c, int id) { super(c, id); }
    void dropRetainedViews() { clearViews(); }
  }
  /** Pads v by the CURRENT visible system insets (bars shown now, cutout, IME). Hidden bars contribute zero, so no empty strip
   * is reserved. Never uses stable or ignoring-visibility values, which stay non-zero while bars are hidden. */
  static void fitVisibleInsets(final View v) {
    v.setFitsSystemWindows(false);
    v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
      @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets in) {
        boolean newCapability = DeviceClassification.observe(view.getContext(), in);
        if (newCapability && view.getContext() instanceof MainActivity) {
          final MainActivity a = (MainActivity) view.getContext();
          view.post(new Runnable() { public void run() { if (foreground == a) a.askHybridPresentation(); } });
        }
        int l, tp, r, b;
        if (Build.VERSION.SDK_INT >= 30) {
          android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
          l = i.left; tp = i.top; r = i.right; b = i.bottom;
        } else { l = in.getSystemWindowInsetLeft(); tp = in.getSystemWindowInsetTop(); r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom(); }
        if (view.getPaddingLeft() != l || view.getPaddingTop() != tp || view.getPaddingRight() != r || view.getPaddingBottom() != b) view.setPadding(l, tp, r, b);
        return Build.VERSION.SDK_INT >= 30 ? WindowInsets.CONSUMED : in.consumeSystemWindowInsets();
      }
    });
  }
  void build() {
    builtTelevision = DevicePresentation.television(this);
    if (iconDrag != null) iconDrag.cancel();
    boolean restartStatusIp = statusIp != null && statusIp.started;
    if (statusIp != null) statusIp.stop();
    if (pager != null) pager.abort();
    discardRetainedHome();
    if (host instanceof ClearableHost) ((ClearableHost) host).dropRetainedViews(); // full rebuild recreates every host view
    land = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    tablet = tabletDimensions();
    root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0);
    fitVisibleInsets(root);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
    // header: search bar (optional), shop (optional), menu, tabs
    final boolean hideSearch = headerHideSearch(), hideShop = headerHideShop();
    builtHeader = headerSig();
    LinearLayout.LayoutParams sl;
    if (!hideSearch) {
      TextView search = new TextView(this);
      search.setText("  Search Device, Web...");
      if (nowPlaying == null) nowPlaying = new NowPlaying(this);
      nowPlaying.bind(search);
      if (windowStarted) nowPlaying.start();
      search.setTextColor(0xffffffff); shadow(search); search.setTextSize(16);
      search.setGravity(Gravity.CENTER_VERTICAL); search.setPadding(dp(14), 0, dp(14), 0);
      search.setBackground(searchPill(0x66000000)); search.setFocusable(true); search.setFocusableInTouchMode(false); search.setClickable(true);
      search.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openSearch(); }});
      LinearLayout sr = new LinearLayout(this); sr.setGravity(Gravity.CENTER_VERTICAL);
      sl = new LinearLayout.LayoutParams(0, tablet == null || land ? dp(48) : tablet.search, 1); sl.gravity = Gravity.CENTER_VERTICAL; sl.setMargins(0, 0, dp(4), 0); sr.addView(searchSlot(search), sl);
      shopButton = hideShop ? null : LauncherControls.shopButton(this); if (shopButton != null) sr.addView(shopButton);
      if (!compact()) sr.addView(LauncherControls.menuButton(this));
      LinearLayout.LayoutParams srl = new LinearLayout.LayoutParams(-1, -2); srl.setMargins(dp(12), dp(10), dp(8), dp(6)); root.addView(sr, srl);
    } else {
      // Hidden search: no custom widget host view is inflated, and the old stock text view is released.
      if (nowPlaying != null) nowPlaying.unbind();
      shopButton = hideShop ? null : LauncherControls.shopButton(this);
    }
    // tab row
    LinearLayout tr = new LinearLayout(this); tr.setOrientation(LinearLayout.HORIZONTAL);
    tr.setGravity(Gravity.CENTER_VERTICAL);
    HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); tabScroll = hs;
    tabRow = new TabRow(this); hs.addView(tabRow);
    tr.addView(hs, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams trl = new LinearLayout.LayoutParams(-1, -2);
    if (hideSearch) {
      if (shopButton != null) tr.addView(shopButton);
      if (!compact()) tr.addView(LauncherControls.menuButton(this));
      trl.setMargins(0, dp(10), dp(8), 0);
    }
    if (flip48()) { trl.height = 18; trl.setMargins(0, 0, 0, 0); }
    root.addView(tr, trl);
    content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
    content.setClipChildren(true);
    content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View x, int l, int t, int r, int b, int ol, int ot, int or, int ob) { x.setClipBounds(new Rect(0, 0, r - l, b - t)); }});
    pager = new TabPager(this); content.addView(pager, new LinearLayout.LayoutParams(-1, -1));
    pager.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { if (r - l != or - ol || b - t != ob - ot) measureRetained(); }});
    root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
    hint = new LinearLayout(this); hint.setBackgroundColor(DARK);
    LinearLayout statusStrip = new LinearLayout(this); statusStrip.setBackgroundColor(DARK);
    statusStrip.setGravity(Gravity.CENTER_VERTICAL);
    root.addView(statusStrip, new LinearLayout.LayoutParams(-1, -2));
    statusStrip.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
    TextView ipLabel = new TextView(this); ipLabel.setTextColor(0xffffffff); ipLabel.setSingleLine(true);
    ipLabel.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); ipLabel.setPadding(dp(12), dp(6), dp(12), dp(6));
    ipLabel.setVisibility(View.GONE); statusStrip.addView(ipLabel, new LinearLayout.LayoutParams(-2, -2));
    statusIp = new StatusIp(this, ipLabel);
    if (restartStatusIp) statusIp.start();
    if (wallpaper == null) wallpaper = new LauncherWallpaper(this);
    View ui = root; shell = null; dockHost = null;
    if (land) {
      // The shell owns the system-bar padding so the dock spans the safe height beside search, tabs, content and status.
      root.setFitsSystemWindows(false);
      shell = new LinearLayout(this); shell.setOrientation(LinearLayout.HORIZONTAL); shell.setBackgroundColor(0); fitVisibleInsets(shell);
      dockHost = new FrameLayout(this); dockHost.setVisibility(View.GONE); dockHost.setClipChildren(true);
      LinearLayout.LayoutParams hostLp = new LinearLayout.LayoutParams(dockWidth(), -1);
      LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, -1, 1);
      builtRight = dockRight();
      if (dockRight()) { shell.addView(root, colLp); shell.addView(dockHost, hostLp); }
      else { shell.addView(dockHost, hostLp); shell.addView(root, colLp); }
      ui = shell;
    }
    wallpaper.attach(ui);
    refreshTabs(); select(cur); updateHint();
  }

  void shadow(TextView t) { t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); }
  View iconBtn(String label, View.OnClickListener c) {
    TextView t = new TextView(this); t.setText(label); t.setTextSize(land ? 16 : 13); t.setTextColor(0xffffffff); shadow(t);
    t.setPadding(dp(12), dp(8), dp(12), dp(8)); t.setBackground(focusBg(0)); t.setFocusable(true); t.setOnClickListener(c);
    return t;
  }

  String tabName(String id) {
    if (id.startsWith("w:")) return "Widget";
    if (id.equals("audiobooks")) return "Audiobooks"; if (id.equals("books")) return "Books"; if (id.equals("documents")) return "Documents"; if (id.equals("livetv")) return "Live TV";
    return id.substring(0, 1).toUpperCase() + id.substring(1);
  }

  String neighbor(int d) { int i = tabs.indexOf(cur) + d; return tabs.indexOf(cur) >= 0 && i >= 0 && i < tabs.size() ? tabs.get(i) : null; }
  /** Pager progress: underline and tab strip follow the finger; dir 0 means idle on the current tab. */
  void tabProgress(int d, float frac) {
    if (!(tabRow instanceof TabRow)) return;
    TabRow r = (TabRow) tabRow; r.dir = d; r.frac = frac; r.invalidate();
    r.centerAfterLayout = true;
    centerPagerTabs(r, false);
  }
  private void centerPagerTabs(TabRow r, boolean laidOut) {
    int a = r.indexOf(cur), b = r.dir == 0 ? a : r.indexOf(neighbor(r.dir));
    if (a < 0 || b < 0 || tabScroll == null) return;
    View va = r.getChildAt(a), vb = r.getChildAt(b);
    if ((!laidOut && r.isLayoutRequested()) || va.getWidth() == 0 || vb.getWidth() == 0 || tabScroll.getWidth() == 0) return;
    float c = (va.getLeft() + va.getWidth() / 2f) * (1 - r.frac) + (vb.getLeft() + vb.getWidth() / 2f) * r.frac;
    int max = Math.max(0, r.getWidth() - tabScroll.getWidth());
    tabScroll.scrollTo(Math.max(0, Math.min(max, Math.round(c - tabScroll.getWidth() / 2f))), 0);
    r.centerAfterLayout = false;
  }
  class TabRow extends LinearLayout {
    boolean centerAfterLayout;
    int dir; float frac; Paint bar = new Paint(); { bar.setColor(ORANGE); }
    TabRow(Context c) { super(c); setWillNotDraw(false); }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
      super.onLayout(changed, l, t, r, b);
      // Pager promotion rebuilds labels. Their widths must exist before centering.
      if (centerAfterLayout) centerPagerTabs(this, true);
    }
    int indexOf(String id) { for (int i = 0; id != null && i < getChildCount(); i++) if (id.equals(getChildAt(i).getTag())) return i; return -1; }
    @Override protected void dispatchDraw(Canvas c) {
      super.dispatchDraw(c);
      int i = indexOf(cur); if (i < 0) return;
      int j = dir == 0 ? i : indexOf(neighbor(dir)); if (j < 0) j = i;
      View a = getChildAt(i), b = getChildAt(j); float f = j == i ? 0 : frac;
      float l = a.getLeft() * (1 - f) + b.getLeft() * f, r = a.getRight() * (1 - f) + b.getRight() * f;
      c.drawRect(l + dp(8), getHeight() - dp(3), r - dp(8), getHeight(), bar);
    }
  }
  static GridView findGrid(View v) {
    if (v instanceof GridView) return (GridView) v;
    if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) { GridView r = findGrid(g.getChildAt(i)); if (r != null) return r; } }
    return null;
  }
  void refreshTabs() {
    if (tabRow instanceof TabRow) ((TabRow) tabRow).centerAfterLayout = false;
    tabRow.removeAllViews();
    for (final String id : tabs) {
      TextView t = new TextView(this);
      t.setText(tabName(id)); t.setTextSize(land ? 20 : 16);
      boolean on = id.equals(cur);
      t.setTextColor(on ? ORANGE : 0xffffffff); shadow(t); t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
      t.setPadding(dp(14), dp(10), dp(14), dp(8));
      if (tablet != null && !land) {
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, tablet.tabText);
        t.setPadding(tablet.tabHorizontal, tablet.tabVertical, tablet.tabHorizontal, tablet.tabVertical);
      }
      t.setBackground(focusBg(0));
      t.setFocusable(true); t.setClickable(true); t.setTag(id);
      t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        // A tab tap is navigation, not a settings/catalog refresh request.
        if (id.equals(cur)) { if (pager != null) pager.abort(); return; }
        select(id);
      }});
      t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { tabMenu(id); return true; }});
      if (id.equals("games")) t.setOnKeyListener(new View.OnKeyListener() { public boolean onKey(View v, int k, KeyEvent e) {
        // Games uses a plain GridView, so geometric search from the label can miss it; enter its first loaded cell explicitly.
        if (k != KeyEvent.KEYCODE_DPAD_DOWN || !"games".equals(cur)) return false;
        GridView gv = findGrid(content);
        if (gv == null || gv.getCount() <= 0 || !gv.isShown()) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (!gv.requestFocus()) return false;
        gv.setSelection(0);
        return gv.hasFocus();
      }});
      if (flip48()) {
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 12);
        t.setPadding(0, 0, 0, 0); t.setGravity(Gravity.CENTER);
        t.setMaxLines(1); t.setHorizontallyScrolling(false);
        tabRow.addView(t, new LinearLayout.LayoutParams(60, 18));
      } else tabRow.addView(t);
    }
  }

  Drawable underline() {
    GradientDrawable g = new GradientDrawable(); g.setColor(ORANGE);
    LayerDrawable l = new LayerDrawable(new Drawable[]{g});
    l.setLayerInset(0, dp(8), 0, dp(8), 0);
    // draw only bottom 3dp: wrap in gravity clip
    ClipDrawable c = new ClipDrawable(l, Gravity.BOTTOM, ClipDrawable.VERTICAL); c.setLevel(1000);
    return new BottomLine();
  }

  class BottomLine extends Drawable {
    Paint p = new Paint(); { p.setColor(ORANGE); }
    public void draw(Canvas c) { Rect r = getBounds(); c.drawRect(r.left + dp(8), r.bottom - dp(3), r.right - dp(8), r.bottom, p); }
    public void setAlpha(int a) {} public void setColorFilter(ColorFilter f) {}
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }

  void tabMenu(final String id) {
    final String[] o = {"Move left", "Move right", "Remove tab"};
    new OsdDialog.Builder(this).setTitle(tabName(id)).setItems(o, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        int i = tabs.indexOf(id);
        if (w == 0 && i > 0) Collections.swap(tabs, i, i - 1);
        if (w == 1 && i < tabs.size() - 1) Collections.swap(tabs, i, i + 1);
        if (w == 2 && !id.equals("home")) { cur = TabOrder.remove(tabs, cur, id); if (id.equals("recommendations")) sp.edit().putBoolean("recoEnabled", false).apply(); }
        saveTabs(); refreshTabs(); selectKeepingValid(cur);
      }}).show();
  }

  void addTab() {
    final List<String> avail = TabOrder.available(tabs, widgetsOk, recoOk, TabState.detectLiveTv(this));
    if (widgetsOk) avail.add("(fullscreen widget page)");
    if (avail.isEmpty()) { Toast.makeText(this, "All tabs are already shown", Toast.LENGTH_SHORT).show(); return; }
    new OsdDialog.Builder(this).setTitle("Add tab").setItems(avail.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String s = avail.get(w);
        if (widgetsOk && s.equals("(fullscreen widget page)")) { pickWidget(true); return; }
        if (s.equals("recommendations")) sp.edit().putBoolean("recoEnabled", true).apply();
        tabs.add(s); saveTabs(); refreshTabs();
      }}).show();
  }

  /** Tab or setting changes keep the active page, adapter, cells and scroll when its own signature is unchanged. Intentional refreshes still call select(). */
  void selectKeepingValid(String id) {
    if (page != null && !page.destroyed && page.id.equals(id) && reusable(page)) { pruneRetained(); preloadAll(); }
    else select(id);
  }
  public void select(String id) {
    preloadDeferred.clear();
    if (iconDrag != null) iconDrag.cancel();
    if (TabOrder.unavailable(id, widgetsOk, recoOk, TabState.detectLiveTv(this))) id = "home";
    if ("livetv".equals(id)) ChannelHealthJob.kick(this);
    // Tab-triggered switch: keep focus on the selected tab button (never fall to Search).
    final boolean fromTab = tabRow != null && tabRow.hasFocus();
    int oldFocus = root.getDescendantFocusability();
    if (fromTab) root.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    try {
    if (page != null && !cur.equals(id)) LauncherProbe.get(this).pulse(LauncherProbe.PAGING, pager, 220);
    pager.abort();
    PageRecord old = page;
    pruneRetained();
    if (old != null) { pager.removeView(old.view); releaseRecord(old, !old.id.equals(id)); }
    cur = id; refreshTabs();
    PageRecord rec = obtainRecord(id); page = rec; View v = rec.view;
    pager.setPage(v);
    bind(rec); rec.activate(this); prefsDirty();
    preloadAll();
    } finally { if (fromTab) root.setDescendantFocusability(oldFocus); }
    if (fromTab) {
      for (int i = 0; i < tabRow.getChildCount(); i++) { View tv = tabRow.getChildAt(i); if (id.equals(tv.getTag())) { tv.requestFocus(); break; } }
    }
  }

  View filesPage() { FilesPage f = new FilesPage(this); owner().filesPage = f; return f; }

  View recoPage() { return RecoPage.build(this); }

  View stub(String id) {
    TextView t = new TextView(this); t.setGravity(Gravity.CENTER); t.setTextSize(18); t.setPadding(dp(24), dp(24), dp(24), dp(24));
    String m = id.equals("books") ? "Books (ePUB reader): not implemented yet."
      : id.equals("livetv") ? "Live TV: not implemented yet.\nPlanned: exactly 3 M3U/M3U8 slots + XMLTV, libVLC."
      : tabName(id) + ": media playback via libVLC is not implemented yet (stub).";
    t.setText(m); return t;
  }

  static final int DOCK_MAX = 16;
  static final String DOCK_SIDE_KEY = "landDockSide";
  /** Landscape dock side, default right. Only the literal "left" selects left. */
  /** Header structure preferences. Defaults are off; an explicit stored value always wins. */
  boolean compact() { return CompactClass.is(this); }
  boolean flip48() { return compact() && !land; }
  boolean headerHideSearch() { return sp.getBoolean(HIDE_SEARCH_KEY, compact()); }
  boolean headerHideShop() { return sp.getBoolean(HIDE_SHOP_KEY, compact()); }
  static final String HIDE_SEARCH_KEY = "hideSearch", HIDE_SHOP_KEY = "hideShop";
  String builtHeader = "";
  String headerSig() { return headerHideSearch() + "/" + headerHideShop() + "/" + compact(); }
  boolean dockRight() { return !"left".equals(sp.getString(DOCK_SIDE_KEY, "right")); }
  /** Dock column width. Only the size tier varies it, placement and behavior are shared. */
  int dockWidth() { int icon = tablet != null ? tablet.icon : dp(56); return 2 * Math.max(dp(88), icon + dp(28)); }
  /** The view whose padding is the system-bar inset: the landscape shell, else the root column. */
  View insetRoot() { return shell != null ? shell : root; }
  /** Shows exactly the given record's landscape dock in the host (or hides the host). Never leaves another page's dock behind. */
  void dockAttach(PageRecord r) {
    if (dockHost == null) return;
    View want = r != null && !r.destroyed && r.dockVertical ? r.dockBox : null;
    for (int i = dockHost.getChildCount() - 1; i >= 0; i--) if (dockHost.getChildAt(i) != want) dockHost.removeViewAt(i);
    if (want != null && want.getParent() != dockHost) {
      if (want.getParent() instanceof ViewGroup) ((ViewGroup) want.getParent()).removeView(want);
      dockHost.addView(want, new FrameLayout.LayoutParams(-1, -1));
    }
    if (want != null) sideDockExtent(r, sideColumns(r).revealWidth);
    dockHost.setVisibility(want != null ? View.VISIBLE : View.GONE);
  }
  /** Removes this record's dock from whichever host holds it, without touching another record's dock. */
  void dockDetach(PageRecord r) {
    if (r == null || r.dockBox == null || !r.dockVertical) return; // portrait bottom dock stays in its retained page
    if (r.dockBox.getParent() instanceof ViewGroup) ((ViewGroup) r.dockBox.getParent()).removeView(r.dockBox);
    if (dockHost != null && dockHost.getChildCount() == 0) dockHost.setVisibility(View.GONE);
  }
  /** The view that owns the dock glass for the bound record: the hosted side dock, else the bottom dock box above row 1. Null if none. */
  View dockGlassHost() {
    if (page != null && page.dockVertical) return page.dockBox;
    return dockRow1 != null && dockRow1.getParent() instanceof View ? (View) dockRow1.getParent() : null;
  }
  /** Nearest visible Home grid item to a dock slot's height, for Left/Right from the side dock back into the grid. Null if none. */
  View gridNear(PageRecord r, View from) {
    if (r == null || r.favGrid == null || r.favGrid.rv == null) return null;
    androidx.recyclerview.widget.RecyclerView rv = r.favGrid.rv;
    int[] fl = new int[2]; from.getLocationOnScreen(fl); float y = fl[1] + from.getHeight() / 2f;
    boolean towardGrid = dockRight();
    View best = null; float bd = Float.MAX_VALUE; int[] cl = new int[2]; Rect vis = new Rect();
    for (int i = 0; i < rv.getChildCount(); i++) {
      View c = rv.getChildAt(i); if (c.getWidth() <= 0 || rv.getChildAdapterPosition(c) < r.favGrid.headerCount() || !c.getGlobalVisibleRect(vis)) continue; c = IconGrid.focusTarget(c); if (c == null || !c.isFocusable()) continue;
      c.getLocationOnScreen(cl); float d = Math.abs(cl[1] + c.getHeight() / 2f - y);
      // tie-break toward the column nearest the dock
      float xr = dockRight() ? -cl[0] : cl[0]; d += xr * 0.0001f;
      if (d < bd) { bd = d; best = c; }
    }
    return best;
  }
  /** Dock slot whose centre is nearest the item's vertical centre, for key traversal into the side dock. Null when none. */
  View dockSlotNear(PageRecord r, View from) {
    if (r == null || r.dock == null || r.dockBox == null || !r.dockVertical || r.dockBox.getParent() != dockHost) return null;
    int[] fl = new int[2]; from.getLocationOnScreen(fl); float y = fl[1] + from.getHeight() / 2f;
    View best = null; float bd = Float.MAX_VALUE; Rect clip = new Rect(); int[] sl = new int[2];
    for (int slot = 0; slot < Math.min(r.dock.columns, r.dock.slots.size()); slot++) {
      View v = r.dock.slots.get(slot);
      if (!v.isFocusable() || !v.getGlobalVisibleRect(clip)) continue;
      v.getLocationOnScreen(sl); float d = Math.abs(sl[1] + v.getHeight() / 2f - y);
      if (d < bd) { bd = d; best = v; }
    }
    if (best == null) for (View v : r.dock.slots) if (v.isFocusable()) { best = v; break; }
    return best;
  }
  /** Dock icons per row: 3 to 8, default 5. Each dock row holds this many slots. */
  int dockCols() { return Math.max(3, Math.min(8, sp.getInt("dockCols", 5))); }

  int cols() {
    return land ? 8 : 5;
  }

  /** Home and Apps use the portrait-width class, not the current wide window width. */
  int homeAppsCols() {
    if (compact()) return 3;
    if (tablet != null) return tablet.columns;
    if (PhonePortraitCell.enabled(this)) return 4;
    int sw = getResources().getConfiguration().smallestScreenWidthDp;
    if (sw < 320) return cols();
    return land ? (sw < 384 ? 7 : 8) : (sw < 384 ? 4 : 5);
  }

  View homePage() {
    loadApps();
    RelativeLayout p = new RelativeLayout(this);
    // widgets above icons
    LinearLayout wl = new LinearLayout(this); wl.setOrientation(LinearLayout.VERTICAL); wl.setPadding(dp(12), 0, dp(12), 0);
    wl.addView(dataWidget());
    View inputs = HostInputs.widget(this, "home"); if (inputs != null) wl.addView(inputs);
    if (widgetsOk) for (int id : intList("homew")) { View v = widgetBox(id, "homew", 110); if (v != null) { LinearLayout.LayoutParams wlp = (LinearLayout.LayoutParams) v.getLayoutParams(); wlp.bottomMargin = dp(4); wl.addView(v, wlp); } }
    TextView add = new TextView(this); add.setText("+ Add widget"); add.setTextColor(0xffffffff); shadow(add); add.setPadding(dp(8), dp(6), dp(8), dp(6)); add.setFocusable(true); add.setBackground(focusBg(0));
    add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { addChoice(); }});
    boolean canAdd = widgetsOk || !HostInputs.detected(this).isEmpty();
    if (canAdd && WidgetButtons.shown(this, "home")) wl.addView(add);
    if (canAdd) { wl.setLongClickable(true); wl.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { addChoice(); return true; }}); }
    LinearLayout header = new LinearLayout(this); header.setOrientation(LinearLayout.VERTICAL);
    boolean dataVisible = !sp.getBoolean("dataHidden", false);
    int area = HomeFavoritesPolicy.widgetArea(widgetsOk, dataVisible, inputs != null, widgetsOk ? intList("homew").size() : 0, canAdd && WidgetButtons.shown(this, "home"));
    if (area == HomeFavoritesPolicy.WRAP) header.addView(wl, new LinearLayout.LayoutParams(-1, -2));
    else if (canAdd) { p.setLongClickable(true); p.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { addChoice(); return true; }}); }
    // recents
    HorizontalScrollView rs = new HorizontalScrollView(this); rs.setHorizontalScrollBarEnabled(false);
    LinearLayout rl = new LinearLayout(this); rs.addView(rl);
    List<String> rec = sp.getBoolean("showRecents", false) ? recents() : new ArrayList<String>(); int n = 0;
    Set<String> hidden = HiddenApps.get(sp);
    for (String pkg : rec) { if (hidden.contains(pkg)) continue; try { ApplicationInfo a = getPackageManager().getApplicationInfo(pkg, 0); rl.addView(cell(a, dp(84))); } catch (Exception e) {} }
    if (!rec.isEmpty()) header.addView(rs, new LinearLayout.LayoutParams(-1, -2));
    // grid: non-hidden apps
    List<ApplicationInfo> l = new ArrayList<ApplicationInfo>();
    for (String pk : favApps()) { if (hidden.contains(pk)) continue; try { l.add(getPackageManager().getApplicationInfo(pk, 0)); } catch (Exception e) {} }
    final PageRecord r = owner();
    r.favGrid = HomeFavoritesGrid.build(this, l, homeAppsCols(), header.getChildCount() == 0 ? null : header); r.favGrid.owner = r;
    // The scroller is bounded by the dock, never measured from its widget content.
    RelativeLayout.LayoutParams viewport = new RelativeLayout.LayoutParams(-1, -1);
    // Dock grows upward, revealing row 2 below the always-visible row 1.
    if (compact() || sp.getBoolean("hideDock", false)) { p.addView(r.favGrid.rv, viewport); return p; }
    if (land) return landscapeDock(p, r, viewport);
    DockBox d = new DockBox(this); d.setOrientation(LinearLayout.VERTICAL);
    if (AeroDockBackground.enabled(sp)) { AeroDockBackground ab = new AeroDockBackground(this, d); d.setBackground(ab); ab.ensure(); }
    else d.setBackgroundColor(0x11000000);
    final GridLayout g1 = new GridLayout(this); final int dc = dockCols(); g1.setColumnCount(dc); g1.setRowCount(1);
    final GridLayout g2 = new GridLayout(this); g2.setColumnCount(dc); g2.setRowCount(1);
    r.dockAvoidance = d; r.dockBox = d;
    r.dockRow1 = g1; r.dockRow2 = g2; g2.setVisibility(View.GONE);
    d.addView(g1, new LinearLayout.LayoutParams(-1, -2));
    d.addView(g2, new LinearLayout.LayoutParams(-1, 0));
    r.dock = new IconDock(this, r, d, g1, g2, dc, false);
    d.setId(View.generateViewId());
    RelativeLayout.LayoutParams dockBounds = new RelativeLayout.LayoutParams(-1, -2);
    dockBounds.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
    p.addView(d, dockBounds);
    viewport.addRule(RelativeLayout.ABOVE, d.getId());
    p.addView(r.favGrid.rv, viewport);
    return p;
  }

  /** Landscape: the dock is built here but stays detached until its record is the active page, then lives in dockHost. */
  View landscapeDock(RelativeLayout p, PageRecord r, RelativeLayout.LayoutParams viewport) {
    DockBox d = new DockBox(this); d.setOrientation(LinearLayout.VERTICAL); d.vertical = true;
    AeroDockBackground ab = null;
    if (AeroDockBackground.enabled(sp)) { ab = new AeroDockBackground(this, d); ab.edge = dockRight() ? AeroDockBackground.EDGE_LEFT : AeroDockBackground.EDGE_RIGHT; d.setBackground(ab); ab.ensure(); }
    else d.setBackgroundColor(0x11000000);
    final int dc = dockCols();
    GridLayout g1 = new GridLayout(this); g1.setColumnCount(1);
    GridLayout g2 = new GridLayout(this); g2.setColumnCount(1);
    SideDockColumns columns = new SideDockColumns(this, g1, g2, dc, dockRight());
    columns.columnWidth = dockWidth() / 2;
    g2.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    g2.setVisibility(View.GONE);
    d.addView(columns, new LinearLayout.LayoutParams(-1, -1));
    r.dockAvoidance = d; r.dockBox = d; r.dockVertical = true; r.dockScroll = null; r.dockOpen = false;
    r.dockRow1 = g1; r.dockRow2 = g2;
    r.dock = new IconDock(this, r, d, g1, g2, dc, true);
    p.addView(r.favGrid.rv, viewport);
    return p;
  }

  boolean dockOpen; GridLayout dockRow1, dockRow2; HomeFavoritesGrid favGrid;
  android.animation.ValueAnimator dockAnimator;
  void setDock(final boolean open) {
    if (compact() || sp.getBoolean("hideDock", false)) return;
    final PageRecord rec = page; if (rec == null || !rec.active) return;
    final GridLayout r = rec.dockRow2; if (r == null || open == rec.dockOpen) return;
    if (rec.dockAnimator != null) { rec.dockAnimator.cancel(); rec.dockAnimator = null; }
    rec.dockOpen = open; dockOpen = open;
    if (!open) {
      View focused = r.findFocus();
      if (focused != null && rec.dockRow1 != null) {
        while (focused.getParent() != r && focused.getParent() instanceof View) focused = (View) focused.getParent();
        int column = Math.max(0, r.indexOfChild(focused));
        rec.dockRow1.getChildAt(Math.min(column, rec.dockRow1.getChildCount() - 1)).requestFocus();
      }
    }
    if (rec.dockVertical) { animateSideDock(rec, open); return; }
    int start = r.getVisibility() == View.GONE ? 0 : r.getHeight();
    int width = ((View) r.getParent()).getWidth();
    if (width <= 0) width = getResources().getDisplayMetrics().widthPixels;
    r.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    int full = r.getMeasuredHeight();
    if (open) r.setVisibility(View.VISIBLE);
    final android.animation.ValueAnimator an = android.animation.ValueAnimator.ofInt(start, open ? full : 0); an.setDuration(220);
    rec.dockAnimator = an; dockAnimator = an;
    an.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(android.animation.ValueAnimator va) {
      if (rec.destroyed) return; ViewGroup.LayoutParams lp = r.getLayoutParams(); int height = (Integer) va.getAnimatedValue();
      // A zero-height opening traversal clears the focused row child on API 28+.
      lp.height = open ? Math.max(1, height) : height; r.setLayoutParams(lp); }});
    an.addListener(new android.animation.AnimatorListenerAdapter() {
      boolean cancelled;
      @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
      @Override public void onAnimationEnd(android.animation.Animator x) {
        if (cancelled || rec.dockAnimator != an || rec.destroyed) return;
        rec.dockAnimator = null; if (dockAnimator == an) dockAnimator = null;
        if (!open) r.setVisibility(View.GONE);
      }
    });
    LauncherProbe.get(this).pulse(LauncherProbe.DOCK, rec.view, 250);
    an.start();
  }
  SideDockColumns sideColumns(PageRecord rec) {
    return (SideDockColumns) ((ViewGroup) rec.dockBox).getChildAt(0);
  }
  /** Page-owned extent; never resize another record's host from a stale animation. */
  void sideDockExtent(PageRecord rec, int extent) {
    SideDockColumns columns = sideColumns(rec);
    columns.revealWidth = extent;
    columns.requestLayout();
    if (dockHost != null && page == rec && rec.dockBox.getParent() == dockHost) {
      ViewGroup.LayoutParams lp = dockHost.getLayoutParams();
      int width = columns.columnWidth + extent;
      if (lp.width != width) { lp.width = width; dockHost.setLayoutParams(lp); }
    }
  }
  void animateSideDock(final PageRecord rec, final boolean open) {
    final SideDockColumns columns = sideColumns(rec);
    final GridLayout second = rec.dockRow2;
    second.setDescendantFocusability(open ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    if (open) { second.setVisibility(View.VISIBLE); sideDockExtent(rec, Math.max(1, columns.revealWidth)); }
    final android.animation.ValueAnimator an = android.animation.ValueAnimator.ofInt(columns.revealWidth, open ? columns.columnWidth : 0);
    an.setDuration(220); rec.dockAnimator = an; dockAnimator = an;
    an.addUpdateListener(va -> {
      if (!rec.destroyed) sideDockExtent(rec, open ? Math.max(1, (Integer) va.getAnimatedValue()) : (Integer) va.getAnimatedValue());
    });
    an.addListener(new android.animation.AnimatorListenerAdapter() {
      boolean cancelled;
      @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
      @Override public void onAnimationEnd(android.animation.Animator x) {
        if (cancelled || rec.dockAnimator != an || rec.destroyed) return;
        rec.dockAnimator = null; if (dockAnimator == an) dockAnimator = null;
        if (!open) second.setVisibility(View.GONE);
      }
    });
    LauncherProbe.get(this).pulse(LauncherProbe.DOCK, rec.dockBox, 250);
    an.start();
  }
  class DockBox extends LinearLayout {
    float y0; boolean drag, vertical;
    DockBox(Context c) { super(c); }
    float axis(MotionEvent e) { return vertical ? e.getRawX() : e.getRawY(); }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
      if (iconDrag != null && iconDrag.busy()) return false;
      int a = e.getActionMasked();
      if (a == MotionEvent.ACTION_DOWN) { y0 = axis(e); drag = false; }
      else if (a == MotionEvent.ACTION_MOVE && Math.abs(axis(e) - y0) > dp(14)) { drag = true; return true; }
      return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
      int a = e.getActionMasked();
      if (iconDrag != null && iconDrag.busy()) return true;
      if (a == MotionEvent.ACTION_DOWN) return true;
      if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
        float delta = axis(e) - y0;
        if (vertical && !dockRight()) delta = -delta;
        if (delta < -dp(20)) setDock(true); else if (delta > dp(20)) setDock(false);
        return true;
      }
      return true;
    }
  }
  View emptyDock(final int slot) {
    TextView t = new TextView(this); t.setText("+"); t.setGravity(Gravity.CENTER); t.setTextColor(0xaaffffff); shadow(t); t.setTextSize(22);
    t.setMinHeight(dp(56)); t.setFocusable(true); t.setBackground(focusBg(0));
    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickDock(slot); }});
    return t;
  }

  void pickDock(final int slot) {
    loadApps();
    String[] names = new String[allApps.size()];
    for (int i = 0; i < names.length; i++) names[i] = catalog().label(allApps.get(i));
    new OsdDialog.Builder(this).setTitle("Dock slot " + (slot + 1)).setItems(names, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String[] cur2 = new String[DOCK_MAX]; String[] old = sp.getString("dock", "").split(",");
        for (int i = 0; i < DOCK_MAX; i++) cur2[i] = i < old.length ? old[i] : "";
        cur2[slot] = allApps.get(w).packageName;
        sp.edit().putString("dock", TextUtils_join(cur2)).apply(); select(cur);
      }}).show();
  }
  void removeDockItem(int slot, String pkg) {
    String[] old = sp.getString("dock", "").split(",", -1);
    // The menu keeps the original slot and key. Never remove a replacement in that slot.
    if (slot < 0 || slot >= DOCK_MAX || slot >= old.length || !pkg.equals(old[slot])) return;
    String[] updated = new String[DOCK_MAX];
    for (int i = 0; i < updated.length; i++) updated[i] = i < old.length ? old[i] : "";
    updated[slot] = "";
    sp.edit().putString("dock", TextUtils_join(updated)).apply();
    select(cur);
  }
  void dockMenu(final ApplicationInfo a, final int slot) { itemMenu(a, slot); }

  static String TextUtils_join(String[] a) { StringBuilder sb = new StringBuilder(); for (int i = 0; i < a.length; i++) { if (i > 0) sb.append(','); sb.append(a[i]); } return sb.toString(); }

  List<String> recents() { List<String> l = new ArrayList<String>(); for (String s : sp.getString("recents", "").split(",")) if (s.length() > 0) l.add(s); return l; }
  void pushRecent(String pkg) {
    List<String> l = recents(); l.remove(pkg); l.add(0, pkg); while (l.size() > 8) l.remove(l.size() - 1);
    sp.edit().putString("recents", TextUtils_join(l.toArray(new String[0]))).apply();
  }

  List<Integer> intList(String key) { List<Integer> l = new ArrayList<Integer>(); for (String s : sp.getString(key, "").split(",")) if (s.length() > 0) l.add(Integer.parseInt(s)); return l; }
  void addInt(String key, int v) { String o = sp.getString(key, ""); sp.edit().putString(key, o.length() == 0 ? "" + v : o + "," + v).apply(); }

  View cell(final ApplicationInfo a, int w) { return cell(a, w, false); }
  View cell(final ApplicationInfo a, int w, final boolean home) {
    return bindCell(null, a, w, home);
  }
  View bindCell(View recycled, final ApplicationInfo a, int w, final boolean home) {
    return bindCell(recycled, a, w, home, false);
  }
  View bindGridCell(View recycled, final ApplicationInfo a, final boolean home) {
    return bindCell(recycled, a, 0, home, true);
  }
  private View bindCell(View recycled, final ApplicationInfo a, int w, final boolean home, boolean grid) {
    LinearLayout c;
    if (recycled instanceof LinearLayout && ((LinearLayout) recycled).getChildCount() == 2
        && ((LinearLayout) recycled).getChildAt(0) instanceof ImageView) {
      c = (LinearLayout) recycled;
      ((TextView) c.getChildAt(1)).setText(catalog().label(a));
    } else {
    c = grid && PhonePortraitCell.enabled(this) ? new PhonePortraitCell(this) : new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL);
    c.setPadding(dp(4), dp(6), dp(4), dp(6)); c.setFocusable(true); c.setClickable(true); c.setBackground(focusBg(0));
    ImageView iv = new ImageView(this);
    int s = dp(c instanceof PhonePortraitCell ? 60 : land ? 56 : 48); c.addView(iv, new LinearLayout.LayoutParams(s, s));
    TextView t = new TextView(this); t.setText(catalog().label(a)); t.setTextSize(c instanceof PhonePortraitCell ? 13.5f : land ? 14 : 12); t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    t.setGravity(Gravity.CENTER); t.setTextColor(0xffffffff); shadow(t); c.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }
    styleTabletCell(c, false);
    catalog().bind((ImageView)c.getChildAt(0), a);
    if (w > 0) c.setLayoutParams(new LinearLayout.LayoutParams(w, -2));
    c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { launch(a.packageName); }});
    c.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { if (home) favMenu(a); else itemMenu(a); return true; }});
    return c;
  }

  /** Grid rows grow with font scaling; dock/recents share icon sizing, not grid spacing. */
  void styleTabletCell(View view, boolean grid) {
    if (compact() && view instanceof LinearLayout) {
      LinearLayout cell = (LinearLayout) view;
      if (cell.getChildCount() == 2 && cell.getChildAt(1) instanceof TextView) {
        View icon = cell.getChildAt(0);
        android.view.ViewGroup.LayoutParams lp = icon.getLayoutParams();
        lp.width = flip48() ? 48 : dp(32); lp.height = lp.width;
        if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).bottomMargin = flip48() ? 3 : 0;
        icon.setLayoutParams(lp);
        cell.setPadding(dp(2), dp(2), dp(2), dp(2));
        cell.setMinimumHeight(0); cell.setGravity(Gravity.CENTER);
        TextView label = (TextView) cell.getChildAt(1);
        if (flip48()) {
          cell.setPadding(2, 2, 2, 8); cell.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
          label.setSingleLine(false); label.setMaxLines(2); label.setHorizontallyScrolling(false);
          label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 11);
          label.setIncludeFontPadding(false); label.setGravity(Gravity.CENTER);
          label.setLineSpacing(0, 1);
          android.view.ViewGroup.LayoutParams text = label.getLayoutParams();
          text.height = 26; label.setLayoutParams(text);
        } else { label.setTextSize(10); label.setSingleLine(true); }
      }
      return;
    }
    if (tablet == null || !(view instanceof LinearLayout)) return;
    LinearLayout cell = (LinearLayout) view;
    if (cell.getChildCount() != 2 || !(cell.getChildAt(1) instanceof TextView)) return;
    View icon = cell.getChildAt(0);
    android.view.ViewGroup.LayoutParams iconParams = icon.getLayoutParams();
    if (iconParams.width != tablet.icon || iconParams.height != tablet.icon) {
      iconParams.width = tablet.icon; iconParams.height = tablet.icon; icon.setLayoutParams(iconParams);
    }
    TextView label = (TextView) cell.getChildAt(1);
    label.setEllipsize(android.text.TextUtils.TruncateAt.END);
    if (label.getTextSize() != tablet.label) label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, tablet.label);
    if (grid) {
      cell.setMinimumHeight(tablet.row);
      cell.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
    }
  }

  void launch(String pkg) {
    if (HomeShortcuts.key(pkg)) { if (!HomeShortcuts.launch(this,pkg)) HomeShortcuts.unavailable(this); return; }
    Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
    if (i == null) i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
    if (i != null) { pushRecent(pkg); startActivity(i); }
  }

  void itemMenu(final ApplicationInfo a) { itemMenu(a, -1); }
  void itemMenu(final ApplicationInfo a, final int dockSlot) {
    final String pkg = a.packageName;
    final View moveView = iconMenuView;
    final boolean g = isGame(a);
    String[] o = {g ? "Move to Apps" : "Move to Games", "Pin to Home dock", "Add to folder...", "App info", "Uninstall", "Add to Home", "Hide"};
    if (dockSlot >= 0) { o = Arrays.copyOf(o, o.length + 1); o[o.length - 1] = "Remove from dock"; }
    final int moveIndex = o.length; o = Arrays.copyOf(o, o.length + 1); o[moveIndex] = "Move";
    new OsdDialog.Builder(this).setTitle(a.loadLabel(getPackageManager())).setItems(o, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        if (w == moveIndex) { icons().beginRemote(moveView); return; }
        if (w == 7 && dockSlot >= 0) { removeDockItem(dockSlot, pkg); return; }
        if (w == 6) { HiddenApps.setHidden(MainActivity.this, pkg, true); select(cur); return; }
        if (w == 0) { sp.edit().putString("ov_" + a.packageName, g ? "apps" : "games").apply(); reportPrompt(a, g ? "apps" : "games"); select(cur); }
        if (w == 1) { String[] c = new String[DOCK_MAX]; String[] old = sp.getString("dock", "").split(","); int slot = -1;
          for (int i = 0; i < DOCK_MAX; i++) { c[i] = i < old.length ? old[i] : ""; if (slot < 0 && i < 2 * dockCols() && c[i].length() == 0) slot = i; }
          if (slot >= 0) { c[slot] = a.packageName; sp.edit().putString("dock", TextUtils_join(c)).apply(); } select(cur); }
        if (w == 5) { List<String> hl = favApps(); if (!hl.contains(a.packageName)) { hl.add(a.packageName); saveFavApps(hl); } Toast.makeText(MainActivity.this, "Added to Home", Toast.LENGTH_SHORT).show(); }
        if (w == 2) folderPick(a);
        if (w == 3) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName)));
        if (w == 4) requestUninstall(a.packageName);
      }}).show();
  }

  /** Opens the system uninstall dialog, else app details. A visible message is shown only if both fail. */
  void requestUninstall(final String pkg) {
    int r = Uninstall.request(new Uninstall.Launcher() {
      public boolean resolves(Intent i) { return i.resolveActivity(getPackageManager()) != null; }
      public void start(Intent i) { startActivity(i); }
    }, pkg);
    if (r == Uninstall.DETAILS) Toast.makeText(this, "Opened app info. Uninstall it from there.", Toast.LENGTH_LONG).show();
    else if (r == Uninstall.FAILED) Toast.makeText(this, "Could not open uninstall or app info for " + pkg, Toast.LENGTH_LONG).show();
  }
  /** Keep cached metadata current even while stopped in another app. Refresh views only when resumed; never rewrite pins. */
  BroadcastReceiver removedReceiver, externalAppsReceiver;
  boolean appsDirty;
  static boolean shouldRefreshRemoved(Intent i) {
    return i != null && Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()) && !i.getBooleanExtra(Intent.EXTRA_REPLACING, false);
  }
  void onPackageRemoved(Intent i) {
    if (i == null || isFinishing() || isDestroyed()) return;
    String action = i.getAction();
    if (Intent.ACTION_PACKAGE_REMOVED.equals(action) && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
    if (!Intent.ACTION_PACKAGE_REMOVED.equals(action) && !Intent.ACTION_PACKAGE_ADDED.equals(action)
        && !Intent.ACTION_PACKAGE_CHANGED.equals(action) && !Intent.ACTION_PACKAGE_REPLACED.equals(action)
        && !Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE.equals(action) && !Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE.equals(action)) return;
    if (iconDrag != null) iconDrag.cancel();
    catalog().packageChanged(i);
  }
  void refreshAppsIfDirty() {
    if (!appsDirty) return;
    appsDirty = false; loadApps();
    if (pager != null) pager.abort();
    discardRetained("home"); discardRetained("apps"); discardRetained("games");
    if (iconDrag != null) iconDrag.cancel();
    preloadAll();
    if ("home".equals(cur) && page != null) {
      rebindAppCells(page.view);
      for (IconSurface surface : page.iconSurfaces) {
        if (surface instanceof IconGrid) ((IconGrid) surface).invalidateCells();
        surface.reload();
      }
    } else if ("apps".equals(cur) || "games".equals(cur)) select(cur);
  }
  void rebindAppCells(View v) {
    if (!(v instanceof ViewGroup)) return;
    ViewGroup g = (ViewGroup) v;
    if (g.getChildCount() == 2 && g.getChildAt(0) instanceof ImageView && g.getChildAt(1) instanceof TextView) {
      Object key = g.getChildAt(0).getTag();
      if (key instanceof String) try {
        ApplicationInfo i = catalog().info((String) key);
        g.setVisibility(View.VISIBLE); catalog().bind((ImageView) g.getChildAt(0), i); ((TextView) g.getChildAt(1)).setText(catalog().label(i));
      } catch (PackageManager.NameNotFoundException gone) { g.setVisibility(View.GONE); }
    }
    for (int n=0; n<g.getChildCount(); n++) rebindAppCells(g.getChildAt(n));
  }
  void registerRemoved() {
    if (removedReceiver != null) return;
    removedReceiver = new BroadcastReceiver() { public void onReceive(Context c, Intent i) { onPackageRemoved(i); } };
    IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_REMOVED); f.addDataScheme("package");
    f.addAction(Intent.ACTION_PACKAGE_ADDED); f.addAction(Intent.ACTION_PACKAGE_CHANGED); f.addAction(Intent.ACTION_PACKAGE_REPLACED);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(removedReceiver, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(removedReceiver, f);
    externalAppsReceiver = new BroadcastReceiver() { public void onReceive(Context c, Intent i) { onPackageRemoved(i); } };
    IntentFilter external = new IntentFilter(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE); external.addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(externalAppsReceiver, external, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(externalAppsReceiver, external);
  }
  void unregisterRemoved() { if (externalAppsReceiver != null) { try { unregisterReceiver(externalAppsReceiver); } catch (RuntimeException e) {} externalAppsReceiver = null; } if (removedReceiver != null) { try { unregisterReceiver(removedReceiver); } catch (RuntimeException e) {} removedReceiver = null; } }

  void reportPrompt(final ApplicationInfo a, final String cat) {
    if (sp.getInt("reportAsked_" + a.packageName, 0) == 1) return;
    new OsdDialog.Builder(this).setTitle("Report incorrect categories to developer?")
      .setMessage("This sends only the package name, app name, icon, and the category you chose. No device or account identifiers. Endpoint is configurable (currently a stub: nothing is sent).")
      .setPositiveButton("Report", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        Toast.makeText(MainActivity.this, "Report stub: not sent (no endpoint configured)", Toast.LENGTH_LONG).show(); }})
      .setNegativeButton("No thanks", null).show();
    sp.edit().putInt("reportAsked_" + a.packageName, 1).apply();
  }

  // Folders: name -> list of packages, stored as f_<name>
  Set<String> folderNames() { return new TreeSet<String>(sp.getStringSet("folders", new HashSet<String>())); }
  List<String> folderApps(String n) { List<String> l = new ArrayList<String>(); for (String s : sp.getString("f_" + n, "").split(",")) if (s.length() > 0) l.add(s); return l; }
  void folderPick(final ApplicationInfo a) {
    final List<String> n = new ArrayList<String>(folderNames()); n.add("(new folder)");
    new OsdDialog.Builder(this).setTitle("Folder").setItems(n.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        if (w == n.size() - 1) {
          final EditText e = new EditText(MainActivity.this);
          new OsdDialog.Builder(MainActivity.this).setTitle("Folder name").setView(e).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d2, int w2) { String nm = e.getText().toString().trim().replace(",", ""); if (nm.length() > 0) addToFolder(nm, a.packageName); }}).show();
        } else addToFolder(n.get(w), a.packageName);
      }}).show();
  }
  void addToFolder(String n, String pkg) {
    if (iconDrag != null) iconDrag.cancel();
    IconLayout.State state = icons().layout().copy(); String sig = IconLayout.signature(sp);
    state.names.add(n); state.local.remove(n);
    String key = IconLayout.folderKey(n); IconLayout.removeMembership(state,pkg,key);
    boolean exists = false; for (IconLayout.Item member : state.row(key)) if (pkg.equals(member.key)) exists = true;
    if (!exists) state.row(key).add(state.make(pkg));
    IconLayout.commit(sp,sig,state); select(cur);
  }
  View folderCell(final String n) {
    TextView t = new TextView(this); t.setText("\uD83D\uDCC1 " + n + " (" + folderApps(n).size() + ")"); t.setTextSize(land ? 18 : 15);
    t.setPadding(dp(14), dp(12), dp(14), dp(12)); t.setFocusable(true); t.setClickable(true); t.setBackground(focusBg(0xffdddddd));
    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openFolder = n; select(cur); }});
    t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
      Set<String> pn = new HashSet<String>(sp.getStringSet("pinnedFolders", new HashSet<String>()));
      if (!pn.add(n)) pn.remove(n); sp.edit().putStringSet("pinnedFolders", pn).apply();
      Toast.makeText(MainActivity.this, pn.contains(n) ? "Folder pinned to Home" : "Folder unpinned", Toast.LENGTH_SHORT).show(); return true; }});
    return t;
  }
  String openFolder = null;

  View grid(List<ApplicationInfo> l) { return grid(l, false); }
  View grid(List<ApplicationInfo> l, final boolean home) { return grid(l, home, PhonePortraitCell.enabled(this) ? 4 : cols()); }
  View grid(List<ApplicationInfo> l, final boolean home, int columns) {
    GridView g = new GridView(this); g.setNumColumns(columns); g.setSelector(new ColorDrawable(0)); g.setPadding(dp(8), dp(4), dp(8), dp(4));
    final List<ApplicationInfo> ll = l;
    g.setAdapter(new BaseAdapter() {
      public int getCount() { return ll.size(); }
      public Object getItem(int i) { return ll.get(i); }
      public long getItemId(int i) { return i; }
      public View getView(int i, View cv, ViewGroup p) { return bindGridCell(cv, ll.get(i), home); }
    });
    return g;
  }

  View appsPage(boolean games) {
    loadApps();
    LinearLayout p = new LinearLayout(this); p.setOrientation(LinearLayout.VERTICAL);
    LinearLayout top = new LinearLayout(this); top.setPadding(dp(12), dp(4), dp(12), dp(4)); top.setGravity(Gravity.CENTER_VERTICAL);
    if (!games) {
      if (openFolder != null) {
        TextView back = new TextView(this); back.setText("< " + openFolder); back.setTextSize(18); back.setFocusable(true); back.setBackground(focusBg(0)); back.setPadding(dp(8), dp(8), dp(8), dp(8));
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openFolder = null; select(cur); }});
        top.addView(back);
      } else if (!flip48()) {
        TextView more = new TextView(this); more.setText("Get More Apps"); more.setTextSize(land ? 18 : 15); more.setTextColor(ORANGE); more.setFocusable(true); more.setBackground(focusBg(0)); more.setPadding(dp(10), dp(8), dp(10), dp(8));
        more.setShadowLayer(dp(2), dp(1), dp(1), 0xff000000);
        more.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { getMore(); }});
        top.addView(more);
      }
    }
    if (!flip48() || (!games && openFolder != null)) p.addView(top);
    if (!games && openFolder == null && !flip48()) {
      TextView sort = new TextView(this); sort.setText(sp.getBoolean("iconCustomApps", false) ? "Order: Custom" : "Order: Alphabetical");
      sort.setTextColor(ORANGE); sort.setTextSize(15); sort.setPadding(dp(12),dp(8),dp(12),dp(8)); sort.setFocusable(true); sort.setBackground(focusBg(0));
      sort.setShadowLayer(dp(2), dp(1), dp(1), 0xff000000);
      sort.setOnClickListener(v -> iconSortMenu()); top.addView(sort);
    }
    List<ApplicationInfo> l = new ArrayList<ApplicationInfo>();
    Set<String> inFolder = new HashSet<String>();
    for (String n : folderNames()) if (!sp.getStringSet("iconLocalFolders", new HashSet<String>()).contains(n)) inFolder.addAll(folderApps(n));
    for (ApplicationInfo a : allApps) {
      if (games) { if (isGame(a)) l.add(a); }
      else if (openFolder != null) { if (folderApps(openFolder).contains(a.packageName) && (!isGame(a) || !sp.getBoolean("hideGamesFromApps", true))) l.add(a); }
      else if ((!isGame(a) || !sp.getBoolean("hideGamesFromApps", true)) && !inFolder.contains(a.packageName)) l.add(a);
    }
    p.addView(!games ? AppsGrid.build(this, l, homeAppsCols()) : grid(l), new LinearLayout.LayoutParams(-1, 0, 1));
    return p;
  }

  void iconSortMenu() {
    new OsdDialog.Builder(this).setTitle("Apps order").setItems(new String[]{"Alphabetical", "Custom"}, (d,w) -> {
      if (iconDrag != null) iconDrag.cancel();
      sp.edit().putBoolean("iconCustomApps", w == 1).apply(); select(cur);
    }).show();
  }
  void iconMenu(final IconLayout.Item item, final String container, final View view) {
    iconMenuView = view;
    if (HomeShortcuts.key(item.key)) {
      org.json.JSONObject shortcut = HomeShortcuts.read(this,item.key);
      new OsdDialog.Builder(this).setTitle(shortcut == null ? "Shortcut" : HomeShortcuts.label(shortcut))
          .setItems(new String[]{"Remove shortcut", "Move"}, (d,w) -> {
            if (w == 0) HomeShortcuts.remove(this,item.key); else icons().beginRemote(view);
          }).show(); return;
    }
    if (IconLayout.folder(item.key)) {
      final String name = IconLayout.name(item.key);
      new OsdDialog.Builder(this).setTitle(name).setItems(new String[]{"Move", "Pin/unpin Home", "Remove folder grouping"}, (d,w) -> {
        if (w == 0) { icons().beginRemote(view); return; }
        IconLayout.State state = icons().layout().copy(); String sig = IconLayout.signature(sp);
        if (w == 1) {
          List<IconLayout.Item> home = state.row(IconLayout.HOME); boolean removed = false;
          for (Iterator<IconLayout.Item> it=home.iterator(); it.hasNext();) if (item.key.equals(it.next().key)) { it.remove(); removed=true; }
          if (!removed) home.add(state.make(item.key));
        } else {
          // Ungroup placements without uninstalling members or deleting their other pins.
          List<IconLayout.Item> members = new ArrayList<IconLayout.Item>(state.row(item.key));
          for (String place : new String[]{IconLayout.HOME, IconLayout.APPS}) {
            List<IconLayout.Item> row = state.row(place);
            for (int n=row.size()-1;n>=0;n--) if (item.key.equals(row.get(n).key)) { row.remove(n); for(int k=members.size()-1;k>=0;k--) row.add(n,state.make(members.get(k).key)); }
          }
          List<IconLayout.Item> dock = state.row(IconLayout.DOCK);
          for(int n=0;n<dock.size();n++) if(dock.get(n)!=null && item.key.equals(dock.get(n).key)) dock.set(n,null);
          state.names.remove(name); state.local.remove(name); state.rows.remove(item.key);
        }
        IconLayout.commit(sp,sig,state); select(cur);
      }).show();
      return;
    }
    try {
      ApplicationInfo ai = getPackageManager().getApplicationInfo(item.key,0);
      if (IconLayout.HOME.equals(container)) favMenu(ai);
      else itemMenu(ai, IconLayout.DOCK.equals(container) ? icons().layout().index(container,item.id) : -1);
    } catch (PackageManager.NameNotFoundException gone) { if (iconDrag != null) iconDrag.cancel(); }
  }

  void getMore() {
    String pkg = LauncherControls.storePackage(this);
    if (pkg != null) {
      try { startActivity(getPackageManager().getLaunchIntentForPackage(pkg)); return; }
      catch (RuntimeException e) { /* The client may have been removed since detection. */ }
    }
    new OsdDialog.Builder(this).setTitle("No F-Droid client found").setMessage("Open f-droid.org to download F-Droid?")
      .setPositiveButton("Open", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/"))); } catch (Exception e) { Toast.makeText(MainActivity.this, "No browser", Toast.LENGTH_SHORT).show(); } }})
      .setNegativeButton("Cancel", null).show();
  }

  void openSearch() {
    SearchPanel.show(this);
  }

  // ---- widgets ----
  boolean pickFull;
  View hostView(int id) { return hostView(id, false); }
  View hostView(int id, final boolean searchSlot) {
    if (!widgetsOk) return null;
    AppWidgetProviderInfo info = awm.getAppWidgetInfo(id); if (info == null) return null;
    if (!searchSlot && duplicateWidget(id)) return null; // read-only: never mutates prefs, never reparents the hosted view
    final PageRecord rec = searchSlot ? null : owner();
    final AppWidgetHostView v = host.createView(this, id, info); v.setAppWidget(id, info);
    final float dn = getResources().getDisplayMetrics().density;
    int mw = Math.round(info.minWidth / dn), mh = Math.round(info.minHeight / dn);
    final int fmw = mw, fmh = mh;
    if (!searchSlot) rec.whenActiveLatest(id, new Runnable() { public void run() { try { v.updateAppWidgetSize(null, fmw, fmh, Math.max(fmw, fmw), Math.max(fmh, fmh)); } catch (Throwable t) {} }});
    if (searchSlot) {
      v.setPadding(0, 0, 0, 0);
      final AppWidgetHostView hv = v;
      final SearchWidgetSizer sizer = new SearchWidgetSizer(new SearchWidgetSizer.Sink() {
        public void options(int a, int b, int c, int d) {
          android.os.Bundle o = new android.os.Bundle();
          o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, a); o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, b);
          o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, c); o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, d);
          awm.updateAppWidgetOptions(hv.getAppWidgetId(), o);
        }
      });
      v.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View x, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        if (isFinishing()) return;
        if (x.getPaddingLeft() != 0 || x.getPaddingTop() != 0 || x.getPaddingRight() != 0 || x.getPaddingBottom() != 0) x.setPadding(0, 0, 0, 0);
        SearchWidgetFill.fill((ViewGroup) x);
        sizer.apply(r - l, b - t, dn, x.isAttachedToWindow());
      }});
      return v;
    }
    v.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View x, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
      if (r - l == or - ol && b - t == ob - ot) return;
      int w = Math.round((r - l) / dn), hh = Math.round((b - t) / dn); if (w <= 0 || hh <= 0) return;
      final int fw = w, fh = hh; Runnable up = new Runnable() { public void run() { try { v.updateAppWidgetSize(null, fw, fh, fw, fh); } catch (Throwable e) {} }}; if (rec == null) up.run(); else rec.whenActiveLatest(id, up); }});
    return v;
  }
  void addChoice() {
    final List<String> options = new ArrayList<String>();
    if (widgetsOk) options.add("Android widget...");
    options.add("Shortcut to Home...");
    options.add(sp.getBoolean("dataHidden", false) ? "Data usage (restore)" : "Data usage (shown)");
    if (!HostInputs.detected(this).isEmpty()) options.add("Inputs");
    new OsdDialog.Builder(this).setTitle("Add widget").setItems(options.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        String label = options.get(w);
        if (label.equals("Shortcut to Home...")) { HomeShortcuts.picker(MainActivity.this); return; }
        if (label.equals("Android widget...")) { pickWidget(false); return; }
        if (label.equals("Inputs")) sp.edit().putBoolean("inputsWidget", true).putString("inputsPlace", cur.equals("widgets") ? "widgets" : "home").apply();
        else sp.edit().putBoolean("dataHidden", false).apply();
        select(cur);
      }
    }).setNegativeButton("Cancel", null).show();
  }
  void openPendingShortcut() {
    if (foreground != this || isFinishing()) return;
    String pending = HomeShortcuts.claimPending(this);
    if (pending != null) startActivity(new Intent(this,ShortcutActivity.class).putExtra("pendingShortcut",pending));
  }
  boolean askedStorage;
  void ensureDirs() {
    boolean ok;
    if (Build.VERSION.SDK_INT >= 30) ok = Environment.isExternalStorageManager();
    else ok = Build.VERSION.SDK_INT < 23 || (checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") == android.content.pm.PackageManager.PERMISSION_GRANTED);
    if (ok) {
      for (String n : new String[]{"Music", "Audiobooks", "Movies", "Books", "Documents"}) new java.io.File("/sdcard/Kitsunebi/" + n).mkdirs();
      return;
    }
  }
  String mediaKind = "video";
  void addMedia(String kind) {
    mediaKind = kind;
    Intent i;
    if (kind.equals("video")) { i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("video/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); }
    else if (kind.equals("books") || kind.equals("documents")) { i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*"); i.putExtra(Intent.EXTRA_MIME_TYPES, DocumentKinds.pickerMimes(kind)); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); }
    else i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    try { startActivityForResult(i, 11); } catch (Exception e) { Toast.makeText(this, "No file picker on this device", Toast.LENGTH_LONG).show(); }
  }
  void removeMedia(final String kind, final int ix) {
    new OsdDialog.Builder(this).setTitle("Library").setItems(new String[]{kind.equals("video") ? "Remove from library" : "Remove folder"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      String[] es = sp.getString("lib_" + kind, "").split("\n"); StringBuilder sb = new StringBuilder(); int n = 0;
      for (String e : es) { if (e.indexOf('\t') <= 0) continue; if (n++ == ix) continue; if (sb.length() > 0) sb.append('\n'); sb.append(e); }
      sp.edit().putString("lib_" + kind, sb.toString()).apply(); select(cur);
    }}).show();
  }
  boolean pickSearch;
  void pickWidget(boolean full) { pickSearch = false; pickWidgetReal(full); }
  void pickWidgetReal(boolean full) {
    pickFull = full;
    int id = host.allocateAppWidgetId();
    Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK); i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
    i.putParcelableArrayListExtra(AppWidgetManager.EXTRA_CUSTOM_INFO, new ArrayList<Parcelable>());
    i.putParcelableArrayListExtra(AppWidgetManager.EXTRA_CUSTOM_EXTRAS, new ArrayList<Parcelable>());
    try { startActivityForResult(i, 1); } catch (Exception e) { Toast.makeText(this, "No widget picker on this device", Toast.LENGTH_LONG).show(); }
  }
  @Override protected void onActivityResult(int rq, int rs, Intent d) {
    if (rq == LauncherWallpaper.PICK) {
      if (rs == RESULT_OK && d != null && d.getData() != null) wallpaper.importImage(d.getData());
      return;
    }
    if (rq == 11) {
      if (rs == RESULT_OK && d != null) {
        List<Uri> us = new ArrayList<Uri>();
        if (d.getClipData() != null) for (int i = 0; i < d.getClipData().getItemCount(); i++) us.add(d.getClipData().getItemAt(i).getUri());
        else if (d.getData() != null) us.add(d.getData());
        StringBuilder sb = new StringBuilder(sp.getString("lib_" + mediaKind, ""));
        for (Uri u : us) {
          try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception e) {}
          if (sb.indexOf(u.toString() + "\t") >= 0) continue;
          String nm = u.getLastPathSegment();
          android.database.Cursor c = null;
          try { c = getContentResolver().query(u, new String[]{"_display_name"}, null, null, null); if (c != null && c.moveToFirst() && c.getString(0) != null) nm = c.getString(0); } catch (Exception e) {} finally { if (c != null) c.close(); }
          if (!mediaKind.equals("video") && !mediaKind.equals("books") && !mediaKind.equals("documents")) { String ls = u.getLastPathSegment(); if (ls != null) { nm = ls; int cc = nm.lastIndexOf(':'); if (cc >= 0) nm = nm.substring(cc + 1); int sl2 = nm.lastIndexOf('/'); if (sl2 >= 0) nm = nm.substring(sl2 + 1); if (nm.length() == 0) nm = ls; } }
          nm = nm.replace("\n", " ").replace("\t", " ");
          if (sb.length() > 0) sb.append('\n'); sb.append(u.toString()).append('\t').append(nm);
        }
        sp.edit().putString("lib_" + mediaKind, sb.toString()).apply();
      }
      select(cur); return;
    }
    if (d == null) return;
    int id = d.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1); if (id < 0) return;
    if (rs != RESULT_OK) { host.deleteAppWidgetId(id); return; }
    if (rq == 1) {
      AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
      if (info != null && info.configure != null) {
        Intent c = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE); c.setComponent(info.configure); c.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        try { startActivityForResult(c, 2); return; } catch (Exception e) {}
      }
      placeWidget(id);
    } else if (rq == 2) placeWidget(id);
  }
  void placeWidget(int id) {
    if (pickSearch) { pickSearch = false; int o = sp.getInt("searchWidget", -1); if (o >= 0) host.deleteAppWidgetId(o); sp.edit().putInt("searchWidget", id).apply(); build(); return; }
    if (pickFull) { tabs.add("w:" + id); saveTabs(); refreshTabs(); }
    else if (cur.equals("widgets")) addInt("smallw", id); else addInt("homew", id);
    select(cur);
  }
  View searchSlot(View def) {
    LPFrame f = new LPFrame(this);
    View v = null; int id = sp.getInt("searchWidget", -1);
    if (id >= 0 && widgetsOk) v = hostView(id, true);
    if (v != null) {
      f.asShell();
      f.setBackground(searchPill(0)); // no backing pill behind a provider widget; focus outline only
      f.setClipToOutline(true);
      f.setOutlineProvider(new android.view.ViewOutlineProvider() { public void getOutline(View x, android.graphics.Outline o) { o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), dp(24)); }});
      f.setMinimumHeight(dp(48));
    }
    f.addView(v != null ? v : def, new FrameLayout.LayoutParams(-1, -1));
    f.cb = new Runnable() { public void run() { searchMenu(); }};
    return f;
  }
  void searchMenu() {
    if (!widgetsOk) return;
    new OsdDialog.Builder(this).setTitle("Search bar").setItems(new String[]{"Replace with widget", "Restore default search"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { pickSearch = true; pickWidgetReal(false); }
      if (w == 1) { int o = sp.getInt("searchWidget", -1); if (o >= 0) host.deleteAppWidgetId(o); sp.edit().remove("searchWidget").apply(); build(); }
    }}).show();
  }
  View widgetFull(int id) { View v = hostView(id); if (v == null) { TextView t = new TextView(this); t.setText("Widget unavailable"); return t; }
    LPFrame f = new LPFrame(this).asShell(); f.addView(v, new FrameLayout.LayoutParams(-1, -1)); final int wid = id;
    FrameLayout outer = new FrameLayout(this); outer.addView(f, new FrameLayout.LayoutParams(-1, -1));
    f.cb = new Runnable() { public void run() { widgetMenu(wid, "tab"); }};
    if (WidgetButtons.shown(this, "w:" + id)) {
      TextView add = new TextView(this); add.setText("+ Add widget"); add.setTextColor(0xffffffff); shadow(add); add.setBackground(rr(0x88000000, 8));
      add.setPadding(dp(10), dp(6), dp(10), dp(6)); add.setFocusable(true);
      add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickWidget(true); }});
      FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END); ap.setMargins(dp(8), dp(8), dp(8), dp(8));
      outer.addView(add, ap);
    }
    return outer; }
  static class LPFrame extends FrameLayout {
    Runnable cb; boolean fired; float dx, dy; Runnable t;
    boolean entered; int pendingUp = -1;
    boolean shell, touching;
    LPFrame(Context c) { super(c); }
    /** Remote shell only for hosted widgets; the built-in default search keeps ordinary focus. */
    LPFrame asShell() { shell = true; setFocusable(true); setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(true); return this; }
    static boolean navKey(int k) { return k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_BUTTON_A; }
    static boolean enterKey(int k) { return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_BUTTON_A; }
    static boolean exitKey(int k) { return k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B; }
    /** Shell is one remote stop. A/OK enters the widget, B/Back leaves it. Touch is untouched. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
      if (!shell) return super.dispatchKeyEvent(e);
      int k = e.getKeyCode();
      if (e.getAction() == KeyEvent.ACTION_UP && k == pendingUp) { pendingUp = -1; return true; }
      if (e.getAction() == KeyEvent.ACTION_DOWN && k == pendingUp) return true; // held A/OK or B repeats belong to the first press
      if (touching && !entered && e.getAction() == KeyEvent.ACTION_DOWN && navKey(k)) { touching = false; setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); if (hasFocus() && !isFocused()) requestFocus(); }
      if (e.getAction() == KeyEvent.ACTION_DOWN) {
        if (!entered && isFocused() && enterKey(k)) { pendingUp = k; enter(); return true; }
        if (entered && exitKey(k)) { pendingUp = k; exit(); return true; }
      }
      return super.dispatchKeyEvent(e);
    }
    void enter() {
      entered = true; setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
      View g = getChildCount() > 0 ? getChildAt(0) : null;
      if (g != null && g.requestFocus()) return;
      View c = g == null ? null : firstClickable(g);
      entered = false; setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
      if (c != null) c.performClick();
    }
    static View firstClickable(View v) {
      if (v.isClickable() && v.isShown()) return v;
      if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) { View r = firstClickable(g.getChildAt(i)); if (r != null) return r; } }
      return null;
    }
    void exit() { entered = false; setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); requestFocus(); }
    @Override public void clearChildFocus(View child) { super.clearChildFocus(child); if (entered && !hasFocus()) post(new Runnable() { public void run() { if (entered && !hasFocus()) { entered = false; setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); } }}); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (!shell) return; entered = false; touching = false; pendingUp = -1; setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
      if (shell && !entered && e.getActionMasked() == MotionEvent.ACTION_DOWN) { touching = true; setDescendantFocusability(FOCUS_AFTER_DESCENDANTS); }
      return super.dispatchTouchEvent(e);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
      int a = e.getActionMasked();
      if (a == MotionEvent.ACTION_DOWN) { fired = false; dx = e.getX(); dy = e.getY(); cancelT(); t = new Runnable() { public void run() { fired = true; if (cb != null) cb.run(); }}; postDelayed(t, ViewConfiguration.getLongPressTimeout()); }
      else if (a == MotionEvent.ACTION_MOVE) { if (Math.abs(e.getX() - dx) > 24 || Math.abs(e.getY() - dy) > 24) cancelT(); }
      else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) cancelT();
      return fired;
    }
    @Override public boolean onTouchEvent(MotionEvent e) { return fired; }
    void cancelT() { if (t != null) { removeCallbacks(t); t = null; } }
  }
  View widgetBox(int id, String key, int defDp) {
    View v = hostView(id); if (v == null) return unavailableIfDuplicate(id);
    LPFrame f = new LPFrame(this).asShell(); f.addView(v, new FrameLayout.LayoutParams(-1, -1));
    f.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(sp.getInt("wh_" + id, defDp))));
    final int wid = id; final String k = key;
    f.cb = new Runnable() { public void run() { widgetMenu(wid, k); }}; return f;
  }
  void widgetMenu(final int id, final String key) {
    final boolean tab = key.equals("tab");
    String[] o = tab ? new String[]{"Remove", "Move tab left", "Move tab right", "Add widget page..."} : new String[]{"Remove", "Taller", "Shorter", "Move up", "Move down"};
    new OsdDialog.Builder(this).setTitle("Widget").setItems(o, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (tab) {
        if (w == 3) { pickWidget(true); return; }
        String tid = "w:" + id; int i = tabs.indexOf(tid);
        if (w == 0) { tabs.remove(tid); host.deleteAppWidgetId(id); if (cur.equals(tid)) cur = "home"; }
        if (w == 1 && i > 0) Collections.swap(tabs, i, i - 1);
        if (w == 2 && i >= 0 && i < tabs.size() - 1) Collections.swap(tabs, i, i + 1);
        saveTabs(); refreshTabs(); select(cur); return;
      }
      List<Integer> l = intList(key); int i = l.indexOf(id);
      if (w == 0) { l.remove(Integer.valueOf(id)); host.deleteAppWidgetId(id); }
      int hd = sp.getInt("wh_" + id, key.equals("homew") ? 110 : 80);
      if (w == 1) sp.edit().putInt("wh_" + id, Math.min(600, hd + 40)).apply();
      if (w == 2) sp.edit().putInt("wh_" + id, Math.max(40, hd - 40)).apply();
      if (w == 3 && i > 0) Collections.swap(l, i, i - 1);
      if (w == 4 && i >= 0 && i < l.size() - 1) Collections.swap(l, i, i + 1);
      StringBuilder sb = new StringBuilder(); for (int x : l) { if (sb.length() > 0) sb.append(','); sb.append(x); }
      sp.edit().putString(key, sb.toString()).apply(); select(cur);
    }}).show();
  }
  List<String> favApps() { List<String> l = new ArrayList<String>(); for (String s : sp.getString("homeApps", "")  /* favorites, legacy key */.split(",")) if (s.length() > 0) l.add(s); return l; }
  void saveFavApps(List<String> l) { sp.edit().putString("homeApps", TextUtils_join(l.toArray(new String[0]))).apply(); }
  void removeHomeFavorite(String pkg) {
    List<String> saved = favApps();
    // Remove by the persisted package key, including any legacy duplicate entries.
    while (saved.remove(pkg)) { }
    saveFavApps(saved);
    if ("home".equals(cur) && favGrid != null) {
      List<ApplicationInfo> fresh = new ArrayList<ApplicationInfo>();
      Set<String> hidden = HiddenApps.get(sp);
      for (String key : favApps()) {
        if (hidden.contains(key)) continue;
        try { fresh.add(getPackageManager().getApplicationInfo(key, 0)); } catch (PackageManager.NameNotFoundException e) { }
      }
      favGrid.submit(fresh);
    }
  }
  void favMenu(final ApplicationInfo a) {
    final String pkg = a.packageName;
    final View moveView = iconMenuView;
    new OsdDialog.Builder(this).setTitle(a.loadLabel(getPackageManager())).setItems(new String[]{"Remove from Home", "App info", "Move", "Hide"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 2) { icons().beginRemote(moveView); return; }
      if (w == 3) { HiddenApps.setHidden(MainActivity.this, pkg, true); select(cur); return; }
      if (w == 0) removeHomeFavorite(pkg);
      if (w == 1) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName)));
    }}).show();
  }
  View widgetsPage() {
    LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(12), dp(8), dp(12), dp(8));
    l.addView(dataWidget());
    View inputs = HostInputs.widget(this, "widgets"); if (inputs != null) l.addView(inputs);
    for (int id : intList("smallw")) { View v = widgetBox(id, "smallw", 80); if (v != null) l.addView(v); }
    TextView add = new TextView(this); add.setText("+ Add 4x1 widget"); add.setPadding(dp(8), dp(10), dp(8), dp(10)); add.setFocusable(true); add.setBackground(focusBg(0));
    add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { addChoice(); }});
    if (WidgetButtons.shown(this, "widgets")) l.addView(add);
    l.setLongClickable(true); l.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { addChoice(); return true; }});
    ScrollView s = new ScrollView(this); s.addView(l, new FrameLayout.LayoutParams(-1, -2)); s.setFillViewport(true); return s;
  }

  TextView dataTv;
  static final String[] DMODES = {"Since boot", "Last 1 hour", "Last 24 hours", "Last 7 days", "Last 30 days", "This billing period"};
  View dataWidget() {
    final PageRecord r = owner();
    if (sp.getBoolean("dataHidden", false)) { r.dataTv = null; View z = new View(this); z.setLayoutParams(new LinearLayout.LayoutParams(0, 0)); return z; }
    LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(14),dp(10),dp(14),dp(10));box.setBackground(rr(0x88000000,8));
    final TextView tv = new TextView(this); r.dataTv = tv; tv.setTextSize(land ? 18 : 15);
    tv.setSingleLine(false); tv.setMaxLines(3); tv.setTextColor(0xffffffff); shadow(tv); tv.setText("Data usage: starting...");
    box.addView(tv,new LinearLayout.LayoutParams(-1,-2));
    TextView ip = new TextView(this);ip.setTextSize(land ? 18 : 15);ip.setTextColor(0xffffffff);shadow(ip);ip.setSingleLine(true);ip.setVisibility(View.GONE);box.addView(ip,new LinearLayout.LayoutParams(-1,-2));
    r.dataIp = new DataWidgetIp(this,r,ip);
    final String wid = r.dataId; View.OnLongClickListener hold = new View.OnLongClickListener() { public boolean onLongClick(View v) { dataMenu(wid); return true; }};
    box.setOnLongClickListener(hold);tv.setOnLongClickListener(hold);ip.setOnLongClickListener(hold);
    r.lastBytes = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes(); r.lastT = SystemClock.elapsedRealtime(); r.interval = 3000;
    r.wantsTick = true; if (r.active) startTick(r);
    if(r.active)r.dataIp.start();
    return box;
  }
  void dataIpPick() {
    if(!DataWidgetIp.offered(this))return;
    new OsdDialog.Builder(this).setTitle("Show IP").setMessage(DataWidgetIp.NOTE).setSingleChoiceItems(DataWidgetIp.CHOICES,sp.getInt(DataWidgetIp.KEY,0),new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int mode){
      sp.edit().putInt(DataWidgetIp.KEY,mode).apply();d.dismiss();if(page!=null && page.dataIp!=null)page.dataIp.refresh();
    }}).setNegativeButton("Cancel",null).show();
  }
  void dataMenu(final String id) {
    new OsdDialog.Builder(this).setTitle("Data usage").setItems(DataWidgetIp.offered(this) ? new String[]{"Hide", "Period...", "Set billing cycle day...", "Show IP", "Units...", "Decimal or binary...", "Bandwidth bytes or bits...", "Refresh rate..."} : new String[]{"Hide", "Period...", "Set billing cycle day...", "Units...", "Decimal or binary...", "Bandwidth bytes or bits...", "Refresh rate..."}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w == 0) { sp.edit().putBoolean("dataHidden", true).apply(); select(cur); }
      if (w == 1) dataModePick();
      if (w == 2) cycleDayPick();
      int ipOff = DataWidgetIp.offered(MainActivity.this) ? 1 : 0;
      if (ipOff == 1 && w == 3) dataIpPick();
      if (w == 3 + ipOff) dataUnitPick(id);
      if (w == 4 + ipOff) dataBasePick(id);
      if (w == 5 + ipOff) dataBitsPick(id);
      if (w == 6 + ipOff) dataRefreshPick(id);
    }}).show();
  }
  void dataUnitPick(final String id) {
    new OsdDialog.Builder(this).setTitle("Data unit").setSingleChoiceItems(DataUnits.UNITS, DataUnits.unit(sp, id) + 1, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { DataUnits.put(sp, id, "unit", w - 1); d.dismiss(); }}).setNegativeButton("Cancel", null).show();
  }
  void dataBasePick(final String id) {
    new OsdDialog.Builder(this).setTitle("Decimal or binary").setSingleChoiceItems(new String[]{"Decimal (KB, MB, GB = 1000)", "Binary (KiB, MiB, GiB = 1024)"}, DataUnits.binary(sp, id) ? 1 : 0, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { DataUnits.put(sp, id, "binary", w == 1); d.dismiss(); }}).setNegativeButton("Cancel", null).show();
  }
  void dataBitsPick(final String id) {
    new OsdDialog.Builder(this).setTitle("Bandwidth unit").setMessage("Totals always stay in bytes.").setSingleChoiceItems(new String[]{"Bytes per second (B/s)", "Bits per second (b/s)"}, DataUnits.bits(sp, id) ? 1 : 0, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { DataUnits.put(sp, id, "bits", w == 1); d.dismiss(); }}).setNegativeButton("Cancel", null).show();
  }
  void dataRefreshPick(final String id) {
    new OsdDialog.Builder(this).setTitle("Refresh rate").setSingleChoiceItems(DataUnits.REFRESH, DataUnits.refreshChoice(sp, id), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { DataUnits.put(sp, id, "refresh", w); d.dismiss(); PageRecord r = owner(); if (r != null && r.dataId.equals(id) && r.dataTv != null) { r.interval = DataUnits.MIN_MS; startTick(r); } }}).setNegativeButton("Cancel", null).show();
  }
  void dataModePick() {
    final int n = Build.VERSION.SDK_INT >= 23 ? DMODES.length : 1;
    String[] o = new String[n]; for (int i = 0; i < n; i++) o[i] = DMODES[i];
    new OsdDialog.Builder(this).setTitle("Period").setSingleChoiceItems(o, sp.getInt("dataMode", 0), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      sp.edit().putInt("dataMode", w).apply(); d.dismiss();
      if (w > 0 && !usageAllowed()) {
        Toast.makeText(MainActivity.this, "Allow usage access in Permissions", Toast.LENGTH_LONG).show();
        startActivity(new Intent(MainActivity.this, PermActivity.class));
      }
    }}).show();
  }
  void cycleDayPick() {
    final EditText e = new EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setText("" + sp.getInt("cycleDay", 1));
    new OsdDialog.Builder(this).setTitle("Billing cycle start day (1-28)").setView(e).setPositiveButton("Save", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      try { int v = Integer.parseInt(e.getText().toString().trim()); sp.edit().putInt("cycleDay", Math.max(1, Math.min(28, v))).putBoolean("cycleUser", true).apply(); } catch (Exception x) {} }}).setNegativeButton("Cancel", null).show();
  }
  boolean usageAllowed() {
    if (Build.VERSION.SDK_INT < 23) return false;
    try { android.app.AppOpsManager ao = (android.app.AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
      return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED; } catch (Throwable t) { return false; }
  }
  // cycle day from system policy via reflection (works only with privileges), else user-set
  int cycleDay() {
    if (!sp.getBoolean("cycleUser", false)) {
      try {
        Class<?> c = Class.forName("android.net.NetworkPolicyManager");
        Object m = c.getMethod("from", Context.class).invoke(null, this);
        Object[] pol = (Object[]) c.getMethod("getNetworkPolicies").invoke(m);
        if (pol != null) for (Object o : pol) {
          try { java.lang.reflect.Field f = o.getClass().getField("cycleDay"); int d = f.getInt(o); if (d >= 1 && d <= 31) return d; } catch (Throwable t) {}
          try { Object rule = o.getClass().getField("cycleRule").get(o); if (rule != null) { int d = (Integer) rule.getClass().getMethod("getDayOfMonth").invoke(rule); if (d >= 1 && d <= 31) return d; } } catch (Throwable t) {}
        }
      } catch (Throwable t) {}
    }
    return sp.getInt("cycleDay", 1);
  }
  long periodStart(int mode) {
    long now = System.currentTimeMillis();
    if (mode == 1) return now - 3600000L; if (mode == 2) return now - 86400000L;
    if (mode == 3) return now - 7 * 86400000L; if (mode == 4) return now - 30 * 86400000L;
    Calendar c = Calendar.getInstance(); int cd = Math.min(cycleDay(), c.getActualMaximum(Calendar.DAY_OF_MONTH));
    if (c.get(Calendar.DAY_OF_MONTH) < cd) { c.add(Calendar.MONTH, -1); cd = Math.min(cycleDay(), c.getActualMaximum(Calendar.DAY_OF_MONTH)); }
    c.set(Calendar.DAY_OF_MONTH, cd); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
    return c.getTimeInMillis();
  }
  boolean mobFail, askedPhone;
  long periodBytes(int mode) {
    if (Build.VERSION.SDK_INT < 23 || !usageAllowed()) return -1;
    try {
      android.app.usage.NetworkStatsManager nm = (android.app.usage.NetworkStatsManager) getSystemService(Context.NETWORK_STATS_SERVICE);
      long st = periodStart(mode), en = System.currentTimeMillis(); long tot = 0;
      String sub = null; mobFail = false;
      if (Build.VERSION.SDK_INT < 29) {
        if (checkSelfPermission("android.permission.READ_PHONE_STATE") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
          mobFail = true;
          
        } else { try { sub = ((android.telephony.TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE)).getSubscriberId(); } catch (Throwable t) { mobFail = true; } }
      }
      try { android.app.usage.NetworkStats.Bucket bk = nm.querySummaryForDevice(android.net.ConnectivityManager.TYPE_WIFI, "", st, en); tot += bk.getRxBytes() + bk.getTxBytes(); } catch (Throwable x) {}
      if (!(Build.VERSION.SDK_INT < 29 && mobFail)) {
        try { android.app.usage.NetworkStats.Bucket bk = nm.querySummaryForDevice(android.net.ConnectivityManager.TYPE_MOBILE, sub, st, en); tot += bk.getRxBytes() + bk.getTxBytes(); } catch (Throwable x) { mobFail = true; }
      }
      return tot;
    } catch (Throwable t) { return -1; }
  }
  void startTick(final PageRecord r) {
    stopTick(r);
    if (!r.active || r.destroyed || !windowStarted || !VisibleWork.interactive(MainActivity.this)) return;
    r.dataTick = new Runnable() { public void run() {
      LauncherProbe.note(LauncherProbe.WIDGET_TICK);
      if (!r.active || r.destroyed || !windowStarted || !VisibleWork.interactive(MainActivity.this)) return;
      long now = SystemClock.elapsedRealtime(); long b = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes();
      if (r.dataTv != null && b >= 0 && r.lastBytes >= 0) {
        double rate = (b - r.lastBytes) * 1000.0 / Math.max(1, now - r.lastT);
        int mode = Build.VERSION.SDK_INT >= 23 ? sp.getInt("dataMode", 0) : 0;
        long tot = b; String lab = "since boot";
        if (mode > 0) { long pb = periodBytes(mode); if (pb >= 0) { tot = pb; lab = DMODES[mode].toLowerCase(Locale.US) + (mobFail ? " (mobile needs phone permission)" : ""); } else lab = "since boot (grant usage access)"; }
        r.dataTv.setText(DataUnits.line(lab, tot, rate, DataUnits.unit(sp, r.dataId), DataUnits.binary(sp, r.dataId), DataUnits.bits(sp, r.dataId)));
        r.interval = DataUnits.nextInterval(DataUnits.refreshChoice(sp, r.dataId), rate, r.interval);
      } else if (r.dataTv != null) r.dataTv.setText("Data usage: not supported on this device");
      r.lastBytes = b; r.lastT = now; h.postDelayed(this, r.interval);
    }};
    if (r == page) dataTick = r.dataTick;
    h.postDelayed(r.dataTick, 300);
  }
  static String fmtBytes(long b) { return b >= 1073741824L ? String.format(Locale.US, "%.2f GB", b / 1073741824.0) : String.format(Locale.US, "%.1f MB", b / 1048576.0); }
  void stopTick(PageRecord r) { if (r != null && r.dataTick != null) { h.removeCallbacks(r.dataTick); if (dataTick == r.dataTick) dataTick = null; r.dataTick = null; } }
  void stopTick() { stopTick(page); }


  // ---- input / remote ----
  final CompactSoftkeys compactSoftkeys = new CompactSoftkeys();
  void updateHint() {
    if (hint == null) return;
    if (compact()) {
      hint.removeAllViews();
      String[] labels = {CompactTarget.stripLabel(this), "OK", "Settings"};
      hint.setShowDividers(flip48() ? LinearLayout.SHOW_DIVIDER_MIDDLE : LinearLayout.SHOW_DIVIDER_NONE);
      if (flip48()) {
        GradientDrawable divider = new GradientDrawable(); divider.setColor(0xff697480); divider.setSize(1, 23);
        hint.setDividerDrawable(divider); hint.setDividerPadding(3);
      }
      for (int i = 0; i < labels.length; i++) {
        final int action = i;
        TextView key = new TextView(this); key.setText(labels[i]); key.setTextColor(0xffffffff);
        key.setTextSize(10); key.setSingleLine(true); key.setEllipsize(android.text.TextUtils.TruncateAt.END);
        key.setGravity(i == 0 ? Gravity.LEFT : i == 2 ? Gravity.RIGHT : Gravity.CENTER);
        key.setPadding(dp(3), dp(4), dp(3), dp(4));
        // Labels are not focus targets: D-pad OK still activates the actual focused content.
        if (i != 1) key.setOnClickListener(v -> { if (action == 0) CompactTarget.run(this); else LauncherControls.showOsd(this); });
        key.setFocusable(false); key.setFocusableInTouchMode(false);
        if (flip48()) {
          key.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 14);
          key.setSingleLine(false); key.setMaxLines(1); key.setHorizontallyScrolling(false);
          key.setGravity((i == 0 ? Gravity.LEFT : i == 2 ? Gravity.RIGHT : Gravity.CENTER) | Gravity.CENTER_VERTICAL);
          key.setPadding(3, 0, 3, 0);
          // Fixed center key and equal side cells keep OK and both dividers screen-centered.
          hint.addView(key, new LinearLayout.LayoutParams(i == 1 ? 40 : 0, 23, i == 1 ? 0 : 1));
        } else hint.addView(key, new LinearLayout.LayoutParams(0, -2, 1));
      }
      hint.setVisibility(View.VISIBLE); immersiveHint(true); if(statusIp!=null)statusIp.refresh(); return;
    }
    String text = LastInput.hints(this);
    if (text.isEmpty()) { hint.setVisibility(View.GONE); immersiveHint(false); if(statusIp!=null)statusIp.refresh(); return; }
    // Reuse the label. No duplicate sets, focus rebuild or transition animation.
    TextView t;
    if (hint.getChildCount() == 1 && hint.getChildAt(0) instanceof TextView) t = (TextView) hint.getChildAt(0);
    else {
      hint.removeAllViews(); t = new TextView(this); t.setTextColor(0xffffffff);
      t.setPadding(dp(12), dp(6), dp(12), dp(6)); hint.addView(t);
    }
    if (!text.contentEquals(t.getText())) t.setText(HintGlyphs.decorate(this, text, t.getCurrentTextColor(), t.getTextSize()));
    hint.setVisibility(View.VISIBLE);
    immersiveHint(true); if(statusIp!=null)statusIp.refresh();
  }
  ImmersiveBars immersive;
  void immersiveHint(boolean shown) { if (immersive == null) immersive = new ImmersiveBars(this); immersive.set(shown); }
  @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (!f) compactSoftkeys.clearRight(); if (f && immersive != null) immersive.reapply(); if (f && page != null && page.active && page.guideReturn != null) page.guideReturn.run(); }
  GuideTuneFeedback guideTune;
  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    LastInput.note(this, e);
    if (guideTune != null) return guideTune.key(e);
    int softkeyIndex=CompactKeyMap.index(this,e);
    // RSK DOWN/repeats/long UP must reach policy unhandled, not fall into BACK/MENU handling.
    if(compact() && softkeyIndex==1)
      return compactSoftkeys.dispatch(e,true,1,() -> CompactTarget.run(this),() -> LauncherControls.showOsd(this));
    if (compactSoftkeys.dispatch(e, compact(), softkeyIndex, () -> CompactTarget.run(this), () -> LauncherControls.showOsd(this))) return true;
    if (iconDrag != null && iconDrag.key(e)) return true;
    if (RemoteActions.dispatch(this,e)) return true;
    if (GuidePager.dispatch(e)) return true;
    if (LauncherDialKeys.dispatch(this, e)) return true;
    return super.dispatchKeyEvent(e);
  }
  @Override public boolean onKeyDown(int k, KeyEvent e) {
    if (k == KeyEvent.KEYCODE_BUTTON_X) { LibrarySettings.show(this); return true; }
    if (k == KeyEvent.KEYCODE_BUTTON_Y) { Toast.makeText(this, "View Options: not implemented yet", Toast.LENGTH_SHORT).show(); return true; }
    if (k == KeyEvent.KEYCODE_BUTTON_A) { View f = getCurrentFocus(); if (f != null) { f.performClick(); return true; } }
    if (k == KeyEvent.KEYCODE_BUTTON_B) { onBackPressed(); return true; }
    if (k == KeyEvent.KEYCODE_BUTTON_START) { View f = getCurrentFocus(); if (f != null && f.performLongClick()) return true; }
    if (k == KeyEvent.KEYCODE_GUIDE || k == KeyEvent.KEYCODE_TV) { reloadFromPrefs(); if (!TabState.detectLiveTv(this)) { Toast.makeText(this, "Configure a playlist in Control Panel / Live TV Settings", Toast.LENGTH_SHORT).show(); return true; } if (!tabs.contains("livetv")) { tabs.add("livetv"); saveTabs(); } select("livetv"); return true; }
    return super.onKeyDown(k, e);
  }
  @Override public void onBackPressed() {
    if (guideTune != null) { guideTune.cancel(); return; }
    if (iconDrag != null && iconDrag.busy()) { iconDrag.cancel(); return; }
    if (filesPage != null && filesPage.back()) return;
    if (page != null && page.dockOpen) { setDock(false); return; }
    if (openFolder != null) { openFolder = null; select(cur); return; }
    if (!cur.equals("home")) select("home");
  }
  @Override protected void onNewIntent(Intent i) { if (iconDrag != null) iconDrag.cancel(); super.onNewIntent(i); final boolean hadFolder = openFolder != null; openFolder = null; if (i.hasExtra("launcherAction")) { final String la = i.getStringExtra("launcherAction"); i.removeExtra("launcherAction"); setIntent(i); h.post(new Runnable() { public void run() { runLauncherAction(la); }}); } if (i.hasExtra("addMedia")) { final String am = i.getStringExtra("addMedia"); i.removeExtra("addMedia"); setIntent(i); h.post(new Runnable() { public void run() { addMedia(am); }}); } if (i.hasExtra("pickWidgetFull")) { final boolean pf = i.getBooleanExtra("pickWidgetFull", true); i.removeExtra("pickWidgetFull"); setIntent(i); h.post(new Runnable() { public void run() { pickWidget(pf); }}); } final String osdSection = i.getStringExtra(GlobalOsd.EXTRA_SECTION); if (osdSection != null) { i.removeExtra(GlobalOsd.EXTRA_SECTION); setIntent(i); if (GlobalOsd.allowedSection(osdSection)) h.post(new Runnable() { public void run() { LauncherControls.open(MainActivity.this, shopButton != null ? shopButton : root, osdSection); }}); return; } if (i.getBooleanExtra("showInputs", false)) { i.removeExtra("showInputs"); h.post(new Runnable() { public void run() { HostInputs.show(MainActivity.this); }}); return; } if (i.getBooleanExtra("showOsd", false)) { i.removeExtra("showOsd"); h.post(new Runnable() { public void run() { LauncherControls.showOsd(MainActivity.this); }}); return; } String ot = i.getStringExtra("openTab"); if (ot != null) { if ("livetv".equals(ot)) reloadFromPrefs(); if (TabOrder.unavailable(ot, widgetsOk, recoOk, TabState.detectLiveTv(this))) ot = "home"; if (!tabs.contains(ot)) { tabs.add(ot); saveTabs(); } if (!"home".equals(ot) || !"home".equals(cur) || hadFolder || page == null) select(ot); } else if (!"home".equals(cur) || hadFolder || page == null) select("home"); }
  @Override public void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); if (appCatalog != null) appCatalog.configurationChanged(); build(); }
  @Override public void onRequestPermissionsResult(int rq, String[] p, int[] r) { if (rq == 10) { askedPhone = false; return; }
    if (rq == 9) { ensureDirs(); select(cur); return; }
    if ((rq == 7 || rq == 8) && (cur.equals("recommendations") || cur.equals("video") || cur.equals("music") || cur.equals("audiobooks") || cur.equals("books") || cur.equals("documents"))) select(cur); }
  NowPlaying nowPlaying;
  @Override protected void onStart() { super.onStart(); lowMemory = false; preloadAll(); if(nowPlaying!=null)nowPlaying.start(); windowStarted=true; if(page!=null && page.dataIp!=null)page.dataIp.start(); registerRemoved(); if (syncReceiver == null) syncReceiver = LauncherSync.register(this, new Runnable() { public void run() { reloadFromPrefs(); }}); try { host.startListening(); } catch (Exception e) {} }
  @Override protected void onStop() { if (hybridPrompt != null) hybridPrompt.close(); if(nowPlaying!=null)nowPlaying.stop(); windowStarted=false; if(page!=null && page.dataIp!=null)page.dataIp.stop(); if (statusIp != null) statusIp.stop(); super.onStop(); if (syncReceiver != null) { try { unregisterReceiver(syncReceiver); } catch (RuntimeException e) {} syncReceiver = null; } try { host.stopListening(); } catch (Exception e) {} stopTick(); }
  @Override protected void onPause() { compactSoftkeys.clear(); if (guideTune != null && !guideTune.handedOff) guideTune.cancel(); LauncherProbe.get(this).stopLauncher(); if(updaterSetup!=null)updaterSetup.pause(); if (iconDrag != null) iconDrag.cancel(); if(statusIp!=null)statusIp.stop(); if (foreground == this) foreground = null; super.onPause(); }
  @Override protected void onDestroy() { if (hybridPrompt != null) hybridPrompt.close(); if (guideTune != null) guideTune.cancel(); unwatchDisplays(); if (iconDrag != null) { iconDrag.cancel(); iconDrag.close(); } if (appCatalog != null) appCatalog.close(); CarrierReapply.detach(this); Accent.stop(this);
    if (statusIp != null) statusIp.stop();
    if (pager != null) pager.abort(); if (page != null) page.destroy(this); discardRetainedHome(); unregisterRemoved(); super.onDestroy(); }
  @Override protected void onResume() { super.onResume(); if (guideTune != null) guideTune.cancel(); if(updaterSetup==null)updaterSetup=new UpdaterSetup(this); updaterSetup.resume(); CarrierReapply.attach(this, this); if (Accent.refresh(this)) accentChanged(); if(statusIp!=null)statusIp.start(); reloadFromPrefs(); SecureSettingsAccess.ensure(this); foreground = this; h.post(() -> openPendingShortcut()); h.post(new Runnable() { public void run() { if (foreground == MainActivity.this) askHybridPresentation(); }}); refreshAppsIfDirty(); ChannelHealthJob.schedule(this); ChannelHealthJob.kick(this); ChannelHealthJob.watchNetwork(this); if (filesPage != null) filesPage.onHostResume(); if (shopButton != null) LauncherControls.updateShop(this, shopButton); if (wallpaper != null) wallpaper.refresh(false); AeroDockBackground.refreshOn(this); ensureDirs(); updateHint(); if (page != null) {
      if (page.wantsTick && page.dataTick == null) startTick(page);
    } }
  @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
    LastInput.note(this, e); if (HomeKeyService.localJoystick(e)) return true; return super.dispatchGenericMotionEvent(e);
  }
  @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
    LastInput.note(this, e); if (iconDrag != null && iconDrag.touch(e)) return true; return super.dispatchTouchEvent(e);
  }

}
