package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;

/** TEMP test build only (src-temp). Delegates to the real collectors. */
final class LauncherProbe {
  static final boolean AVAILABLE = true;
  static final int HOME = 0, APPS = 1, PAGING = 2, DOCK = 3, OSD = 4;
  static final int FRAME_CALLBACK=0, WIDGET_TICK=1, WIDGET_IP=2, STATUS_IP=3, CLOCK=4,
      NOTIFICATION=5, ACCESSIBILITY=6, JOYSTICK_WATCH=7, HEALTH_JOB=8, HEALTH_REQUEST=9,
      UPDATER_JOB=10, REPORT_JOB=11, REBOOT_ACQUIRE=12, REBOOT_RELEASE=13;
  static final class Probe {
    private final PerformanceReport r;
    Probe(PerformanceReport r) { this.r = r; }
    String status() { return r.status(); }
    void menu(Context c) { r.menu(c); }
    void shareMenu(Context c) { r.shareMenu(c); }
    void watchScroll(RecyclerView view, int kind) { r.watchScroll(view, kind); }
    void overlayInput(View owner, int action) { r.overlayInput(owner, action); }
    void pulse(int kind, View owner, long window) { r.pulse(kind, owner, window); }
    void stop(View owner) { r.stop(owner); }
    void stopLauncher() { r.stopLauncher(); }
  }
  static Probe get(Context c) { return new Probe(PerformanceReport.get(c)); }
  static void note(int kind) { PerformanceReport.note(kind); }
  static void playbackChanged() { PerformanceReport.playbackChanged(); }
  static void vlcEvent(String event) { VlcFullLogs.event(event); }
  static void vlcTune(String name, String id) { VlcFullLogs.tune(name, id); }
  static void vlcConfigure(Context c, long session, long until, boolean finish) { VlcFullLogs.configure(c, session, until, finish); }
  static android.os.IBinder lifetime(Context c) { return new PlayerDiagnostics(c); }
}
