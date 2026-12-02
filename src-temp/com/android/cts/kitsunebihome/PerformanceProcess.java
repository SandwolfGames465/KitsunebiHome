package com.android.cts.kitsunebihome;

import java.util.concurrent.atomic.AtomicLongArray;

/** Event/snapshot-only accounting. No timer, identity, wakeup inference, or wake lock. */
final class PerformanceProcess {
  static final int FRAME_CALLBACK=0, WIDGET_TICK=1, WIDGET_IP=2, STATUS_IP=3, CLOCK=4,
      NOTIFICATION=5, ACCESSIBILITY=6, JOYSTICK_WATCH=7, HEALTH_JOB=8, HEALTH_REQUEST=9,
      UPDATER_JOB=10, REPORT_JOB=11, REBOOT_ACQUIRE=12, REBOOT_RELEASE=13;
  private static final String[] NAMES = {"frame callbacks", "widget tick callbacks", "widget IP refresh callbacks",
      "status IP callbacks", "clock callbacks", "notification listener callbacks", "accessibility callbacks",
      "joystick watch callbacks", "health job starts", "health network open attempts", "updater job starts",
      "report job starts", "reboot wake-lock acquire calls", "reboot wake-lock explicit release calls"};
  final AtomicLongArray counts = new AtomicLongArray(NAMES.length);
  private long cpuStart, elapsedStart, uptimeStart, boundary, onTime, offTime, changes;
  private boolean screen, initialized;
  synchronized void begin(long cpu, long elapsed, long uptime, boolean interactive) {
    cpuStart=cpu; elapsedStart=elapsed; uptimeStart=uptime; boundary=elapsed;
    onTime=offTime=changes=0; screen=interactive; initialized=true;
    for(int i=0;i<NAMES.length;i++) counts.set(i,0);
  }
  synchronized void screen(long elapsed, boolean interactive) {
    if(!initialized || screen==interactive)return;
    accrue(elapsed);screen=interactive;changes++;
  }
  private void accrue(long elapsed) {
    long delta=Math.max(0,elapsed-boundary);
    if(screen)onTime+=delta;else offTime+=delta;
    boundary=elapsed;
  }
  synchronized String report(long cpu, long elapsed, long uptime) {
    if(!initialized)return "Process accounting unavailable\n";
    accrue(elapsed);
    StringBuilder out=new StringBuilder("Launcher process only, since recorder initialization in this process; excludes :player and other processes. Includes reporter overhead.\n")
        .append("CPU ms=").append(Math.max(0,cpu-cpuStart)).append("\nElapsed session ms=").append(Math.max(0,elapsed-elapsedStart))
        .append("\nUptime session ms=").append(Math.max(0,uptime-uptimeStart))
        .append("\nInteractive screen ms=").append(onTime).append("\nNoninteractive screen ms=").append(offTime)
        .append("\nScreen interactive now=").append(screen).append("\nScreen transitions observed=").append(changes)
        .append("\nSelected app-owned counters, NOT kernel/system wakeups. Wake-lock counts are calls at instrumented sites, not duration or system-held totals; timeout release is not an explicit release call.\n");
    for(int i=0;i<NAMES.length;i++)out.append(NAMES[i]).append('=').append(counts.get(i)).append('\n');
    return out.toString();
  }
}
