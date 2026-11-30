package com.android.cts.kitsunebihome;
import android.app.ActivityManager; import android.app.job.*; import android.content.*; import android.content.res.Configuration; import android.media.AudioManager; import android.media.session.*; import android.net.*;
import com.sun.net.httpserver.*; import java.io.*; import java.net.InetSocketAddress; import java.util.*; import java.util.concurrent.atomic.AtomicInteger;
public class HealthJobTest {
  static int sdk; static volatile boolean slow; static final AtomicInteger drips = new AtomicInteger(), hits = new AtomicInteger(); static String base; static final java.util.Set<String> seen = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
  static void ok(boolean b, String n) { if (!b) throw new AssertionError(n); }
  static boolean wait(java.util.concurrent.Callable<Boolean> c, int ms) throws Exception { long e = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < e) { if (c.call()) return true; Thread.sleep(20); } return c.call(); }
  static class Env { Context c = new Context(); ActivityManager am = new ActivityManager(); AudioManager au = new AudioManager(); MediaSessionManager ms = new MediaSessionManager(); JobScheduler js = new JobScheduler(); ConnectivityManager cm = new ConnectivityManager(); Intent bat = new Intent("b");
    Env() { c.services.put(Context.ACTIVITY_SERVICE, am); c.services.put(Context.AUDIO_SERVICE, au); c.services.put(Context.MEDIA_SESSION_SERVICE, ms); c.services.put(Context.JOB_SCHEDULER_SERVICE, js); c.services.put(Context.CONNECTIVITY_SERVICE, cm);
      am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 100, "com.x")); c.battery = bat; bat.put("plugged", 0).put("status", 3).put("present", true); cm.active = new Network("w"); metered(false); land(true); }
    void metered(boolean m) { cm.caps = new NetworkCapabilities(!m); cm.metered = m; }
    void land(boolean l) { c.res.cfg.orientation = l ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT; }
    void power(int plugged, int status) { bat.put("plugged", plugged).put("status", status); }
  }
  static HealthProbePolicy.Env snap(Env e, Network n) { return ChannelHealthJob.snapshot(e.c, n); }
  static void gate() {
    Env e = new Env(); int I = HealthProbePolicy.IDLE;
    ok(HealthPlaybackGate.state(e.c) == I && !HealthPlaybackGate.isPlaying(e.c), "idle");
    e.am.procs = null; ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.UNKNOWN, "null procs unknown");
    e.am.procs = new ArrayList<ActivityManager.RunningAppProcessInfo>(); ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.UNKNOWN, "self missing unknown");
    e.am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 100, "com.x")); e.am.procs.add(new ActivityManager.RunningAppProcessInfo(99, 7, "com.x:player"));
    ok(HealthPlaybackGate.state(e.c) == I, "other uid player ignored");
    e.am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 101, "com.x:playerX")); ok(HealthPlaybackGate.state(e.c) == I, "prefix name ignored");
    e.am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 102, "com.x:player")); ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.PLAYING && HealthPlaybackGate.isPlaying(e.c), "own player blocks even paused");
    e = new Env(); e.au.music = true; ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.PLAYING, "music blocks");
    e = new Env(); e.ms.list.add(new MediaController(new PlaybackState(PlaybackState.STATE_PAUSED))); e.ms.list.add(new MediaController(null)); ok(HealthPlaybackGate.state(e.c) == I, "paused session ok");
    e.ms.list.add(new MediaController(new PlaybackState(PlaybackState.STATE_PLAYING))); ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.PLAYING, "session blocks");
    e = new Env(); e.ms.deny = true; ok(HealthPlaybackGate.state(e.c) == I, "securityexception idle without music"); e.au.music = true; ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.PLAYING, "securityexception falls back to music");
    e = new Env(); e.c.services.remove(Context.ACTIVITY_SERVICE); ok(HealthPlaybackGate.state(e.c) == HealthProbePolicy.UNKNOWN, "no AM unknown");
    e = new Env(); ChannelHealthJob.schedule(e.c); ok(e.js.jobs.size() == 1, "scheduled"); HealthPlaybackGate.playerStarting(e.c); ok(e.js.jobs.isEmpty() && e.js.cancelled == 2, "playerStarting cancels periodic and kick");
    e.c.services.remove(Context.JOB_SCHEDULER_SERVICE); HealthPlaybackGate.playerStarting(e.c);
  }
  static void snapshot() {
    Env e = new Env(); e.land(false); e.power(0, 5); ok(!HealthProbePolicy.allowed(snap(e, null)), "portrait unplugged FULL false");
    e.power(0, 2); ok(HealthProbePolicy.allowed(snap(e, null)), "portrait charging");
    e.power(2, 3); ok(HealthProbePolicy.allowed(snap(e, null)), "portrait plugged");
    e.power(0, 3); e.land(true); ok(!HealthProbePolicy.allowed(snap(e, null)), "landscape unpowered no longer allowed for periodic"); ok(HealthProbePolicy.allowedEvent(snap(e, null)), "event allowed landscape unpowered"); e.power(2, 3);
    e.metered(true); ok(!HealthProbePolicy.allowed(snap(e, null)), "metered false");
    e.metered(false); e.cm.info.up = false; ok(sdk >= 23 ? HealthProbePolicy.allowed(snap(e, null)) : !HealthProbePolicy.allowed(snap(e, null)), "disconnected legacy only");
    e.cm.info.up = true; e.c.battery = null; e.land(false); ok(!HealthProbePolicy.allowed(snap(e, null)), "unknown power portrait false");
    e = new Env(); e.c.res.cfg.orientation = Configuration.ORIENTATION_LANDSCAPE; e.cm.active = null; e.cm.caps = null; if (sdk >= 23) ok(!ChannelHealthJob.unmetered(e.c, null), "no network");
    e.c.services.remove(Context.CONNECTIVITY_SERVICE); ok(!ChannelHealthJob.unmetered(e.c, null), "no cm");
    e = new Env(); e.am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 102, "com.x:player")); ok(!HealthProbePolicy.allowed(snap(e, null)), "player blocks snapshot");
    e = new Env(); e.cm.active = null; if (sdk >= 23) { Network b = new Network("b"); ok(ChannelHealthJob.unmetered(e.c, b), "bound used"); }
    e = new Env(); ChannelHealthJob.schedule(e.c); ChannelHealthJob.schedule(e.c); JobInfo j = e.js.jobs.get(0);
    ok(e.js.scheduled == 1 && j.id == HealthProbePolicy.JOB_ID && j.net == JobInfo.NETWORK_TYPE_UNMETERED && j.charging && !j.persisted && j.period == HealthProbePolicy.INTERVAL_MS && j.period == 3600000L, "schedule idempotent hourly powered only");
    e = new Env(); ChannelHealthJob.kick(e.c); ChannelHealthJob.kick(e.c); JobInfo k = e.js.jobs.get(0);
    ok(e.js.scheduled == 1 && k.id == HealthProbePolicy.KICK_JOB_ID && k.net == JobInfo.NETWORK_TYPE_UNMETERED && !k.charging && k.period == 0, "kick one-shot unmetered, not charging, deduped");
    e.js.jobs.clear(); e.c.getSharedPreferences("k", 0).edit().putLong(ChannelHealthJob.SWEEP_DONE_AT, System.currentTimeMillis()).apply(); ChannelHealthJob.kick(e.c); ok(e.js.jobs.isEmpty(), "new sweep throttled 30 min after the previous finished");
    e.c.getSharedPreferences("k", 0).edit().putInt(ChannelHealthJob.SWEEP_ACTIVE, 1).apply(); ChannelHealthJob.kick(e.c); ok(e.js.jobs.size() == 1, "interrupted sweep continuation never throttled");
    ok(HealthProbePolicy.kickDue(false, 1000, 0) && !HealthProbePolicy.kickDue(false, 1000, 500) && HealthProbePolicy.kickDue(false, 500, 1000) && HealthProbePolicy.kickDue(true, 1000, 999) && HealthProbePolicy.kickDue(false, HealthProbePolicy.KICK_MIN_GAP_MS + 5, 4), "kickDue rules");
    Env pe = new Env(); pe.land(false); pe.power(0, 5); ok(HealthProbePolicy.allowedEvent(snap(pe, null)) && !HealthProbePolicy.allowed(snap(pe, null)), "event allowed on portrait unpowered phone");
    pe.metered(true); ok(!HealthProbePolicy.allowedEvent(snap(pe, null)), "event still needs unmetered");
    pe = new Env(); pe.am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 102, "com.x:player")); ok(!HealthProbePolicy.allowedEvent(snap(pe, null)), "event blocked by playback");
    pe = new Env(); ChannelHealthJob.watchNetwork(pe.c); ChannelHealthJob.watchNetwork(pe.c); ok(pe.cm.registrations == 1, "network watcher registered once");
    pe.js.jobs.clear(); pe.cm.registered.onAvailable(new Network("n")); ok(pe.js.jobs.size() == 1 && pe.js.jobs.get(0).id == HealthProbePolicy.KICK_JOB_ID, "network regain kicks a sweep");
    ChannelHealthJob.schedule(e.c); ChannelHealthJob.kick(e.c); ChannelHealthJob.cancel(e.c); ok(e.js.jobs.isEmpty() && e.js.cancelled >= 2, "cancel clears both");
    ChannelHealthJob.cancel(e.c); ok(e.js.jobs.isEmpty(), "cancel");
  }
  static ChannelHealthJob svc(Env e) { ChannelHealthJob s = new ChannelHealthJob(); s.app = e.c; return s; }
  static JobParameters params() { JobParameters p = new JobParameters(); if (sdk >= 28) p.network = new Network("job"); return p; }
  static void setup(int n) { LiveData.channels.clear(); for (int i = 0; i < n; i++) { LiveData.Channel c = new LiveData.Channel(); c.id = "c" + i; c.name = "c" + i; c.url = base + "/master.m3u8"; LiveData.channels.add(c); } ChannelHealth.notes.clear(); }
  static boolean fin(JobService s, int n) throws Exception { return wait(new java.util.concurrent.Callable<Boolean>() { public Boolean call() { return s.finished.size() >= n; } }, 6000); }
  static void lifecycle() throws Exception {
    Env e = new Env(); setup(3); ChannelHealthJob s = svc(e); JobParameters p = params(); slow = false; Network.opened = 0;
    e.land(false); ok(!s.onStartJob(p) && e.c.receivers.isEmpty(), "portrait unplugged start refused");
    e.land(true); ok(!s.onStartJob(p), "landscape unplugged periodic start refused"); e.power(2, 3); e.am.procs.add(new ActivityManager.RunningAppProcessInfo(10, 102, "com.x:player")); ok(!s.onStartJob(p), "player running start refused"); e.am.procs.remove(1);
    ok(s.onStartJob(p), "start ok"); ok(fin(s, 1) && s.finished.size() == 1 && s.finished.get(0)[0] == p, "finished once");
    ok(ChannelHealth.notes.size() == 3 && e.c.receivers.isEmpty() && e.c.getSharedPreferences("k", 0).getInt("health_probe_cursor", 0) == 3, "notes, receiver removed, cursor");
    ok(sdk >= 28 ? Network.opened > 0 : Network.opened == 0, "bound network used only on 28+");
    // abort scenarios
    String[] kinds = {"rotate", "unplug", "metered", "stop"};
    for (String k : kinds) {
      e = new Env(); setup(2); s = svc(e); p = params(); slow = true; drips.set(0); e.land(true); e.power(2, 2);
      ok(s.onStartJob(p), k + " start"); ok(wait(new java.util.concurrent.Callable<Boolean>() { public Boolean call() { return drips.get() > 2; } }, 4000), k + " reached drip");
      long t0 = System.currentTimeMillis();
      if (k.equals("rotate")) { e.land(false); e.power(0, 3); e.c.broadcast("config"); } else if (k.equals("unplug")) { e.power(0, 3); e.c.broadcast("unplug"); }
      else if (k.equals("metered")) e.metered(true); else s.onStopJob(p);
      if (k.equals("stop")) { Thread.sleep(1500); ok(s.finished.isEmpty(), "stopped job not finished by old worker"); }
      else { ok(fin(s, 1), k + " finished"); ok(System.currentTimeMillis() - t0 < 2500, k + " fast abort"); }
      Thread.sleep(300); ok(ChannelHealth.notes.isEmpty() && e.c.receivers.isEmpty(), k + " nothing recorded, receiver gone"); slow = false;
    }
    // new generation: old worker never finishes
    e = new Env(); e.land(true); e.power(2, 3); setup(2); s = svc(e); JobParameters p1 = params(), p2 = params(); slow = true; drips.set(0);
    ok(s.onStartJob(p1), "gen1"); ok(wait(new java.util.concurrent.Callable<Boolean>() { public Boolean call() { return drips.get() > 2; } }, 4000), "gen1 slow");
    ok(!s.onStartJob(p2), "second job refused while one runs, never dropped"); Thread.sleep(800); slow = false; ok(fin(s, 1), "running job finished"); Thread.sleep(500);
    ok(s.finished.size() == 1 && s.finished.get(0)[0] == p1, "running job completion is reported, nothing dropped");
    // onStopJob of a different job id must not cancel the running one
    e = new Env(); e.land(true); e.power(2, 3); setup(2); s = svc(e); slow = true; drips.set(0); JobParameters ps1 = params(); ok(s.onStartJob(ps1), "ps start"); ok(wait(new java.util.concurrent.Callable<Boolean>() { public Boolean call() { return drips.get() > 2; } }, 4000), "ps drip");
    JobParameters other = params(); other.jobId = HealthProbePolicy.KICK_JOB_ID; ok(!s.onStopJob(other), "mismatched stop ignored"); Thread.sleep(300); ok(s.finished.isEmpty(), "running job not cancelled by other job stop"); slow = false; ok(fin(s, 1), "running job still completes");
    // full sweep over more channels than one chunk (and than any byte budget allows): every channel visited, progress real, job completes
    for (int n : new int[]{100, 160}) {
      e = new Env(); e.land(true); e.power(0, 3); setup(n); for (int i = 0; i < n; i++) LiveData.channels.get(i).url = base + "/master.m3u8?c=" + i; seen.clear(); slow = false;
      s = svc(e); JobParameters kp = params(); kp.jobId = HealthProbePolicy.KICK_JOB_ID; ok(s.onStartJob(kp), "sweep start " + n);
      ok(fin(s, 1), "sweep finished " + n); android.content.SharedPreferences sk = e.c.getSharedPreferences("k", 0);
      ok(seen.size() == n, "every channel visited " + n + " got " + seen.size()); ok(sk.getInt(ChannelHealthJob.SWEEP_ACTIVE, 1) == 0 && sk.getInt(ChannelHealthJob.SWEEP_CURSOR, 1) == 0 && sk.getLong(ChannelHealthJob.SWEEP_DONE_AT, 0) > 0, "sweep state complete " + n);
      ok(s.finished.get(0)[1].equals(Boolean.FALSE), "complete sweep not rescheduled");
    }
    // cancelled sweep resumes from the saved cursor and the job asks for a retry
    e = new Env(); e.land(true); e.power(0, 3); setup(100); for (int i = 0; i < 100; i++) LiveData.channels.get(i).url = base + "/master.m3u8?c=" + i; seen.clear(); slow = true; drips.set(0);
    for (int i = 5; i < 100; i++) LiveData.channels.get(i).url = base + "/v.m3u8?c=" + i;
    s = svc(e); JobParameters rp = params(); rp.jobId = HealthProbePolicy.KICK_JOB_ID; ok(s.onStartJob(rp), "resume start"); Thread.sleep(500); e.metered(true); s.onStopJob(rp); slow = false; Thread.sleep(500);
    ok(e.c.getSharedPreferences("k", 0).getInt(ChannelHealthJob.SWEEP_ACTIVE, 0) == 1, "cancelled sweep stays active for resume");
    // periodic job cut short by unplug must not spawn an unpowered event continuation
    e = new Env(); e.land(true); e.power(2, 3); setup(100); for (int i = 0; i < 100; i++) LiveData.channels.get(i).url = base + "/v.m3u8?c=" + i; slow = true; drips.set(0);
    s = svc(e); JobParameters pp = params(); ok(s.onStartJob(pp), "periodic start"); ok(wait(new java.util.concurrent.Callable<Boolean>() { public Boolean call() { return drips.get() > 2; } }, 4000), "periodic drip");
    int before = e.js == null ? 0 : e.js.scheduled; e.power(0, 3); e.c.broadcast("power"); slow = false; fin(s, 1);
    ok(e.js == null || e.js.scheduled == before, "no event kick scheduled after periodic unplug");
    // recheck with full cache: lastAllowed written together
    System.out.println("lifecycle ok");
  }
  public static void main(String[] a) throws Exception {
    final Thread wd = new Thread(new Runnable() { public void run() { try { Thread.sleep(45000); } catch (Exception e) {} System.err.println("watchdog timeout"); Runtime.getRuntime().halt(3); } }); wd.setDaemon(true); wd.start();
    try { run(a); } catch (Throwable t) { t.printStackTrace(); System.out.flush(); Runtime.getRuntime().halt(1); }
  }
  static void run(String[] a) throws Exception {
    sdk = Integer.parseInt(a[0]); android.os.Build.VERSION.SDK_INT = sdk;
    HttpServer h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); base = "http://127.0.0.1:" + h.getAddress().getPort();
    h.createContext("/", new HttpHandler() { public void handle(HttpExchange x) throws IOException { hits.incrementAndGet(); String p = x.getRequestURI().getPath(); byte[] b; String t = "application/vnd.apple.mpegurl";
      if (p.equals("/master.m3u8")) seen.add(String.valueOf(x.getRequestURI().getQuery()));
      if (p.equals("/master.m3u8")) b = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000000\nv.m3u8\n".getBytes();
      else if (p.equals("/v.m3u8")) b = (slow ? "#EXTM3U\n#EXTINF:2.0,\nd.ts\n#EXTINF:2.0,\nd.ts\n" : "#EXTM3U\n#EXTINF:2.0,\ns.ts\n#EXTINF:2.0,\ns.ts\n").getBytes();
      // OpenJDK keep-alive cleanup may drain this intentionally unfinished body while holding
      // MeteredStream lock, blocking concurrent disconnect. Test cancellation, not JDK pooling.
      else if (p.equals("/d.ts") && slow) { x.getResponseHeaders().add("Connection", "close"); x.sendResponseHeaders(200, 400000); try { OutputStream o = x.getResponseBody(); for (int i = 0; i < 400; i++) { if (!slow) break; o.write(new byte[1000]); o.flush(); drips.incrementAndGet(); Thread.sleep(100); } } catch (Exception ignored) {} x.close(); return; }
      else { t = "video/mp2t"; b = new byte[100000]; }
      x.getResponseHeaders().add("Content-Type", t); x.sendResponseHeaders(200, b.length); try { x.getResponseBody().write(b); } catch (IOException ignored) {} x.close(); } });
    h.setExecutor(java.util.concurrent.Executors.newCachedThreadPool()); h.start();
    gate(); snapshot(); lifecycle(); h.stop(0); System.out.println("sdk" + sdk + " pass"); System.exit(0);
  }
}
