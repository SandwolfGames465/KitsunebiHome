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
  static final String SWEEP_ACTIVE = "onair_sweep_active", SWEEP_CURSOR = "onair_sweep_cursor", SWEEP_TOTAL = "onair_sweep_total", SWEEP_DONE_AT = "onair_sweep_done_at";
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
  /** Launch, Live TV, network regain: one-shot unmetered job that resumes or starts a full sweep. Scheduling failure never consumes the throttle. */
  static void kick(Context c) {
    try {
      JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE); if (js == null) return;
      for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == HealthProbePolicy.KICK_JOB_ID) return;
      android.content.SharedPreferences sp = c.getSharedPreferences("k", 0);
      if (!HealthProbePolicy.kickDue(sp.getInt(SWEEP_ACTIVE, 0) == 1, System.currentTimeMillis(), sp.getLong(SWEEP_DONE_AT, 0))) return;
      js.schedule(new JobInfo.Builder(HealthProbePolicy.KICK_JOB_ID, new ComponentName(c, ChannelHealthJob.class))
          .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setRequiresCharging(false).setPersisted(false).build());
    } catch (RuntimeException ignored) {}
  }
  private static android.net.ConnectivityManager.NetworkCallback netCb;
  /** Real network-regain trigger while the app process lives: an unmetered internet network appearing kicks a sweep. */
  static synchronized void watchNetwork(final Context c) {
    if (netCb != null || Build.VERSION.SDK_INT < 21) return;
    try {
      final Context app = c.getApplicationContext();
      ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE); if (cm == null) return;
      android.net.NetworkRequest rq = new android.net.NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED).build();
      netCb = new ConnectivityManager.NetworkCallback() { @Override public void onAvailable(Network n) { kick(app); } };
      cm.registerNetworkCallback(rq, netCb);
    } catch (RuntimeException e) { netCb = null; }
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
    PerformanceReport.note(PerformanceProcess.HEALTH_JOB);
    Context c = getApplicationContext();
    final boolean event = params.getJobId() == HealthProbePolicy.KICK_JOB_ID;
    HealthProbePolicy.Env env = snapshot(c, jobNetwork(params));
    if (!(event ? HealthProbePolicy.allowedEvent(env) : HealthProbePolicy.allowed(env))) return false;
    final Worker w; synchronized (lock) {
      if (current != null) return false; // never drop a running job's completion; the running sweep covers all channels, periodic reruns hourly
      w = new Worker(c, params, ++generation, event); current = w;
    }
    watch(w);
    try { w.start(); } catch (RuntimeException e) { synchronized (lock) { current = null; } unwatch(); return false; }
    return true;
  }
  @Override public boolean onStopJob(JobParameters params) {
    Worker w; synchronized (lock) {
      w = current;
      if (w == null || w.params.getJobId() != params.getJobId()) return false; // a refused overlapping job must not cancel the running one
      current = null;
    }
    w.cancel();
    unwatch();
    // an interrupted event sweep resumes from its saved cursor; retry when the unmetered network returns
    return params.getJobId() == HealthProbePolicy.KICK_JOB_ID && getApplicationContext().getSharedPreferences("k", 0).getInt(SWEEP_ACTIVE, 0) == 1;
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
    final boolean event;
    Worker(Context c, JobParameters p, long g, boolean ev) { ctx = c; params = p; gen = g; net = jobNetwork(p); event = ev; }
    boolean gate(HealthProbePolicy.Env e) { return event ? HealthProbePolicy.allowedEvent(e) : HealthProbePolicy.allowed(e); }
    void start() { exec.execute(new Runnable() { public void run() { work(); } }); exec.shutdown(); }
    void cancel() { cancelled = true; ChannelProbe p = active; if (p != null) p.cancel(); }
    void recheck() { if (!gate(snapshotSafe())) cancel(); }
    HealthProbePolicy.Env snapshotSafe() { try { return snapshot(ctx, net); } catch (RuntimeException e) { return null; } }

    public long nanos() { return SystemClock.elapsedRealtimeNanos(); }
    public boolean allowed() {
      if (cancelled) return false;
      synchronized (this) {
        if (lastPoll != 0 && SystemClock.elapsedRealtime() - lastPoll < 200) return lastAllowed;
      }
      boolean ok = gate(snapshotSafe());
      synchronized (this) { lastAllowed = ok; lastPoll = SystemClock.elapsedRealtime() | 1; } // value and stamp published together
      if (!ok) cancelled = true;
      return ok;
    }
    public URLConnection open(URL url) throws IOException {
      PerformanceReport.note(PerformanceProcess.HEALTH_REQUEST);
      // Fresh, uncached check before every request; fail closed.
      if (cancelled || !gate(snapshotSafe())) { cancelled = true; throw new IOException("blocked"); }
      return net != null ? net.openConnection(url) : url.openConnection();
    }

    void work() {
      try {
        LiveData.loadCache(ctx);
        List<LiveData.Channel> list; synchronized (LiveData.channels) { list = new ArrayList<LiveData.Channel>(LiveData.channels); }
        if (!event) throughput(list);
        if (!cancelled) sweep(list);
      } catch (RuntimeException ignored) {
      } finally { finish(); }
    }
    /** Existing throughput health probe, unchanged semantics: rotating small chunk, ratio evidence only. */
    void throughput(List<LiveData.Channel> list) {
      int cursor = ctx.getSharedPreferences("k", 0).getInt(CURSOR, 0);
      List<Integer> picks = HealthProbePolicy.pick(list, cursor, HealthProbePolicy.CHANNELS_PER_JOB);
      ChannelProbe.Budget budget = new ChannelProbe.Budget();
      int last = cursor;
      for (int idx : picks) {
        if (cancelled || budget.bytes >= HealthProbePolicy.JOB_BYTES - HealthProbePolicy.SEGMENT_CAP) break;
        LiveData.Channel ch = list.get(idx); last = idx + 1;
        ChannelProbe p = new ChannelProbe(this, budget); active = p;
        if (cancelled) { p.cancel(); break; }
        ChannelProbe.Result r = p.run(new PlaybackRequest(ch.url, ch)); active = null;
        if (cancelled) break;
        if (r.kind == HealthProbePolicy.OK) ChannelHealth.noteProbe(ctx, ch, r.ratio, true);
        else if (r.kind == HealthProbePolicy.FAIL) ChannelHealth.noteProbe(ctx, ch, Double.NaN, false);
      }
      if (!picks.isEmpty()) ctx.getSharedPreferences("k", 0).edit().putInt(CURSOR, last).apply();
    }
    /** Tiny on-air reachability sweep over every channel in serial chunks until the whole snapshot was considered. Gate changes stop it; the cursor persists and the next event resumes. */
    void sweep(List<LiveData.Channel> list) {
      android.content.SharedPreferences sp = ctx.getSharedPreferences("k", 0);
      int size = list.size(), idx = sp.getInt(SWEEP_ACTIVE, 0) == 1 ? sp.getInt(SWEEP_CURSOR, 0) : 0;
      if (idx < 0 || idx >= size) idx = 0;
      sp.edit().putInt(SWEEP_ACTIVE, 1).putInt(SWEEP_TOTAL, size).putInt(SWEEP_CURSOR, idx).apply();
      final long t0 = SystemClock.elapsedRealtime();
      while (idx < size && !cancelled) {
        if (SystemClock.elapsedRealtime() - t0 > HealthProbePolicy.SWEEP_JOB_MS) return; // bounded job time; finish() reschedules the rest
        ChannelProbe.Budget budget = new ChannelProbe.Budget(); // one budget per chunk of CHUNK_CHANNELS
        final int start = idx;
        int end = Math.min(size, idx + HealthProbePolicy.CHUNK_CHANNELS);
        for (; idx < end; idx++) {
          if (cancelled) return;
          LiveData.Channel ch = list.get(idx);
          if (!HealthProbePolicy.probeable(ch)) continue;
          ChannelProbe p = new ChannelProbe(this, budget, true); active = p;
          if (cancelled) { p.cancel(); return; }
          ChannelProbe.Result r = p.run(new PlaybackRequest(ch.url, ch)); active = null;
          if (cancelled) return; // a gate change: the result is not trusted and the cursor does not advance
          if (r.kind == HealthProbePolicy.ABORT) {
            // chunk byte budget used up, not a gate change: start the next chunk at this channel with a fresh budget.
            // A channel that exhausts a whole fresh budget on its own is skipped as unknown so the sweep always advances.
            if (idx == start) { idx++; sp.edit().putInt(SWEEP_CURSOR, idx).apply(); }
            break;
          }
          if (r.media) ChannelHealth.noteOnAir(ctx, ch);
          else if (r.kind == HealthProbePolicy.FAIL) ChannelHealth.noteOnAirFail(ctx, ch);
          sp.edit().putInt(SWEEP_CURSOR, idx + 1).apply(); // real progress, per channel
        }
      }
      if (!cancelled && idx >= size) sp.edit().putInt(SWEEP_ACTIVE, 0).putInt(SWEEP_CURSOR, 0).putLong(SWEEP_DONE_AT, System.currentTimeMillis()).apply();
    }
    void finish() {
      boolean mine; synchronized (lock) { mine = current == this; if (mine) current = null; }
      if (mine) {
        unwatchSafe();
        boolean more = false; try { more = ctx.getSharedPreferences("k", 0).getInt(SWEEP_ACTIVE, 0) == 1; } catch (RuntimeException ignored) {}
        try { jobFinished(params, event && more); } catch (RuntimeException ignored) {}
        // periodic job cut short: sweep stays active; the next powered periodic run or an explicit launch/Live TV/network event resumes it (no unpowered continuation)
      }
    }
    void unwatchSafe() { try { unwatch(); } catch (RuntimeException ignored) {} }
  }
}
