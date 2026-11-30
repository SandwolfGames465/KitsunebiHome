package com.android.cts.kitsunebihome;

import android.animation.ValueAnimator;
import android.view.View;
import android.widget.GridLayout;

/** One built tab page and the state it owns. Phase 1: single record, MainActivity aliases mirror the active one. */
final class PageRecord {
  final String id;
  final int generation;
  View view;
  boolean active, destroyed;
  HomeFavoritesGrid favGrid;
  GridLayout dockRow1, dockRow2;
  boolean dockOpen;
  ValueAnimator dockAnimator;
  GuidePager guidePager;
  FilesPage filesPage;
  Runnable dataTick;

  PageRecord(String id, int generation) { this.id = id; this.generation = generation; }

  /** Copies the activity's page-owned fields into this record. */
  void capture(MainActivity a) {
    favGrid = a.favGrid; dockRow1 = a.dockRow1; dockRow2 = a.dockRow2; dockOpen = a.dockOpen;
    dockAnimator = a.dockAnimator; guidePager = a.guidePager; filesPage = a.filesPage; dataTick = a.dataTick;
  }

  /** Rebinds the activity aliases to this record's state. */
  void activate(MainActivity a) {
    if (destroyed) return;
    active = true;
    a.favGrid = favGrid; a.dockRow1 = dockRow1; a.dockRow2 = dockRow2; a.dockOpen = dockOpen;
    a.dockAnimator = dockAnimator; a.guidePager = guidePager; a.filesPage = filesPage; a.dataTick = dataTick;
  }

  /** Final teardown of everything this record owns. Idempotent. */
  void destroy(MainActivity a) {
    if (destroyed) return;
    capture(a);
    active = false; destroyed = true;
    if (filesPage != null) filesPage.detach();
    if (dockAnimator != null) dockAnimator.cancel();
    if (dataTick != null) a.h.removeCallbacks(dataTick);
    if (a.filesPage == filesPage) a.filesPage = null;
    if (a.guidePager == guidePager) a.guidePager = null;
    if (a.dockAnimator == dockAnimator) a.dockAnimator = null;
    if (a.dataTick == dataTick) a.dataTick = null;
    favGrid = null; dockRow1 = null; dockRow2 = null; dockAnimator = null; guidePager = null; filesPage = null; dataTick = null;
  }
}
