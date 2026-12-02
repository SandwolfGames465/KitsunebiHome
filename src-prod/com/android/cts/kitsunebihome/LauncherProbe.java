package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;

/** Production build: every hook is an empty method. No collection, storage or network code exists here. */
final class LauncherProbe {
  static final boolean AVAILABLE = false;
  static final int HOME = 0, APPS = 1, PAGING = 2, DOCK = 3, OSD = 4;
  static final int FRAME_CALLBACK=0, WIDGET_TICK=1, WIDGET_IP=2, STATUS_IP=3, CLOCK=4,
      NOTIFICATION=5, ACCESSIBILITY=6, JOYSTICK_WATCH=7, HEALTH_JOB=8, HEALTH_REQUEST=9,
      UPDATER_JOB=10, REPORT_JOB=11, REBOOT_ACQUIRE=12, REBOOT_RELEASE=13;
  private static final Probe NONE = new Probe();
  static final class Probe {
    String status() { return ""; }
    void menu(Context c) {}
    void shareMenu(Context c) {}
    void watchScroll(RecyclerView view, int kind) {}
    void overlayInput(View owner, int action) {}
    void pulse(int kind, View owner, long window) {}
    void stop(View owner) {}
    void stopLauncher() {}
  }
  static Probe get(Context c) { return NONE; }
  static void note(int kind) {}
  static void playbackChanged() {}
  static void vlcEvent(String event) {}
  static void vlcTune(String name, String id) {}
  static void vlcConfigure(Context c, long session, long until, boolean finish) {}
  static android.os.IBinder lifetime(Context c) { return new android.os.Binder(); }
}
