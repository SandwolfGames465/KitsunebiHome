package com.android.cts.kitsunebihome;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.SystemClock;
import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Occasional background HLS probes. Native JobScheduler, unmetered only, no deadline, main process.
 * Runtime re-checks idle, unmetered and landscape-or-powered before every request and during reads.
 * Service must be declared with android:permission="android.permission.BIND_JOB_SERVICE".
 */
public class ChannelHealthJob extends JobService {
  private static final String CURSOR = "health_probe_cursor";
  private final Object lock = new Object();
  private Worker current; private long generation;
  private BroadcastReceiver receiver;

  /** Idempotent: keeps an existing job (and its period). Call from main onResume. */
  static void schedule(Context c) {
    JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    if (js == null) return;
    try {
      for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == HealthProbePolicy.JOB_ID) return;
      js.schedule(new JobInfo.Builder(HealthProbePolicy.JOB_ID, new ComponentName(c, ChannelHealthJob.class))
          .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setRequiresCharging(true)
          .setPersisted(false).setPeriodic(HealthProbePolicy.INTERVAL_MS).build());
    } catch (RuntimeException ignored) {}
  }
  /** Launch, Live TV open: one resumable unmetered sweep, at most every 30 min. Pending one-shot also covers network regain (waits for unmetered). Runtime gates still apply. */
  static void kick(Context c) {
    try {
      JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE); if (js == null) return;
      for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == HealthProbePolicy.KICK_JOB_ID) return;
      android.content.SharedPreferences sp = c.getSharedPreferences("k", 0);
      long now = System.currentTimeMillis(), last = sp.getLong("health_kick_at", 0);
      if (last != 0 && now >= last && now - last < HealthProbePolicy.KICK_MIN_GAP_MS) return;
      sp.edit().putLong("health_kick_at", now).apply();
      js.schedule(new JobInfo.Builder(HealthProbePolicy.KICK_JOB_ID, new ComponentName(c, ChannelHealthJob.class))
          .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setRequiresCharging(false).setPersisted(false).build());
    } catch (RuntimeException ignored) {}
  }
  static void cancel(Context c) {
    try { JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE); if (js != null) { js.cancel(HealthProbePolicy.JOB_ID); js.cancel(HealthProbePolicy.KICK_JOB_ID); } }
    catch (RuntimeException ignored) {}
  }

  /** Current facts. Unknowns are never favourable. */
  static HealthProbePolicy.Env snapshot(Context c, Network bound) {
    Configuration cfg = c.getResources().getConfiguration();
    boolean land = cfg != null && cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
    Intent b = null;
    try { b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); } catch (RuntimeException ignored) {}
    int power = b == null ? HealthProbePolicy.POWER_UNKNOWN : HealthProbePolicy.power(true, b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
        b.getIntExtra(BatteryManager.EXTRA_STATUS, 0), b.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true));
    return new HealthProbePolicy.Env(land, power, unmetered(c, bound), HealthPlaybackGate.state(c));
  }

  static boolean unmetered(Context c, Network bound) {
    try {
      ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
      if (cm == null) return false;
      if (Build.VERSION.SDK_INT >= 23) {
        Network n = bound != null ? bound : cm.getActiveNetwork(); if (n == null) return false;
        NetworkCapabilities nc = cm.getNetworkCapabilities(n);
        return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
      }
      return cm.getActiveNetworkInfo() != null && cm.getActiveNetworkInfo().isConnected() && !cm.isActiveNetworkMetered();
    } catch (RuntimeException e) { return false; }
  }

  /** API28 job network lives in its own class so API21 verification never sees it. */
  private static final class Api28 { static Network network(JobParameters p) { return p.getNetwork(); } }
  private static Network jobNetwork(JobParameters p) { return Build.VERSION.SDK_INT >= 28 ? Api28.network(p) : null; }

  @Override public boolean onStartJob(JobParameters params) {
    Context c = getApplicationContext();
    if (!HealthProbePolicy.allowed(snapshot(c, jobNetwork(params)))) return false;
    final Worker w; synchronized (lock) {
      if (current != null) current.cancel();
      w = new Worker(c, params, ++generation); current = w;
    }
    watch(w);
    try { w.start(); } catch (RuntimeException e) { synchronized (lock) { current = null; } unwatch(); return false; }
    return true;
  }
  @Override public boolean onStopJob(JobParameters params) {
    Worker w; synchronized (lock) { w = current; current = null; }
    if (w != null) w.cancel();
    unwatch();
    return false; // periodic job continues; an interrupted sweep resumes from the saved cursor
  }

  private void watch(final Worker w) {
    unwatch();
    receiver = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { w.recheck(); } };
    IntentFilter f = new IntentFilter(Intent.ACTION_POWER_DISCONNECTED); f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
    try { getApplicationContext().registerReceiver(receiver, f); } catch (RuntimeException e) { receiver = null; }
  }
  private void unwatch() {
    BroadcastReceiver r = receiver; receiver = null;
    if (r != null) try { getApplicationContext().unregisterReceiver(r); } catch (RuntimeException ignored) {}
  }

  private final class Worker implements ChannelProbe.Host {
    final Context ctx; final JobParameters params; final long gen; final Network net;
    final ThreadPoolExecutor exec = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(1));
    volatile boolean cancelled; volatile ChannelProbe active; long lastPoll; boolean lastAllowed = true;
    Worker(Context c, JobParameters p, long g) { ctx = c; params = p; gen = g; net = jobNetwork(p); }
    void start() { exec.execute(new Runnable() { public void run() { work(); } }); exec.shutdown(); }
    void cancel() { cancelled = true; ChannelProbe p = active; if (p != null) p.cancel(); }
    void recheck() { if (!HealthProbePolicy.allowed(snapshotSafe())) cancel(); }
    HealthProbePolicy.Env snapshotSafe() { try { return snapshot(ctx, net); } catch (RuntimeException e) { return null; } }

    public long nanos() { return SystemClock.elapsedRealtimeNanos(); }
    public boolean allowed() {
      if (cancelled) return false;
      synchronized (this) {
        if (lastPoll != 0 && SystemClock.elapsedRealtime() - lastPoll < 200) return lastAllowed;
      }
      boolean ok = HealthProbePolicy.allowed(snapshotSafe());
      synchronized (this) { lastAllowed = ok; lastPoll = SystemClock.elapsedRealtime() | 1; } // value and stamp published together
      if (!ok) cancelled = true;
      return ok;
    }
    public URLConnection open(URL url) throws IOException {
      // Fresh, uncached check before every request; fail closed.
      if (cancelled || !HealthProbePolicy.allowed(snapshotSafe())) { cancelled = true; throw new IOException("blocked"); }
      return net != null ? net.openConnection(url) : url.openConnection();
    }

    void work() {
      try {
        LiveData.loadCache(ctx);
        List<LiveData.Channel> list; synchronized (LiveData.channels) { list = new ArrayList<LiveData.Channel>(LiveData.channels); }
        int cursor = ctx.getSharedPreferences("k", 0).getInt(CURSOR, 0);
        List<Integer> picks = HealthProbePolicy.pick(list, cursor, HealthProbePolicy.MAX_CHANNELS_RUN);
        ChannelProbe.Budget budget = new ChannelProbe.Budget();
        int last = cursor;
        for (int idx : picks) {
          if (cancelled || budget.bytes >= HealthProbePolicy.JOB_BYTES - HealthProbePolicy.SEGMENT_CAP) break;
          LiveData.Channel ch = list.get(idx); last = idx + 1;
          ChannelProbe p = new ChannelProbe(this, budget); active = p;
          if (cancelled) { p.cancel(); break; }
          ChannelProbe.Result r = p.run(new PlaybackRequest(ch.url, ch)); active = null;
          if (cancelled) break; // a result gathered while conditions changed is not trusted
          if (r.kind == HealthProbePolicy.OK) ChannelHealth.noteProbe(ctx, ch, r.ratio, true);
          else if (r.kind == HealthProbePolicy.FAIL) { ChannelHealth.noteProbe(ctx, ch, Double.NaN, false); ChannelHealth.noteOnAirFail(ctx, ch); }
          if (r.media) ChannelHealth.noteOnAir(ctx, ch); // only validated media proves on air; a ratio alone does not
          // UNSURE (no media), SKIP, ABORT: nothing else recorded
        }
        if (!picks.isEmpty()) ctx.getSharedPreferences("k", 0).edit().putInt(CURSOR, last).apply();
      } catch (RuntimeException ignored) {
      } finally { finish(); }
    }
    void finish() {
      boolean mine; synchronized (lock) { mine = current == this; if (mine) current = null; }
      if (mine) { unwatchSafe(); try { jobFinished(params, false); } catch (RuntimeException ignored) {} }
    }
    void unwatchSafe() { try { unwatch(); } catch (RuntimeException ignored) {} }
  }
}
