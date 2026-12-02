package com.android.cts.kitsunebihome;

import android.animation.ValueAnimator;
import android.view.View;
import android.widget.GridLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;

/**
 * One built tab page and ALL state it owns. Builders write only here (via MainActivity.target()).
 * Offscreen (inactive) records have no effects: no ticks, no focus, no publish, no shared-singleton changes.
 * Anything that must happen only for the visible page goes through whenActive/activate.
 */
final class PageRecord {
  final String id;
  final int generation;
  View view;
  String preferenceSignature = "";
  volatile boolean active, destroyed;
  // owned page state
  HomeFavoritesGrid favGrid;
  final List<IconSurface> iconSurfaces = new ArrayList<IconSurface>();
  GridLayout dockRow1, dockRow2;
  boolean dockOpen;
  ValueAnimator dockAnimator;
  View dockAvoidance;
  /** Dock container regardless of parent. dockVertical = landscape side dock hosted outside the page. */
  View dockBox; boolean dockVertical; android.widget.ScrollView dockScroll; IconDock dock;
  TextView dataTv;
  DataWidgetIp dataIp;
  String dataId = DataUnits.DEFAULT_ID;
  GuidePager guidePager;
  Runnable guideReturn;
  String guideLastTuned = "";
  private final java.util.Map<String,Long> guideIds = new java.util.HashMap<String,Long>();
  private long nextGuideId = 1;
  long guideStableId(String exactId) {
    if (exactId == null) return nextGuideId++;
    Long existing = guideIds.get(exactId);
    if (existing != null) return existing;
    long id = nextGuideId++; guideIds.put(exactId, id); return id;
  }
  FilesPage filesPage;
  Runnable dataTick;
  boolean wantsTick;
  final java.util.Set<Integer> widgetIds = new java.util.HashSet<Integer>();
  long lastBytes, lastT; int interval = 3000;
  Future<?> pendingSort;
  private final List<Runnable> activateTasks = new ArrayList<Runnable>();

  PageRecord(String id, int generation) { this.id = id; this.generation = generation; }

  boolean alive() { return !destroyed; }

  /** Runs now when this record is the visible one, otherwise on activation. Dropped when destroyed. */
  private final java.util.Map<Integer,Runnable> latest = new java.util.HashMap<Integer,Runnable>();
  /** Coalesces queued work per key: only the latest runnable runs on activation. */
  void whenActiveLatest(final int key, final Runnable r) {
    if (destroyed) return; if (active) { r.run(); return; }
    if (latest.put(key, r) == null) activateTasks.add(new Runnable() { public void run() { Runnable x = latest.remove(key); if (x != null && active && !destroyed) x.run(); }});
  }
  void whenActive(Runnable r) { if (destroyed) return; if (active) r.run(); else activateTasks.add(r); }

  void activate(MainActivity a) {
    if (destroyed || active) return;
    active = true;
    if (wantsTick) a.startTick(this);
    if (dataIp != null) dataIp.start();
    if (guideReturn != null) guideReturn.run();
    List<Runnable> run = new ArrayList<Runnable>(activateTasks); activateTasks.clear();
    for (Runnable r : run) r.run();
  }

  /** Visible to hidden: stops only this record's tick. Nothing else is touched. */
  void deactivate(MainActivity a) {
    if (!active) return;
    if (guidePager != null) guidePager.cancelPending();
    active = false;
    if ("livetv".equals(id)) GuideFocus.disarmAny();
    a.stopTick(this);
    if (dataIp != null) dataIp.stop();
  }

  /** Final teardown of only what this record owns. Never touches another record. Idempotent. */
  void destroy(MainActivity a) {
    if (destroyed) return;
    if (a.iconDrag != null) a.iconDrag.pageDestroyed(this);
    for (IconSurface surface : new ArrayList<IconSurface>(iconSurfaces)) surface.destroy();
    iconSurfaces.clear();
    deactivate(a);
    destroyed = true;
    if (filesPage != null) filesPage.detach();
    if (dockAnimator != null) dockAnimator.cancel();
    if (pendingSort != null) pendingSort.cancel(true);
    a.stopTick(this);
    if (dataIp != null) dataIp.stop(); dataIp=null;
    a.dockDetach(this);
    activateTasks.clear(); latest.clear();
    favGrid = null; dockRow1 = null; dockRow2 = null; dockAnimator = null; dockAvoidance = null; dockBox = null; dock = null; dockScroll = null; dataTv = null;
    guideIds.clear(); guideReturn = null; guidePager = null; filesPage = null; dataTick = null; pendingSort = null;
  }
}
