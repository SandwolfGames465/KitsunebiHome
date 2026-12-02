package com.android.cts.kitsunebihome;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.*;
import android.os.*;
import android.util.AtomicFile;
import android.view.Choreographer;
import android.view.View;
import android.view.Display;
import android.hardware.display.DisplayManager;
import android.widget.Toast;
import androidx.recyclerview.widget.RecyclerView;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

final class PerformanceReport implements Choreographer.FrameCallback {
  static final String CONSENT = "Enabling this will send a getprop of your device's model and build, and send performance stats for the next few days.";
  static final int HOME = 0, APPS = 1, PAGING = 2, DOCK = 3, OSD = 4;
  private static final String[] LABELS = {"Home scroll", "Apps scroll", "Paging", "Dock", "Control Panel OSD"};
  private static final long PERIOD = 3 * 60 * 60 * 1000L;
  private static final int JOB_UPLOAD = 58301, JOB_EXPIRY = 58302;
  private static PerformanceReport instance;
  static PerformanceReport get(Context c) {
    if (instance == null) {
      // Resolve once, before constructing handlers, preferences, workers or counters.
      String name = PlayerKill.processName(c);
      boolean launcher = c.getPackageName().equals(name);
      instance = new PerformanceReport(c.getApplicationContext(), launcher);
    }
    return instance;
  }
  private final Context app;
  private final SharedPreferences state;
  private final Handler ui;
  private final ExecutorService worker;
  private final AtomicFile file;
  private final String endpoint;
  private PerformanceIntervals[] stats;
  private final long[] interactionPulses;
  private volatile long deadline;
  private long activeUntil;
  private long elapsedDeadline;
  private View surface;
  private int scenario = -1;
  private boolean posted, busy;
  private volatile boolean finalizing;
  private final android.os.PowerManager power;
  private final DisplayManager displays;
  private final DisplayManager.DisplayListener displayEvents = new DisplayManager.DisplayListener() {
    public void onDisplayAdded(int id) {}
    public void onDisplayRemoved(int id) { if (surface != null) stop(null); }
    public void onDisplayChanged(int id) { if (surface != null && scenario >= 0) displayRate(); }
  };
  private void displayRate() {
    Display display = surface.getDisplay();
    samples()[scenario].refreshRate(display == null ? 0 : display.getRefreshRate());
  }
  private long started;
  private final PerformanceProcess process;
  private boolean observing, screenInteractive;
  private final BroadcastReceiver screenEvents = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) {
      boolean interactive = power != null && power.isInteractive();
      screenInteractive = interactive;
      process.screen(SystemClock.elapsedRealtime(), interactive);
      if (!interactive) stop(null);
      if (!enabled() && deadline != 0) finish(false, null);
    }
  };
  static void note(int kind) {
    PerformanceReport p = instance;
    if (p != null && p.enabled()) p.process.counts.incrementAndGet(kind);
  }
  private void observe() {
    screenInteractive = power != null && power.isInteractive();
    process.begin(android.os.Process.getElapsedCpuTime(), SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(),
        power != null && power.isInteractive());
    if (observing) return;
    IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_SCREEN_OFF);
    if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(screenEvents, f, Context.RECEIVER_NOT_EXPORTED);
    else app.registerReceiver(screenEvents, f);
    if (displays != null) displays.registerDisplayListener(displayEvents, ui);
    observing = true;
  }
  private void unobserve() {
    if (!observing) return;
    app.unregisterReceiver(screenEvents);
    if (displays != null) displays.unregisterDisplayListener(displayEvents);
    observing = false;
  }
  private final Runnable expiry = () -> finish(false, null);
  private PerformanceReport(Context c, boolean launcher) {
    app = c;
    if (!launcher) {
      ui = null; worker = null; state = null; file = null; endpoint = "";
      power = null; displays = null; process = null; interactionPulses = null;
      return;
    }
    ui = new Handler(Looper.getMainLooper());
    worker = Executors.newSingleThreadExecutor();
    process = new PerformanceProcess();
    interactionPulses = new long[LABELS.length];
    power = (android.os.PowerManager)c.getSystemService(Context.POWER_SERVICE);
    displays = (DisplayManager)c.getSystemService(Context.DISPLAY_SERVICE);
    state = c.getSharedPreferences("performance_report", 0);
    file = new AtomicFile(new File(c.getFilesDir(), "performance-report.txt"));
    int r = c.getResources().getIdentifier("performance_report_test_endpoint", "string", c.getPackageName());
    endpoint = r == 0 ? "" : c.getString(r);
    started = state.getLong("started", 0);
    deadline = state.getLong("deadline", 0);
    if (deadline != 0) {
      long nowElapsed = SystemClock.elapsedRealtime();
      long since = state.getLong("started_elapsed", -1);
      long boot = System.currentTimeMillis() - nowElapsed;
      long savedBoot = state.getLong("boot_epoch", Long.MIN_VALUE);
      // Preserve the same-boot monotonic limit across process death. A reboot or
      // clock discontinuity ends the temporary session conservatively.
      if (since < 0 || nowElapsed < since || savedBoot == Long.MIN_VALUE ||
          Math.abs(boot - savedBoot) > 60000) elapsedDeadline = nowElapsed;
      else elapsedDeadline = since + PerformanceIntervals.DURATION_MS;
      if (enabled()) { observe(); syncDiagnostics(); }
      armExpiry();
    }
  }
  boolean enabled() { return deadline != 0 && remaining() > 0; }
  private long remaining() {
    return Math.min(Math.min(PerformanceIntervals.DURATION_MS, deadline - System.currentTimeMillis()), elapsedDeadline == 0 ?
        PerformanceIntervals.DURATION_MS : elapsedDeadline - SystemClock.elapsedRealtime());
  }
  private void armExpiry() {
    elapsedDeadline = SystemClock.elapsedRealtime() + Math.max(0, remaining());
    ui.removeCallbacks(expiry);
    ui.postDelayed(expiry, Math.max(0, remaining()));
  }
  private PerformanceIntervals[] samples() {
    if (stats == null) {
      stats = new PerformanceIntervals[LABELS.length];
      for (int i = 0; i < stats.length; i++) stats[i] = new PerformanceIntervals();
    }
    return stats;
  }
  String status() {
    return enabled() ? "ON · expires " + android.text.format.DateFormat.format("MMM d HH:mm", deadline) : "OFF";
  }
  void menu(Context c) {
    if (ui == null) return;
    if (enabled()) { finish(true, c); return; }
    if (deadline != 0) finish(false, null);
    String message = endpoint.isEmpty() ? "Records a local performance report for up to 72 hours. Nothing is uploaded." : CONSENT;
    new OsdDialog.Builder(c).setTitle("Performance report · up to 72 hours").setMessage(message)
        .setNegativeButton("Cancel", null).setPositiveButton("Enable", (d, w) -> start()).show();
  }
  void start() {
    if (ui == null || deadline != 0 || finalizing) return;
    stats = null; java.util.Arrays.fill(interactionPulses, 0); elapsedDeadline = 0;
    worker.execute(() -> diagnosticText = "");
    started = System.currentTimeMillis();
    deadline = started + PerformanceIntervals.DURATION_MS;
    state.edit().putLong("started", started).putLong("deadline", deadline)
        .putLong("started_elapsed", SystemClock.elapsedRealtime())
        .putLong("boot_epoch", System.currentTimeMillis() - SystemClock.elapsedRealtime()).apply();
    observe();
    syncDiagnostics();
    armExpiry();
    schedule(JOB_EXPIRY, PerformanceIntervals.DURATION_MS, false);
    if (!endpoint.isEmpty()) schedule(JOB_UPLOAD, PERIOD, true);
  }
  void watchScroll(RecyclerView view, int kind) {
    if (ui == null) return;
    view.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override public void onScrolled(RecyclerView v, int dx, int dy) {
        if (dx != 0 || dy != 0)
          pulse(kind, v, 140);
      }
      @Override public void onScrollStateChanged(RecyclerView v, int state) {
        // Keep the final traversal and short programmatic/D-pad scrolls in the
        // same bounded window. IDLE alone must not erase an as-yet-unsampled scroll.
        if (state != RecyclerView.SCROLL_STATE_IDLE || surface == v) pulse(kind, v, 140);
      }
    });
  }
  void overlayInput(View owner, int action) {
    if (action == android.view.MotionEvent.ACTION_CANCEL) stop(owner);
    else if (action == android.view.MotionEvent.ACTION_DOWN ||
        action == android.view.MotionEvent.ACTION_MOVE || action == android.view.MotionEvent.ACTION_UP)
      pulse(OSD, owner, 220);
  }
  void pulse(int kind, View owner, long window) {
    if (!enabled()) return;
    interactionPulses[kind]++;
    if (PlaybackPresence.active || owner == null || !owner.isAttachedToWindow() || !screenInteractive) return;
    if (kind != OSD && (GlobalOsd.visible() || !OsdDialog.OPEN.isEmpty())) return;
    if (surface != owner || scenario != kind || SystemClock.uptimeMillis() > activeUntil) {
      stop(null); samples()[kind].resetAnchor();
      surface = owner; scenario = kind; displayRate();
    }
    activeUntil = SystemClock.uptimeMillis() + window;
    post();
  }
  private void post() {
    if (!posted) { posted = true; Choreographer.getInstance().postFrameCallback(this); }
  }
  void stop(View owner) {
    if (owner != null && surface != owner) return;
    if (posted) Choreographer.getInstance().removeFrameCallback(this);
    if (scenario >= 0) samples()[scenario].resetAnchor();
    posted = false; surface = null; scenario = -1;
  }
  void stopLauncher() { stop(null); }
  static void playbackChanged() {
    PerformanceReport p = instance;
    if (p != null && p.ui != null) p.ui.post(() -> {
      if (PlaybackPresence.active) p.stop(null);
      p.syncDiagnostics();
    });
  }
  @Override public void doFrame(long ns) {
    posted = false;
    note(PerformanceProcess.FRAME_CALLBACK);
    if (PlaybackPresence.active || scenario < 0 || !enabled() || !surface.isAttachedToWindow() || !surface.isShown() ||
        surface.getWindowVisibility() != View.VISIBLE || !screenInteractive || SystemClock.uptimeMillis() > activeUntil) {
      stop(null); return;
    }
    stats[scenario].sample(ns);
    post();
  }
  private android.os.IBinder diagnosticOwner;
  private String diagnosticText = "";
  private final Runnable diagnosticsPoll = () -> syncDiagnostics();
  private void syncDiagnostics() {
    if (ui == null) return;
    ui.removeCallbacks(diagnosticsPoll);
    final android.os.IBinder old = diagnosticOwner;
    final android.os.IBinder next = enabled() ? PlaybackPresence.owner : null;
    diagnosticOwner = next;
    final long session = started, left = enabled() ? Math.max(0,remaining()) : 0;
    final long until = left > 0 ? SystemClock.elapsedRealtime()+left : 0;
    worker.execute(() -> {
      if(old != null && old != next) {
        PlayerDiagnostics.request(old,session,0,false);
        retainDiagnostics(PlayerDiagnostics.request(old,session,0,true));
      }
      if(next != null && enabled() && started == session) {
        PlayerDiagnostics.request(next,session,until,false);
        retainDiagnostics(PlayerDiagnostics.request(next,session,0,true));
      }
    });
    if(next != null && left > 0) ui.postDelayed(diagnosticsPoll,Math.min(60000,left));
  }
  private void retainDiagnostics(String text) {
    if(text != null && !text.isEmpty()) diagnosticText=text.substring(0,Math.min(8192,text.length()));
  }
  private void schedule(int id, long delay, boolean network) {
    JobScheduler jobs = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    if (jobs == null) return;
    JobInfo.Builder b = new JobInfo.Builder(id, new ComponentName(app, PerformanceReportJob.class)).setMinimumLatency(delay);
    if (network) b.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    jobs.schedule(b.build());
  }
  private void cancelJobs() {
    JobScheduler jobs = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    if (jobs != null) { jobs.cancel(JOB_UPLOAD); jobs.cancel(JOB_EXPIRY); }
  }
  boolean runJob(int id, Runnable done) {
    if (ui == null) return false;
    if (id == JOB_EXPIRY || !enabled()) { finish(false, null); return false; }
    if (id != JOB_UPLOAD || endpoint.isEmpty()) return false;
    if (remaining() > PERIOD) schedule(JOB_UPLOAD, PERIOD, true);
    return save("Periodic snapshot", true, done);
  }
  void finish(boolean user, Context c) {
    if (deadline == 0) return;
    process.screen(SystemClock.elapsedRealtime(), power != null && power.isInteractive());
    unobserve();
    finalizing = true;
    deadline = elapsedDeadline = 0;
    PlayerDiagnostics.disable(diagnosticOwner);
    syncDiagnostics();
    stop(null); ui.removeCallbacks(expiry); cancelJobs();
    state.edit().remove("deadline").remove("started").remove("started_elapsed").remove("boot_epoch").apply();
    save(user ? "Stopped by user" : "72-hour limit reached", !endpoint.isEmpty(),
        c == null ? null : () -> shareMenu(c));
  }
  private boolean save(String status, boolean send, Runnable done) {
    final boolean periodic = "Periodic snapshot".equals(status);
    if (periodic && (busy || finalizing)) return false;
    busy = true;
    final String processReport = process.report(android.os.Process.getElapsedCpuTime(),
        SystemClock.elapsedRealtime(), SystemClock.uptimeMillis());
    final long sessionStarted = started;
    final long sessionEnds = deadline == 0 ? started + PerformanceIntervals.DURATION_MS : deadline;
    final long[] pulses = interactionPulses.clone();
    PerformanceIntervals[] copy = new PerformanceIntervals[LABELS.length];
    for (int i = 0; i < copy.length; i++) copy[i] = samples()[i].snapshot();
    worker.execute(() -> {
      try {
        StringBuilder text = new StringBuilder("KitsunebiHome performance report\n").append(status)
            .append("\nMaximum collection window 72 hours. Collection deadline (UTC epoch ms)=").append(sessionEnds)
            .append("\nSession start (UTC epoch ms)=").append(sessionStarted)
            .append("\nStatistics cover this recorder process lifetime only. CPU/app counters include background time. Frame intervals require a visible interactive surface and bounded interaction windows (scroll plus final traversal 140 ms, paging 190 to 220 ms, dock 140 to 250 ms, overlay input 220 ms); idle gaps reset anchors.\n")
            .append("N counts intervals between main-thread Choreographer frame timestamps during active interactions, not displayed frames, GPU time, or presentation FPS. Long intervals exceed 1.5x the reported display refresh interval (60 Hz fallback if unavailable); refresh changes reset anchors. Percentiles are rounded up to 0.25 ms bins (over 2000 ms grouped).\n")
            .append("Model=").append(field(Build.MODEL)).append("\nBuild=").append(field(Build.ID))
            .append("\nFingerprint=").append(field(Build.FINGERPRINT)).append("\nSDK=").append(Build.VERSION.SDK_INT).append('\n');
        android.os.IBinder player=diagnosticOwner;
        if(player!=null)retainDiagnostics(PlayerDiagnostics.request(player,sessionStarted,0,true));
        text.append(processReport);
        if(!endpoint.isEmpty())text.append("\nStandalone VLC LOGCHUNK uploads match the session start above.\n");
        text.append("\nPlayback diagnostics: exact allowlisted native VLC messages only; no media URLs, paths or free-form payloads. "
            +"Examples limited to 32 rows and one per category per second. Counts are observed messages, not measured dropped-frame totals. "
            +"Latest player snapshot only; hard-kill can lose up to 60 seconds. No player Choreographer sampling.\n");
        text.append(diagnosticText.isEmpty()?"No native playback diagnostics observed.\n":diagnosticText);
        for (int i = 0; i < copy.length; i++) {
          text.append(copy[i].report(LABELS[i]));
          text.append("  Interaction hook pulses=").append(pulses[i])
              .append(" (not frames; can be ineligible while obscured or inactive)\n");
        }
        byte[] data = text.toString().getBytes(StandardCharsets.UTF_8);
        FileOutputStream stream = file.startWrite();
        try { stream.write(data); file.finishWrite(stream); }
        catch (IOException ex) { file.failWrite(stream); throw ex; }
        if (send) {
          for (int attempt = 0; attempt < 2; attempt++) {
            if (periodic && (finalizing || remainingForUpload() <= 0)) break;
            if (PerformanceReportPost.send(endpoint, data)) break;
          }
        }
      } catch (IOException ignored) {
        ui.post(() -> Toast.makeText(app, "Could not save performance report", Toast.LENGTH_LONG).show());
      } finally {
        ui.post(() -> { busy = false; if (!periodic) finalizing = false; if (done != null) done.run(); });
      }
    });
    return true;
  }
  private long remainingForUpload() { return state.getLong("deadline", 0) - System.currentTimeMillis(); }
  private static String field(String value) {
    if (value == null) return "";
    return value.substring(0, Math.min(value.length(), 512)).replace('\n', ' ').replace('\r', ' ');
  }
  void shareMenu(Context c) {
    if (ui == null) return;
    new OsdDialog.Builder(c).setTitle("Saved performance report")
        .setItems(new String[]{"Share text file", "Copy report"}, (d, which) -> {
          if (which == 0) {
            Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, PerformanceReportFile.URI)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("Performance report", PerformanceReportFile.URI));
            try { c.startActivity(Intent.createChooser(intent, "Share performance report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (RuntimeException ignored) { Toast.makeText(c, "No sharing app available", Toast.LENGTH_SHORT).show(); }
          } else worker.execute(() -> {
            try {
              String text = new String(file.readFully(), StandardCharsets.UTF_8);
              ui.post(() -> ((ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE))
                  .setPrimaryClip(ClipData.newPlainText("Performance report", text)));
            } catch (IOException ignored) {
              ui.post(() -> Toast.makeText(c, "No saved performance report yet", Toast.LENGTH_SHORT).show());
            }
          });
        }).setNegativeButton("Back", null).show();
  }
}
