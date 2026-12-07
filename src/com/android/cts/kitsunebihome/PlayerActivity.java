package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import org.videolan.libvlc.*;
import org.videolan.libvlc.interfaces.*;
import java.util.*;

/** A single VLC output owner, with a surface-ready gate before every initial tune. */
public class PlayerActivity extends Activity implements IVLCVout.Callback, IVLCVout.OnNewVideoLayoutListener {
  static final String TAG = "KitsunebiPlayer";
  static PlayerActivity current;
  /** Works from any process. Kills only the exact :player process. */
  static void stopCurrent(android.content.Context c) { PlayerKill.killRemote(c); }
  static void stopCurrent() { PlayerActivity p = current; if (p != null) p.hardExit(); }
  final Handler h = new Handler(Looper.getMainLooper());
  volatile LibVLC vlc; volatile MediaPlayer mp; ParcelFileDescriptor pfd;
  final PlayerWorker nativeWorker = new PlayerWorker("player-vlc");
  final PlayerWorker channelWorker = new PlayerWorker("player-channel");
  PlayerSnapshot nativeState = new PlayerSnapshot();
  boolean snapshotQueued, restartTimedOut, retryWhenIdle, initializing, surfacesAvailable;
  long pendingSeek = -1;
  Boolean pendingPlaying;
  int snapshotGeneration;
  boolean currentTune(int token) { return token == generation && active && !destroyed && !netDown; }
  void nativeCommand(final String key, final Runnable command) {
    final int token = generation;
    nativeWorker.submit(key, new Runnable() { public void run() {
      if (token == generation && !destroyed) command.run();
    }});
  }
  void requestSnapshot() {
    if (snapshotQueued || mp == null || destroyed || pendingTune || netDown) return;
    snapshotQueued = true; final int token = generation; snapshotGeneration = token;
    final MediaPlayer player = mp;
    if (!nativeWorker.submit("snapshot", new Runnable() { public void run() {
      final PlayerSnapshot result = token == generation ? PlayerSnapshot.read(player) : null;
      h.post(new Runnable() { public void run() {
        applySnapshot(token, result);
      }});
    }})) snapshotQueued = false;
  }
  void applySnapshot(int token, PlayerSnapshot result) {
    if (snapshotGeneration == token) snapshotQueued = false;
    if (!currentTune(token) || result == null || pendingTune) return;
    PlayerSnapshot before = nativeState; nativeState = result;
    if (live && holdActive && hold != null && !userPaused && !netDown && !error)
      hold.sample(result.statsAt, result.read);
    if (pendingPlaying != null && pendingPlaying.booleanValue() == result.playing) pendingPlaying = null;
    if (pendingSeek >= 0 && Math.abs(result.time - pendingSeek) < 1000) pendingSeek = -1;
    if (result.displayed || (result.time > before.time && before.time > 0)) playbackProgress();
    inspectAudioTrack(); captions.apply(); refreshMenu();
  }
  final Runnable restartWatchdog = new Runnable() { public void run() {
    if (!active || destroyed || !live || restartTimedOut) return;
    restartTimedOut = true; retryWhenIdle = false; generation++; retrying = false;
    snapshotQueued = false; nativeWorker.clear();
    if (netMonitor != null) netMonitor.playbackTimedOut();
  }};
  void playbackProgress() { h.removeCallbacks(restartWatchdog); }
  final Runnable retryIdle = new Runnable() { public void run() {
    if (!restartTimedOut || !retryWhenIdle || destroyed || !active) return;
    if (nativeWorker.busy()) h.postDelayed(this, 250);
    else retryNetwork();
  }};
  void retryNetwork() {
    if (restartTimedOut && nativeWorker.busy()) {
      retryWhenIdle = true; h.removeCallbacks(retryIdle); h.postDelayed(retryIdle, 250); return;
    }
    restartTimedOut = false; retryWhenIdle = false; h.removeCallbacks(retryIdle);
    if (netMonitor != null) netMonitor.retry();
  }
  void stopWorkers() {
    generation++; launchGeneration++; active = false; destroyed = true;
    if (playlistThread != null) playlistThread.interrupt();
    h.removeCallbacks(restartWatchdog); h.removeCallbacks(retryIdle); nativeWorker.close(); channelWorker.close();
    if (nowPlaying != null) nowPlaying.close();
  }
  FrameLayout root; SurfaceView video; PlayerSurfaces surfaces; PlayerBanner banner;
  PlayerNowPlaying nowPlaying;
  MusicChannel musicChannel; boolean music;
  String trackTitle="", trackArtist="", trackAlbum="", trackArt="";
  PlayerTransport transport;
  LiveClock cornerClock;
  FrameLayout top; boolean ccKeyHeld; CaptionController captions; PlayerMenu menu; View blackout; boolean blank, touchSwallow;
  final RemoteLearning.KeyTail blankTail = new RemoteLearning.KeyTail();
  int sessionStalls, menuMode; long sigBytes = -1, sigMs; double sigBps = -1;
  String[] uris, titles, subs, numbers; LiveData.Channel[] channels;
  int index, previous = -1, initialOrientation; volatile int generation;
  final FormatLogGate formatLogs = new FormatLogGate();
  boolean live; volatile boolean active, destroyed; boolean ready, pendingTune = true, software, userPaused, fixedTV, retrying, error;
  int videoWidth, videoHeight; double videoRatio;
  LiveBufferPolicy liveBuffer;
  LiveBufferStore bufStore; TuneInHold hold;
  boolean holdActive; long tuneStart, lastSave; long playBytes0 = -1, playTime0;
  LiveNetworkMonitor netMonitor; NetworkLossOverlay netOverlay; boolean netDown;
  static final long TUNE_DEADLINE_MS = 15000;
  int tuneInitialCache = 3000; View cover;
  static final int BUILDUP_GOAL_MS = 30000;
  /** Native cache target frozen at tune start; actual native queue occupancy is unknown. */
  int initialCache() { return tuneInitialCache; }
  long viewAcc, lastViewTick;
  void flushView() {
    long ms = viewAcc; viewAcc = 0; lastViewTick = 0;
    if (live && ms > 0 && channels != null && index >= 0 && index < channels.length) ChannelHealth.noteViewing(this, channels[index], ms);
  }
  /** Counts real viewing only: frame shown, playing, not user paused (hold/offline return earlier). */
  void viewTick(long now) {
    if (nativeState.playing && !userPaused) { if (lastViewTick > 0) viewAcc += Math.min(1000, Math.max(0, now - lastViewTick)); lastViewTick = now; }
    else lastViewTick = 0;
    if (viewAcc >= 30000) flushView();
  }
  void showCover(boolean on) { if (cover != null) cover.setVisibility(on ? View.VISIBLE : View.GONE); }
  void resetBufferState() {
    long now = SystemClock.elapsedRealtime();
    tuneStart = now; tuneInitialCache = Math.min((int) TUNE_DEADLINE_MS, liveBuffer.cacheMs); holdActive = false; hold = null; nativePct = 0; playingSeen = voutSeen = moving = evidence = bufferingSeen = nonzeroSeen = announced = false; t0 = -1; p0 = -1f; playBytes0 = -1; lastSave = now;
  }
  /** Sample VLC byte counters, or -1 when unavailable. Widened unsigned. */
  long readStat(boolean demux) {
    return demux ? nativeState.demux : nativeState.read;
  }
  double streamBps() {
    LiveBufferStore.Entry e = bufStore == null || channels == null || index < 0 || index >= channels.length || channels[index] == null ? null : bufStore.channel(channels[index].slot, channels[index].id, channels[index].tvgId);
    return e == null ? 0 : e.streamBps;
  }
  /** Every live tune starts held under a black cover; sampling begins at tune start. */
  void startHold() {
    LiveBufferStore.Entry server = bufStore == null || channels == null ? null : bufStore.server(channels[index].url);
    hold = new TuneInHold(tuneStart, liveBuffer.cacheMs, streamBps(), server == null ? 0 : server.speedBps);
    holdActive = true; showCover(true);
  }
  /** Startup hold never pauses VLC (pausing halts the adaptive fetch). Audio is muted behind the cover instead. */
  volatile int savedVolume = -1; volatile boolean volMuted; int nativePct;
  void muteForHold() {
    nativeCommand("volume", new Runnable() { public void run() { muteNative(); }});
  }
  void muteNative() {
    restoreNativeVolume();
    try { int v = mp.getVolume(); savedVolume = v > 0 ? v : -1; mp.setVolume(0); volMuted = true; }
    catch (RuntimeException e) { savedVolume = -1; volMuted = false; }
  }
  void restoreNativeVolume() {
    if (!volMuted) return;
    volMuted = false;
    try { if (mp != null && savedVolume > 0) mp.setVolume(savedVolume); } catch (RuntimeException ignored) { }
  }
  /** Restores exactly the volume captured before muting; never forces a value if capture failed. */
  void restoreVolume() {
    nativeCommand("volume", new Runnable() { public void run() { restoreNativeVolume(); }});
  }
  boolean playingSeen, voutSeen, moving, evidence, bufferingSeen, nonzeroSeen, announced; long t0 = -1; float p0 = -1f;
  /** Hardware-safe progress proof: Vout event, or Playing plus media time advancing, or a decoder frame. Never needs Buffering 100 or stats. */
  boolean progressEvidence() { return voutSeen || movingProof(); }
  /** Proof frames actually move: decoder frame, Playing plus time advancing, or position advancing. Vout alone is NOT proof. */
  boolean movingProof() {
    if (moving) return true;
    boolean ok = rawDisplayed();
    if (!ok && playingSeen && mp != null) {
      try { long t = nativeState.time; if (t > 0) { if (t0 < 0) t0 = t; else if (t - t0 >= 400) ok = true; } } catch (RuntimeException e) { }
    }
    if (!ok && mp != null) {
      try { float q = nativeState.position; if (q >= 0f && q <= 1f) { if (p0 < 0f) p0 = q; else if (q - p0 > 0.0005f) ok = true; } } catch (RuntimeException e) { }
    }
    if (ok) moving = true;
    return ok;
  }
  /** Hold-phase percent source: real native percent once any nonzero Buffering arrived, else a bounded time estimate (never 100). Presented through AcquisitionProgress. */
  int holdPercent(long now) {
    if (nonzeroSeen) return Math.min(95, nativePct * 95 / 100);
    long target = hold == null ? TUNE_DEADLINE_MS : Math.max(1, Math.min(TUNE_DEADLINE_MS, hold.desiredHoldMs(now)));
    long est = hold == null ? -1 : hold.estimatedBufferMs();
    long basis = est > 0 && hold.streamBps > 0 ? est * 95 / Math.max(1, hold.targetMs) : (now - tuneStart) * 95 / target;
    return (int) Math.max(0, Math.min(95, basis));
  }
  /** Raw decoder statistic only. Never changes playback flags; checkFrame owns hasDisplayedFrame. */
  boolean rawDisplayed() {
    return nativeState.displayed;
  }
  String holdDiag() {
    return "Initial cache " + tuneInitialCache + " ms, next tune " + (liveBuffer == null ? 0 : liveBuffer.cacheMs) + " ms, native buffering " + nativePct + "%"
        + (holdActive ? ", muted hold" : "") + ".";
  }
  void endHold(long now) {
    if (!holdActive) return;
    holdActive = false; restoreVolume(); showCover(false);
    if (hold != null && hold.throughput(now) > 0 && channels != null) bufStore.saveServer(channels[index].url, hold.throughput(now));
  }
  /** One-second live buffer tick. */
  void bufferTick() {
    if (!live || mp == null || destroyed || pendingTune || error || netDown || userPaused) return;
    long now = SystemClock.elapsedRealtime();
    if (holdActive) {
      long el = now - tuneStart;
      if (progressEvidence() || hold.release(now) || el >= Math.min(TUNE_DEADLINE_MS, hold.desiredHoldMs(now))) endHold(now);
      else {
        int pct = acq.update(now, holdPercent(now), false);
        setStatus(PlayerRetry.bufferingText(true, pct, liveBuffer == null ? 0 : liveBuffer.cacheMs, software), false);
        return;
      }
    }
    checkFrame();
    if (!hasDisplayedFrame) {
      int pct = acq.update(now, holdPercent(now), false);
      setStatus(PlayerRetry.bufferingText(true, pct, liveBuffer == null ? 0 : liveBuffer.cacheMs, software), false);
      if (now - tuneStart >= TUNE_DEADLINE_MS) { restoreVolume(); showCover(false); }
      return;
    }
    restoreVolume(); showCover(false);
    announceLiveStart(now);
    viewTick(now);
    long bytes = readStat(true);
    if (playBytes0 < 0 && bytes >= 0) { playBytes0 = bytes; playTime0 = nativeState.time; }
    if (now - lastSave >= 30000 && playBytes0 >= 0 && bytes > playBytes0 && nativeState.time - playTime0 > 10000) {
      lastSave = now;
      bufStore.saveChannel(channels[index].slot, channels[index].id, channels[index].tvgId, liveBuffer.bumped ? liveBuffer.cacheMs : 0,
          (bytes - playBytes0) * 1000.0 / (nativeState.time - playTime0));
    }
  }
  /** Shared acquisition/start signal, never native Playing, Vout or buffer percentage alone. */
  void announceLiveStart(long now) {
    if (announced || error || destroyed || pendingTune || netDown || holdActive || userPaused || !hasDisplayedFrame) return;
    announced = true; acq.update(now, 95, true);
    setStatus("Playing" + (software ? " (software decoder)" : ""), false);
    h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck); h.postDelayed(frameCheck, 12000);
    countdownStarted = true;
    bannerTiming.movingFrames(SystemClock.uptimeMillis());
    if (live && channels != null && index >= 0 && index < channels.length && channels[index] != null) ChannelHealth.noteOnAir(this, channels[index]); // real displayed frames: on air
    scheduleLiveBannerHide();
  }
  final PlayerBannerTiming bannerTiming = new PlayerBannerTiming();
  void resetBannerTiming() { h.removeCallbacks(hide); bannerTiming.reset(); announced = false; countdownStarted = false; }
  void scheduleLiveBannerHide() {
    h.removeCallbacks(hide);
    long delay = bannerTiming.remaining(SystemClock.uptimeMillis());
    if (!error && !destroyed && delay >= 0) h.postDelayed(hide, delay);
  }
  final AcquisitionProgress acq = new AcquisitionProgress();
  StreamFormat streamFormat = new StreamFormat();
  String digits = "", playbackStatus = "Tuning...", playlistWarning = "", lastFailure = "", diagnosticText = "";
  boolean hasDisplayedFrame, countdownStarted;
  final LiveFailurePolicy failures = new LiveFailurePolicy();
  String terminalReason = "";
  long backAt;
  long formatPopupUntil;
  final Runnable hideFormat = new Runnable() { public void run() {
    if (banner != null) banner.floatingFormat.setVisibility(View.GONE);
    formatPopupUntil = 0;
  }};
  final Runnable hide = new Runnable() { public void run() {
    if (banner == null || error || destroyed) return;
    if (live) {
      long delay = bannerTiming.remaining(SystemClock.uptimeMillis());
      if (delay < 0) return;
      if (delay > 0) { h.postDelayed(this, delay); return; }
      banner.view.setVisibility(View.GONE); syncFormatPopup(); return;
    }
    checkFrame();
    if (holdActive || netDown) { if (active) h.postDelayed(this, 500); return; }
    int action = PlayerRetry.bannerAction(error, live, hasDisplayedFrame, pendingTune, playbackStatus, countdownStarted);
    if (action == PlayerRetry.BANNER_HOLD) { if (active) h.postDelayed(this, 500); return; }
    if (action == PlayerRetry.BANNER_START_COUNTDOWN) { countdownStarted = true; h.postDelayed(this, 4000); return; }
    if (transport != null) transport.hide();
    banner.view.setVisibility(View.GONE);
    syncFormatPopup();
  }};
  void checkFrame() {
    if (holdActive || netDown || hasDisplayedFrame || mp == null || destroyed || pendingTune) return;
    if (rawDisplayed() || movingProof()) { hasDisplayedFrame = true; failures.played(); playbackProgress(); }
  }
  /** All live end/failure routing goes through LiveFailurePolicy. */
  void liveEvent(int event, String reason) {
    checkFrame();
    if (netDown) return;
    int action = failures.decide(event, live, pendingTune, error, userPaused);
    Log.w(TAG, "Live event " + event + " reason=" + reason + " action=" + action);
    if (action == LiveFailurePolicy.IGNORE) return;
    terminalReason = reason;
    h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck);
    if (action == LiveFailurePolicy.AUTO_RETUNE) { autoRetune(); return; }
    if(action==LiveFailurePolicy.SHOW_CARD)LauncherProbe.vlcEvent("Live end failure card shown");
    setStatus(action == LiveFailurePolicy.SHOW_CARD ? (event == LiveFailurePolicy.END_REACHED ? PlayerRetry.END_REACHED_MESSAGE : PlayerRetry.CARD_MESSAGE) : LiveFailurePolicy.ACQUIRE_ERROR, true);
    showInfo();
  }
  void terminalFailure(String reason) {
    if (live) { liveEvent(LiveFailurePolicy.ERROR_OR_STALL, reason); return; }
    terminalReason = reason; Log.e(TAG, "Terminal failure. " + reason);
    h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck);
    setStatus("Error: " + reason, true); showInfo();
  }
  void onNetwork(NetworkLossPolicy.Action a) {
    if (destroyed || netOverlay == null) return;
    boolean wasDown = netDown; netDown = a.state != NetworkLossPolicy.ONLINE;
    netOverlay.render(a);
    if (netDown && !wasDown) {
      resetBannerTiming(); generation++; snapshotQueued = false; nativeWorker.clearExcept("init"); h.removeCallbacks(restartWatchdog); h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck);
      holdActive = false; hold = null; showCover(true);
      try { if (mp != null) nativeCommand("transport", new Runnable() { public void run() { mp.pause(); }}); } catch (RuntimeException e) { }
    }
    if (a.retune && active) { resetBannerTiming(); failures.reset(); liveBuffer.restarting(); pendingTune = true; hasDisplayedFrame = false; countdownStarted = false; acq.reset(SystemClock.elapsedRealtime(), SystemClock.elapsedRealtime()); startMedia(); }
  }
  void autoRetune() {
    if (destroyed || !active) return;
    LauncherProbe.vlcEvent("Silent retune requested");
    resetBannerTiming();
    software = false; pendingTune = true; hasDisplayedFrame = false; countdownStarted = false;
    acq.reset(SystemClock.elapsedRealtime(), SystemClock.elapsedRealtime());
    setStatus(PlayerRetry.bufferingText(true, 0, 0, false), false); showInfo();
    final int token = generation;
    h.post(new Runnable() { public void run() { if (active && !destroyed && token == generation && pendingTune) startMedia(); }});
  }
  final Runnable commitDigits = new Runnable() { public void run() {
    String entered = digits; digits = "";
    int found = PlaybackRequest.findNumber(numbers, entered);
    if (found >= 0 && navHidden(found)) found = -1; // Hide Off-Air: confirmed OFF channels are not reachable by digits
    if (found >= 0) tune(found); else { setStatus("No channel " + entered, false); showManualInfo(); }
  }};
  final Runnable leave = new Runnable() { public void run() { backAt = 0; finish(); }};
  final Runnable tick = new Runnable() { public void run() {
    if (!playlistReady || !active || destroyed) return;
    if (banner.view.getVisibility() == View.VISIBLE) updateBanner(); else updateFormatBadge();
    requestSnapshot();
    bufferTick();
    if (music) refreshTrack();
    publishNowPlaying();
    if (transport != null && transport.view.getVisibility() == View.VISIBLE) transport.refresh();
    h.postDelayed(this, 1000);
  }};
  static final long FORMAT_POLL_MS = 5000;
  final Runnable formatPoll = new Runnable() { public void run() {
    if (!active || destroyed) return;
    requestSnapshot();
    if (captions != null && mp != null && !pendingTune) { captions.apply(); refreshMenu(); }
    if (mp != null && !pendingTune && !userPaused && !error && nativeState.playing) {
      inspectVideoTrack(); inspectAudioTrack();
    }
    h.postDelayed(this, FORMAT_POLL_MS);
  }};
  final Runnable watchdog = new Runnable() { public void run() {
    if (netDown || holdActive || !active || destroyed || pendingTune || userPaused || error) return;
    if (!nativeState.playing) fail("Stream did not start within 30 seconds");
  }};
  final Runnable frameCheck = new Runnable() { public void run() {
    if (netDown || holdActive || !active || destroyed || pendingTune || userPaused || error) return;
    if (nativeState.hasVideo && !nativeState.displayed) fallback("Video decoder produced no displayed frames");
  }};

  @Override protected void onCreate(Bundle state) {
    super.onCreate(state); Accent.refresh(this); current = this; HealthPlaybackGate.playerStarting(this); initialOrientation = getRequestedOrientation();
    fixedTV = DevicePresentation.television(this);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    // Bounded legacy inputs are accepted for old integrations/tests, never emitted by this app.
    // Snapshot, TV deep-link and external URI paths load exclusively on the channel worker.
    if (!getIntent().hasExtra(PlayerPlaylist.REF) && getIntent().hasExtra("uris")) {
      try { installPlaylist(legacyInput(getIntent()),state); }
      catch (java.io.IOException | RuntimeException e) { launchError(e.getMessage()); }
    } else beginPlaylist(state);
  }
  @Override protected void onNewIntent(android.content.Intent intent) {
    super.onNewIntent(intent);
    generation++;launchGeneration++;previous=-1;pendingTune=true;ready=false;error=false;
    if(playlistThread!=null)playlistThread.interrupt();
    snapshotQueued=false;restartTimedOut=false;retryWhenIdle=false;
    h.removeCallbacks(restartWatchdog);h.removeCallbacks(retryIdle);h.removeCallbacks(watchdog);h.removeCallbacks(frameCheck);
    unregisterControl();resetBannerTiming();h.removeCallbacks(tick);h.removeCallbacks(formatPoll);
    h.removeCallbacks(commitDigits);digits="";h.removeCallbacks(leave);backAt=0;
    if (netMonitor!=null)netMonitor.dispose();
    nativeWorker.clearExcept("init");
    if(mp!=null)nativeCommand("handoff-stop",()->{if(mp!=null)mp.stop();});
    setIntent(intent);
    if(!intent.hasExtra(PlayerPlaylist.REF) && intent.hasExtra("uris")){
      playlistReady=false;try{installPlaylist(legacyInput(intent),null);}catch(java.io.IOException|RuntimeException e){launchError(e.getMessage());}
    }else beginPlaylist(null);
  }
  int launchGeneration;
  boolean playlistReady;
  Thread playlistThread;
  PlayerPlaylist.Data legacyInput(android.content.Intent intent) throws java.io.IOException {
    String[] urls=intent.getStringArrayExtra("uris"), names=intent.getStringArrayExtra("titles"),
      descriptions=intent.getStringArrayExtra("subs"), ids=intent.getStringArrayExtra("channel_ids");
    if(urls==null || urls.length==0 || urls.length>16)throw new java.io.IOException("Legacy playlist too large. Open it from the guide or library again.");
    int bytes=0;
    for(String[] values:new String[][]{urls,names,descriptions,ids})if(values!=null) {
      if(values.length>16)throw new java.io.IOException("Legacy playlist too large");
      for(String value:values) if(value!=null){bytes+=value.length()*2;if(bytes>16384)throw new java.io.IOException("Legacy playlist too large");}
    }
    boolean isLive=intent.getBooleanExtra("live",false);
    PlayerPlaylist.Item[] items=new PlayerPlaylist.Item[urls.length];
    for(int i=0;i<urls.length;i++){
      LiveData.Channel source=null;
      if(isLive) synchronized(LiveData.channels) {
        for(LiveData.Channel ch:LiveData.channels)if(ch.url.equals(urls[i]) && (ids==null || i>=ids.length || PlayerPlaylist.nn(ch.id).equals(ids[i]))) {source=ch;break;}
      }
      if(source==null){source=new LiveData.Channel();source.id=ids!=null&&i<ids.length?ids[i]:"";source.url=urls[i];source.name=names!=null&&i<names.length?names[i]:"";}
      items[i]=new PlayerPlaylist.Item(source,descriptions!=null&&i<descriptions.length?descriptions[i]:"");
    }
    return new PlayerPlaylist.Data(items,Math.max(0,Math.min(intent.getIntExtra("index",0),items.length-1)),isLive,intent.getBooleanExtra("music",false));
  }
  void beginPlaylist(final Bundle state) {
    final int token=++launchGeneration;
    final android.content.Intent launch=new android.content.Intent(getIntent());
    playlistReady=false;
    LinearLayout waiting=launchPanel("Loading playlist...");
    setContentView(waiting);
    playlistThread=new Thread(() -> {
      try {
        PlayerPlaylist.Data data=readPlaylist(launch);
        h.post(() -> {if(!destroyed && token==launchGeneration)installPlaylist(data,state);});
      } catch(java.io.IOException | RuntimeException e) {
        final String message=e.getMessage();
        h.post(() -> {if(!destroyed && token==launchGeneration)launchError(message);});
      }
    },"player-playlist-read");
    playlistThread.setDaemon(true);playlistThread.start();
  }
  PlayerPlaylist.Data readPlaylist(android.content.Intent intent) throws java.io.IOException {
    if(intent.hasExtra(PlayerPlaylist.REF)){
      PlayerPlaylist.Data snapshot=PlayerPlaylist.read(this,intent);
      if(snapshot.live)LiveData.loadCache(this); // EPG only. Never re-resolve snapshot channels/ordering by ID.
      return snapshot;
    }
    Uri data=intent.getData();
    if(data==null || data.toString().length()>PlayerPlaylist.MAX_STRING)throw new java.io.IOException("No valid playlist or media URI");
    if("kitsunebi".equals(data.getScheme())) {
      if(!"live".equals(data.getHost()))throw new java.io.IOException("Invalid TV channel link");
      LiveData.loadCache(this);
      LiveData.Channel ch=LiveData.byId(data.getLastPathSegment());
      if(ch==null)throw new java.io.IOException("This TV channel is no longer in the guide");
      return new PlayerPlaylist.Data(new PlayerPlaylist.Item[]{new PlayerPlaylist.Item(ch,LiveData.nowNextText(this,ch.id))},0,true,false);
    }
    return PlayerPlaylist.media(Collections.singletonList(data.toString()),Collections.singletonList(data.getLastPathSegment()),0,false);
  }
  LinearLayout launchPanel(String message) {
    LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(0xff000000);
    panel.setGravity(Gravity.CENTER);int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
    TextView text=new TextView(this);text.setTextColor(0xffffffff);text.setTextSize(18);text.setText(message);panel.addView(text);
    return panel;
  }
  void launchError(String message) {
    LinearLayout panel=launchPanel("Cannot load playback. " + (message==null?"The playlist is unavailable.":message));
    Button retry=new Button(this);retry.setText("Retry");retry.setOnClickListener(v->beginPlaylist(null));panel.addView(retry);
    try {
      final PlayerPlaylist.Data selected=PlayerPlaylist.selectedOnly(getIntent());
      Button fallback=new Button(this);fallback.setText("Play selected item only");
      fallback.setOnClickListener(v->installPlaylist(selected,null));panel.addView(fallback);
    }catch(java.io.IOException | RuntimeException ignored){}
    Button back=new Button(this);back.setText("Back");back.setOnClickListener(v->hardExit());panel.addView(back);
    setContentView(panel);retry.requestFocus();
  }
  void installPlaylist(PlayerPlaylist.Data data, Bundle state) {
    boolean reuse=root!=null;
    if(reuse){
      closeMenu();resetBannerTiming();
      if(cornerClock!=null){cornerClock.detach();cornerClock=null;}
      if(netMonitor!=null){netMonitor.dispose();netMonitor=null;}
      if(netOverlay!=null){root.removeView(netOverlay.getView());netOverlay=null;}
      if(cover!=null){root.removeView(cover);cover=null;}
      if(musicChannel!=null){musicChannel.close();root.removeView(musicChannel.view);musicChannel=null;}
      if(transport!=null){transport.detach(root);transport=null;}
      if(banner!=null)banner.removeFrom(root);
    }
    live=data.live;music=data.music;index=data.index;
    int n=data.items.length;uris=new String[n];titles=new String[n];subs=new String[n];numbers=new String[n];channels=new LiveData.Channel[n];
    for(int i=0;i<n;i++){
      PlayerPlaylist.Item it=data.items[i];LiveData.Channel ch=it.channel;
      uris[i]=ch.url;titles[i]=ch.name;subs[i]=it.subtitle;channels[i]=live?ch:null;
      numbers[i]=live&&!PlayerPlaylist.nn(ch.number).isEmpty()?ch.number:Integer.toString(i+1);
    }
    if(state!=null){
      index=Math.max(0,Math.min(state.getInt("channel_index",index),n-1));
      previous=state.getInt("previous_index",-1);if(previous<0||previous>=n)previous=-1;
    }
    playlistReady=true;
    liveBuffer = LivePlaybackSettings.policy(this, 0); bufStore = new LiveBufferStore(this);
    if(!reuse){
      root = new FrameLayout(this); root.setBackgroundColor(0xff000000); root.setFitsSystemWindows(true);
      PlayerSurfaces.noHighlight(root); surfaces = new PlayerSurfaces(this); surfaces.addTo(root); video = surfaces.video;
    }
    if (live) { cover = new View(this); cover.setBackgroundColor(0xff000000); cover.setVisibility(View.GONE); root.addView(cover, new FrameLayout.LayoutParams(-1, -1)); PlayerSurfaces.noHighlight(cover); }
    if (live) cornerClock = new LiveClock(this, root);
    if (live) {
      netOverlay = new NetworkLossOverlay(this); PlayerSurfaces.noHighlight(netOverlay.getView()); root.addView(netOverlay.getView(), new FrameLayout.LayoutParams(-1, -1));
      netOverlay.setOnRetry(new Runnable() { public void run() { if (netMonitor != null) retryNetwork(); }});
      netMonitor = new LiveNetworkMonitor(this, h, new LiveNetworkMonitor.Listener() { public void onState(NetworkLossPolicy.Action a) { onNetwork(a); } });
    }
    if(nowPlaying==null)nowPlaying = new PlayerNowPlaying(this);
    if (music) musicChannel = new MusicChannel(this, root);
    if (!live) createTransport();
    captions = new CaptionController(CaptionSettings.store(this));
    captions.attach(capsPort());
    banner = new PlayerBanner(this, root); wireBannerButtons(); root.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { if (live) showManualInfo(); else toggle(); }
    });
    root.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { showDiagnostics(); return true; }});
    // Touch taps stay clickable, but the root must never take key focus: a focused clickable view consumes
    // DPAD_CENTER/ENTER/NUMPAD_ENTER (View confirm keys) before onKeyDown, so remote OK never reached PlayerOk routing.
    root.setFocusable(false); root.setFocusableInTouchMode(false);
    root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
      public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { resizeVideo(); }
    });
    if(!reuse){top = new FrameLayout(this); PlayerSurfaces.noHighlight(top); top.addView(root, new FrameLayout.LayoutParams(-1, -1));}
    setContentView(top);showInfo();
    if (!reuse && Build.VERSION.SDK_INT >= 33) BackCallback.register(this);
    if(active){registerControl();if(netMonitor!=null)netMonitor.start();if(cornerClock!=null)cornerClock.start();}
    if(mp==null)initVlc();else{attachOutput();h.post(tick);}
    if(active){h.removeCallbacks(formatPoll);h.postDelayed(formatPoll,FORMAT_POLL_MS);}
  }
  AudioNormalization.Session normalizationSession;
  volatile String pcmNote = "";
  /** Normalization needs PCM: passthrough AC3/EAC3 would bypass the compressor. Best effort, never assumed. */
  void forcePcm() { forcePcm(mp); }
  void forcePcm(MediaPlayer player) {
    pcmNote = "";
    if (!normalizationSession.enabled) return;
    try { if (!player.setAudioDigitalOutputEnabled(false)) pcmNote = "PCM output not confirmed; loudness leveling may be bypassed by passthrough."; }
    catch (RuntimeException e) { pcmNote = "PCM output could not be forced (" + e.getClass().getSimpleName() + "); loudness leveling may be bypassed by passthrough."; }
  }
  /** One native snapshot per call; ids and names always come from the same array. */
  CaptionController.Port capsPort() {
    return new CaptionController.Port() {
      public CaptionController.Track[] tracks() { return nativeState.captions.clone(); }
      public int current() { return nativeState.spu; }
      public boolean select(final int id) {
        if (mp == null || destroyed || pendingTune) return false;
        nativeCommand("captions", new Runnable() { public void run() { mp.setSpuTrack(id); }});
        return true;
      }
    };
  }
  /** Android caption style to libVLC freetype options. Only values the user set; applies from the next player start. */
  void addCaptionStyle(ArrayList<String> options) {
    try {
      android.view.accessibility.CaptioningManager cm = (android.view.accessibility.CaptioningManager) getSystemService(CAPTIONING_SERVICE);
      if (cm == null) return;
      android.view.accessibility.CaptioningManager.CaptionStyle st = cm.getUserStyle();
      options.addAll(CaptionStyleMap.options(cm.getFontScale(), st.hasForegroundColor(), st.foregroundColor,
          st.hasBackgroundColor(), st.backgroundColor, st.hasEdgeType(), st.edgeType, st.hasEdgeColor(), st.edgeColor));
    } catch (RuntimeException e) { Log.w(TAG, "Caption style unavailable"); }
  }
  void initVlc() {
    if (initializing || destroyed) return;
    try {
      ArrayList<String> options = new ArrayList<String>();
      options.add("--network-caching=" + (live ? liveBuffer.cacheMs : 1500)); options.add("--audio-time-stretch");
      if (normalizationSession == null) normalizationSession = AudioNormalization.create(this);
      normalizationSession.addOptions(options);
      addCaptionStyle(options);
      initializing = true;
      nativeWorker.submit("init", new Runnable() { public void run() {
        try {
          final MediaPlayer created = createNativePlayer(options);
          h.post(new Runnable() { public void run() {
            initializing = false;
            if (destroyed) return;
            registerPlayerCallback(created); mp = created;
            if (active) { attachOutput(); h.removeCallbacks(tick); h.post(tick); }
          }});
        } catch (final RuntimeException | LinkageError ex) {
          h.post(new Runnable() { public void run() {
            initializing = false;
            if (!destroyed) setStatus("Error: VLC initialization failed (" + ex.getClass().getSimpleName() + "). Press Play to retry.", true);
          }});
        }
      }});
    } catch (RuntimeException | LinkageError ex) { setStatus("Error: VLC initialization failed (" + ex.getClass().getSimpleName() + "). Press Play to retry.", true); }
  }
  MediaPlayer createNativePlayer(ArrayList<String> options) {
    vlc = new LibVLC(getApplicationContext(), options); vlc.setUserAgent("KitsunebiHome", "KitsunebiHome/0.2");
    PlayerLog.attach(vlc.getInstance());
    MediaPlayer created = new MediaPlayer(vlc);
    created.setRate(1f); // Explicit normal speed once per new native player.
    forcePcm(created);
    return created;
  }
  void registerPlayerCallback(MediaPlayer created) { created.getVLCVout().addCallback(PlayerActivity.this); }

  private android.content.BroadcastReceiver controlReceiver;
  private void registerControl() {
    if (controlReceiver != null || destroyed) return;
    controlReceiver = new android.content.BroadcastReceiver() {
      @Override public void onReceive(android.content.Context c, android.content.Intent i) {
        if (current != PlayerActivity.this || !active || destroyed) return;
        RemoteControl.handle(i, new RemoteControl.Target() {
          public boolean live() { return live; }
          public boolean blank() { return blank; }
          public void run(String a) { if ("unblank".equals(a)) unblank(); else RemoteActions.run(PlayerActivity.this, a); }
        });
      }
    };
    RemoteControl.register(this, controlReceiver, h, live);
  }
  private void unregisterControl() {
    if (controlReceiver == null) return;
    RemoteControl.unregister(this, controlReceiver); controlReceiver = null;
  }
  @Override protected void onStart() {
    if (playlistReady) registerControl();
    super.onStart(); active = true;
    if (cornerClock != null) cornerClock.refresh();
    if (netMonitor != null) netMonitor.start();
    if (mp == null) return;
    attachOutput(); inspectVideoTrack(); h.removeCallbacks(tick); h.post(tick);
    h.removeCallbacks(formatPoll); h.postDelayed(formatPoll, FORMAT_POLL_MS);
  }
  void attachOutput() {
    if (!playlistReady || !active || destroyed || mp == null) return;
    try {
      IVLCVout out = mp.getVLCVout();
      if (!out.areViewsAttached()) { ready = false; surfaces.attach(out, this); }
      else { ready = surfacesAvailable; if (ready && pendingTune && !error) startMedia(); }
      resizeVideo();
    } catch (RuntimeException ex) { setStatus("Error: could not attach video surface (" + ex.getClass().getSimpleName() + ")", true); Log.e(TAG, "Surface attachment failed", ex); }
  }
  @Override public void onSurfacesCreated(IVLCVout out) {
    if (destroyed) return;
    surfacesAvailable = true; if (!playlistReady || !active) return;
    ready = true; Log.i(TAG, "Video surface ready");
    if (pendingTune) startMedia(); else if (!userPaused && !error) nativeCommand("transport", new Runnable() { public void run() { mp.play(); }});
  }
  @Override public void onSurfacesDestroyed(IVLCVout out) {
    surfacesAvailable = false; ready = false; Log.i(TAG, "Video surface destroyed");
    if (active && !destroyed) {
      if (mp != null) nativeCommand("transport", new Runnable() { public void run() { mp.pause(); }});
      // AWindow detaches on holder destruction, including an orientation change.
      if (playlistReady) h.post(new Runnable() { public void run() { attachOutput(); }});
    }
  }

  void startMedia() {
    if (!ready || !active || mp == null || destroyed || netDown) { pendingTune = true; return; }
    final int token = ++generation; retrying = true; pendingTune = true; userPaused = false;
    snapshotQueued = false; nativeState = new PlayerSnapshot(); pendingSeek = -1; pendingPlaying = null; nativeWorker.clear();
    final int target = index; final boolean useSoftware = software, isLive = live;
    final PlaybackRequest request = new PlaybackRequest(uris[target], channels[target]);
    final boolean captionsOff = !captions.enabled();
    playlistWarning = request.warning(); hasDisplayedFrame = false; countdownStarted = false;
    streamFormat = new StreamFormat(); h.removeCallbacks(hideFormat); hideFormat.run();
    if (banner != null) { banner.setLive(live); banner.setFormat(streamFormat.video(), ""); }
    if (music) { trackTitle = titles != null && index < titles.length ? titles[index] : "Unknown track"; trackArtist = trackAlbum = trackArt = ""; if (musicChannel != null) musicChannel.update(trackTitle, "", "", ""); }
    if (!request.drm.isEmpty()) { retrying = pendingTune = false; setStatus("Error: playlist declares DRM. License playback is not implemented.", true); showInfo(); return; }
    if (live) { resetBufferState(); startHold(); liveBuffer.restarting(); acq.reset(SystemClock.elapsedRealtime(), SystemClock.elapsedRealtime()); }
    final int cache = initialCache();
    h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck); h.removeCallbacks(restartWatchdog);
    if (live) h.postDelayed(restartWatchdog, TUNE_DEADLINE_MS);
    setStatus(software ? "Tuning... (software decoder)" : "Tuning...", false); showInfo();
    nativeWorker.submit("restart", new Runnable() { public void run() {
      try {
        if (token != generation || destroyed) return;
        restartNative(token, target, useSoftware, isLive, request, captionsOff, cache);
        if (token != generation || destroyed) return;
        h.post(new Runnable() { public void run() {
          if (!currentTune(token)) return;
          pendingTune = false; retrying = false; error = false;
          requestSnapshot();
          // Successful JNI return is NOT proof of playback. Leave the 15s watchdog armed.
          h.postDelayed(watchdog, 30000);
          if (isLive) channelWorker.submit("last-channel", new Runnable() { public void run() {
            rememberChannel(token, target);
          }});
        }});
      } catch (final Exception ex) {
        h.post(new Runnable() { public void run() {
          if (!currentTune(token)) return;
          pendingTune = false; retrying = false;
          setStatus("Error: " + ex.getClass().getSimpleName() + ". Check the stream or media permission.", true);
        }});
      }
    }});
  }
  void rememberChannel(int token, int target) {
    if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Channel file work must not run on main");
    if (token == generation && !destroyed) LiveData.rememberTuned(getApplicationContext(), channels, target);
  }
  /** Native-only restart boundary. Views and all completion checks live on main. */
  void restartNative(final int token, final int target, boolean useSoftware, boolean isLive,
      PlaybackRequest request, boolean captionsOff, int cache) throws Exception {
    mp.setEventListener(null); mp.stop();
    if (token != generation || destroyed) return;
    closeDescriptor(); PlayerLog.clear();
    final LiveData.Channel ch = channels[target];
    LauncherProbe.vlcTune(ch == null ? "" : ch.name, ch == null ? "" : ch.id);
    Uri uri = Uri.parse(request.uri); String scheme = uri.getScheme();
    if (scheme == null) uri = Uri.fromFile(new java.io.File(request.uri));
    Media media;
    if ("content".equals(scheme)) {
      pfd = getContentResolver().openFileDescriptor(uri, "r");
      if (pfd == null) throw new java.io.IOException("No file descriptor");
      media = new Media(vlc, pfd.getFileDescriptor());
    } else media = new Media(vlc, uri);
    try {
      media.setHWDecoderEnabled(!useSoftware, false); media.addOption(":http-reconnect");
      PlaybackMediaOptions.apply(media, request, isLive);
      if (isLive) {
        media.addOption(":network-caching=" + cache);
        media.addOption(":adaptive-maxbuffer=" + BUILDUP_GOAL_MS);
        media.addOption(":adaptive-livedelay=" + BUILDUP_GOAL_MS);
        media.addOption(":adaptive-lowlatency=0");
      } else if (!request.options.containsKey("network-caching")) media.addOption(":network-caching=1500");
      if (captionsOff) media.addOption(CaptionController.OFF_MEDIA_OPTION);
      if (token != generation || destroyed) return;
      mp.setMedia(media);
    } finally { media.release(); }
    if (token != generation || destroyed) return;
    if (isLive) muteNative();
    mp.setEventListener(new MediaPlayer.EventListener() { public void onEvent(final MediaPlayer.Event e) {
      // Always marshal native events to main. Never touch Views or activity state on VLC's owner.
      postPlayerEvent(token, e);
    }});
    if (token != generation || destroyed) return;
    mp.play();
  }
  void postPlayerEvent(final int token, final MediaPlayer.Event event) {
    h.post(new Runnable() { public void run() {
      if (!currentTune(token)) return;
      pendingTune = false;
      handleEvent(event);
    }});
  }
  void tune(int target) {
    if (target < 0 || target >= uris.length) return;
    if (restartTimedOut) {
      restartTimedOut = false; retryWhenIdle = false; h.removeCallbacks(retryIdle);
      if (netMonitor != null) netMonitor.retry();
    }
    resetBannerTiming();
    h.removeCallbacks(commitDigits); h.removeCallbacks(leave); backAt = 0; digits = "";
    unblank(); closeMenu(); captions.reset(); sessionStalls = 0; sigBytes = -1; sigBps = -1;
    flushView();
    if (target != index) { previous = index; index = target; }
    software = false; userPaused = false; error = false; hasDisplayedFrame = false; countdownStarted = false; terminalReason = ""; failures.reset();
    if (live) {
      LiveBufferStore.Entry known = bufStore.channel(channels[index].slot, channels[index].id, channels[index].tvgId);
      liveBuffer = LivePlaybackSettings.policy(this, known == null ? 0 : known.targetMs);
    }
    lastFailure = ""; playlistWarning = ""; diagnosticText = "";
    videoWidth = videoHeight = 0; videoRatio = 0; pendingTune = true; formatLogs.reset();
    setStatus("Tuning...", false); showInfo();
    if (ready) startMedia(); else attachOutput();
  }
  /** Navigation-only filter, read fresh from the health store at each step. Never applies to the current channel (no auto-tune, no playback kill); the source list stays unfiltered so recovered channels reappear. */
  boolean navHidden(int i) {
    if (!live || i == index || channels == null || i < 0 || i >= channels.length || channels[i] == null) return false;
    return LiveGuide.hideOffAir(this) && OnAirPolicy.hidden(ChannelHealth.onAir(this, channels[i]));
  }
  void go(int delta) {
    int target = index;
    for (int n = 0; n < uris.length; n++) {
      target = PlaybackRequest.next(target, delta, uris.length, live);
      if (target < 0 || target == index) return;
      if (!navHidden(target)) { tune(target); return; }
    }
  }
  void changeLiveCache(int value) {
    if (!live || destroyed) return;
    resetBannerTiming();
    liveBuffer = new LiveBufferPolicy(value, 0, true);
    pendingTune = true;
    if (active && ready) startMedia();
  }
  void bumpLiveCache() {
    if (!live || destroyed || retrying || !active || pendingTune) return;
    resetBannerTiming();
    pendingTune = true;
    h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck);
    Log.i(TAG,"Repeated buffering; raising Live TV cache to " + liveBuffer.cacheMs + " ms");
    setStatus("Retrying with " + liveBuffer.cacheMs + " ms buffer...",false); showInfo();
    final int token = generation;
    h.post(new Runnable() { public void run() {
      if (token == generation && active && !destroyed && pendingTune) startMedia();
    }});
  }
  void previousChannel() { if (previous >= 0 && previous < uris.length && previous != index) tune(previous); else showManualInfo(); }
  void fallback(String reason) {
    if (netDown) return;
    if (retrying || destroyed || !active) return;
    if (software) { terminalFailure(reason); return; }
    resetBannerTiming();
    lastFailure = reason; software = true; pendingTune = true;
    Log.w(TAG, "Retrying with software decoder. " + reason);
    setStatus("Retrying with software decoder...", false); showInfo();
    final int token = generation;
    h.post(new Runnable() { public void run() { if (active && !destroyed && token == generation && pendingTune) startMedia(); }});
  }
  void fail(String reason) {
    if (netDown) return;
    String nativeReason = PlayerLog.lastError();
    if (!nativeReason.isEmpty()) reason += ". " + nativeReason;
    checkFrame();
    if (live && failures.everPlayed) terminalFailure(reason);
    else if (!software) fallback(reason);
    else {
      terminalFailure(reason);
    }
  }
  void handleEvent(MediaPlayer.Event e) {
    if (e.type == MediaPlayer.Event.Playing || e.type == MediaPlayer.Event.ESAdded || e.type == MediaPlayer.Event.ESDeleted || e.type == MediaPlayer.Event.ESSelected) { captions.apply(); refreshMenu(); }
    if (error || netDown) return;
    switch (e.type) {
      case MediaPlayer.Event.Opening: LauncherProbe.vlcEvent("Opening"); setStatus("Tuning..." + (software ? " (software decoder)" : ""), false); break;
      case MediaPlayer.Event.Buffering:
        boolean alreadyBuffering=bufferingSeen&&nativePct<100,wasComplete=bufferingSeen&&nativePct==100;
        int percent = Math.max(0,Math.min(100,Math.round(e.getBuffering()))); nativePct = percent; bufferingSeen = true; if (percent > 0) nonzeroSeen = true;
        if(percent==100?!wasComplete:!alreadyBuffering)LauncherProbe.vlcEvent(percent==100?"Buffering complete":"Buffering");
        if (live && !userPaused && !holdActive && !netDown && hasDisplayedFrame && liveBuffer.buffering(percent,SystemClock.elapsedRealtime())) {
          bufStore.saveChannel(channels[index].slot, channels[index].id, channels[index].tvgId, liveBuffer.cacheMs, 0);
          ChannelHealth.noteStall(this, channels[index]); sessionStalls++;
        }
        if (live) {
          checkFrame(); long now = SystemClock.elapsedRealtime();
          boolean started = hasDisplayedFrame && !holdActive && !userPaused && !pendingTune && !error && !netDown && !destroyed && nativeState.playing;
          if (started) announceLiveStart(now);
          percent = acq.update(now, holdPercent(now), started);
        }
        setStatus(PlayerRetry.bufferingText(live, percent, liveBuffer == null ? 0 : liveBuffer.cacheMs, software), false);
        if (percent >= 100 && nativeState.playing && !holdActive) setStatus("Playing" + (software ? " (software decoder)" : ""), false);
        break;
      case MediaPlayer.Event.Playing:
        playbackProgress(); playingSeen = true; nativeState.playing = true; requestSnapshot();
        if (live) { inspectVideoTrack(); inspectAudioTrack(); bufferTick(); break; }
        setStatus("Playing" + (software ? " (software decoder)" : ""), false); if (!(live && countdownStarted)) showInfo();
        h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck); h.postDelayed(frameCheck, 12000);
        inspectVideoTrack(); inspectAudioTrack(); break;
      case MediaPlayer.Event.Paused: nativeState.playing = false; if (userPaused) setStatus("Paused", false); publishNowPlaying(); break;
      case MediaPlayer.Event.Vout: if (e.getVoutCount() > 0) voutSeen = true; else { videoWidth = videoHeight = 0; videoRatio = 0; FormatMetadata.applyLayout(streamFormat, 0, 0, 0, 0); updateFormatBadge(); } break;
      case MediaPlayer.Event.ESDeleted: case MediaPlayer.Event.ESSelected: case MediaPlayer.Event.ESAdded:
        inspectVideoTrack(); inspectAudioTrack(); break;
      case MediaPlayer.Event.EncounteredError: LauncherProbe.vlcEvent("EncounteredError"); fail("VLC could not play this stream"); break;
      case MediaPlayer.Event.Stopped:
        LauncherProbe.vlcEvent("Stopped");
        publishNowPlaying();
        liveEvent(LiveFailurePolicy.STOPPED, "Live stream stopped");
        break;
      case MediaPlayer.Event.EndReached:
        LauncherProbe.vlcEvent("EndReached");
        publishNowPlaying();
        if (live) liveEvent(LiveFailurePolicy.END_REACHED, "Live stream ended");
        else if (index + 1 < uris.length) h.post(new Runnable() { public void run() { go(1); }});
        else finish();
        break;
    }
  }

  /** Debug only. getCurrentVideoTrack returns the first video track of a cached snapshot, never the selected one, so it never feeds the badge. */
  void inspectVideoTrack() {
    if (!DebugOverlay.enabled(this) || !active || mp == null || destroyed) return;
    requestSnapshot();
    IMedia.VideoTrack track = nativeState.cachedVideo;
    String sample = "selected=" + nativeState.video + " cached-first=" + (track == null ? "none" : track.width + "x" + track.height + " fourcc=" + track.fourcc) + " decoded-layout=" + videoWidth + "x" + videoHeight;
    if (formatLogs.allow(FormatLogGate.VIDEO, sample, SystemClock.elapsedRealtime())) Log.d(TAG, "meta video: " + sample);
  }
  @Override public void onNewVideoLayout(IVLCVout out, final int width, final int height, final int visibleWidth, final int visibleHeight, final int sarNum, final int sarDen) {
    final int gen = generation;
    if (!active || destroyed || mp == null) return;
    if (Looper.myLooper() != Looper.getMainLooper()) {
      final IVLCVout source = out;
      h.post(new Runnable() { public void run() { if (gen == generation) onNewVideoLayout(source, width, height, visibleWidth, visibleHeight, sarNum, sarDen); }});
      return;
    }
    if (gen != generation || out != mp.getVLCVout()) return;
    if (width <= 0 || height <= 0) { // The video is gone: clear instead of keeping the old badge.
      videoWidth = videoHeight = 0; videoRatio = 0;
      FormatMetadata.applyLayout(streamFormat, 0, 0, 0, 0);
      updateFormatBadge();
      return;
    }
    int[] size = FormatMetadata.layoutSize(width, height, visibleWidth, visibleHeight);
    if (DebugOverlay.enabled(this)) {
      String sample = width + "x" + height + " visible " + size[0] + "x" + size[1] + " sar " + sarNum + ":" + sarDen;
      if (formatLogs.allow(FormatLogGate.LAYOUT, sample, SystemClock.elapsedRealtime())) Log.d(TAG, "meta layout: " + sample);
    }
    recordResolution(size[0], size[1]);
    inspectAudioTrack();
    boolean rotated = false;
    rotated = nativeState.rotated;
    setAspect(size[0], size[1], sarNum, sarDen, rotated);
  }
  void recordResolution(int width, int height) {
    boolean changed = FormatMetadata.applyLayout(streamFormat, width, height, width, height);
    videoWidth = width; videoHeight = height;
    updateFormatBadge();
    if (changed) showFormatChange();
  }
  void showFormatChange() {
    if (live && active && !pendingTune && !destroyed && !error) {
      formatPopupUntil = SystemClock.uptimeMillis() + 2000;
      h.removeCallbacks(hideFormat); h.postDelayed(hideFormat, 2000);
      syncFormatPopup();
    }
  }
  void syncFormatPopup() {
    if (banner == null) return;
    boolean visible = active && !destroyed && live && formatPopupUntil > SystemClock.uptimeMillis()
        && banner.view.getVisibility() != View.VISIBLE;
    banner.floatingFormat.setVisibility(visible ? View.VISIBLE : View.GONE);
  }
  void updateFormatBadge() {
    if (banner != null) { banner.setLive(live); banner.setFormat(streamFormat.video(), streamFormat.audioLabel); }
  }
  void inspectAudioTrack() {
    if (banner == null) return;
    IMedia.Track[] tracks = nativeState.tracks;
    int selected = nativeState.audio;
    if (DebugOverlay.enabled(this)) {
      StringBuilder sample = new StringBuilder("selected=").append(selected).append(" fresh-tracks=");
      if (tracks == null) sample.append("unavailable");
      else {
        sample.append(tracks.length);
        int logged = 0;
        for (IMedia.Track track : tracks) if (track instanceof IMedia.AudioTrack && logged++ < 16) {
          IMedia.AudioTrack audio = (IMedia.AudioTrack) track;
          sample.append(" {id=").append(audio.id).append(" fourcc=").append(Integer.toHexString(audio.fourcc))
              .append(" channels=").append(audio.channels).append(" rate=").append(audio.rate).append('}');
        }
      }
      // Numeric metadata only. Never include names, stream URLs or private HTTP headers.
      String text = sample.toString();
      if (formatLogs.allow(FormatLogGate.AUDIO, text, SystemClock.elapsedRealtime())) Log.d(TAG, "meta audio: " + text);
    }
    boolean changed = FormatMetadata.applyAudio(streamFormat, tracks, selected);
    updateFormatBadge();
    if (changed && !streamFormat.audioLabel.isEmpty()) showFormatChange();
  }
  static String audioLabel(IMedia.AudioTrack a) {
    String label = StreamFormat.audio(a.fourcc, a.codec, a.channels);
    return label.isEmpty() ? StreamFormat.audio(a.originalCodec, a.channels) : label;
  }
  void setAspect(int width, int height, int sarNum, int sarDen, boolean rotated) {
    if (width <= 0 || height <= 0) return;
    double ratio = width * (sarNum > 0 && sarDen > 0 ? (double) sarNum / sarDen : 1.0) / height;
    videoRatio = rotated ? 1.0 / ratio : ratio; resizeVideo();
    if (!music && !fixedTV && Math.abs(videoRatio - 1.0) > 0.005) {
      int orientation = PlaybackRequest.portrait(width, height, sarNum, sarDen, rotated)
          ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
      if (getRequestedOrientation() != orientation) {
        Log.i(TAG, "Stream aspect=" + videoRatio + "; selecting " + (videoRatio > 1 ? "landscape" : "portrait"));
        setRequestedOrientation(orientation);
      }
    }
  }
  void resizeVideo() {
    if (root == null || video == null || mp == null || destroyed) return;
    int w = root.getWidth(), hh = root.getHeight(); if (w <= 0 || hh <= 0) return;
    final IVLCVout output = mp.getVLCVout(); final int nativeW = w, nativeH = hh;
    nativeCommand("window-size", new Runnable() { public void run() { output.setWindowSize(nativeW, nativeH); }});
    int vw = w, vh = hh;
    if (videoRatio > 0) {
      if ((double) w / hh > videoRatio) vw = (int) Math.round(hh * videoRatio);
      else vh = (int) Math.round(w / videoRatio);
    }
    surfaces.resize(vw, vh);
  }
  void setStatus(String text, boolean isError) {
    boolean changed = !text.equals(playbackStatus); playbackStatus = text; error = isError;
    publishNowPlaying();
    if (isError) { h.removeCallbacks(hide); bannerTiming.block(); }
    if (banner != null) updateStatusText();
    if (changed) {
      if (isError) Log.e(TAG, text); else Log.i(TAG, text);
      if (isError) { holdActive = false; restoreVolume(); showCover(false); }
      if (isError && banner != null) { updateFormatBadge(); banner.floatingFormat.setVisibility(View.GONE); banner.view.setVisibility(View.VISIBLE); h.removeCallbacks(hide); }
      else if (banner != null && PlayerRetry.autoShowOnBuffer(live, hasDisplayedFrame, text) && banner.view.getVisibility() != View.VISIBLE) showInfo();
    }
  }
  void updateBanner() {
    if (banner == null || channels == null) return;
    String title = titles != null && index < titles.length && titles[index] != null ? titles[index] : "Media";
    banner.update(channels[index], numbers[index], title, subs != null && index < subs.length ? subs[index] : "", live);
    syncTouchButtons();
    updateStatusText();
    updateFormatBadge(); updateDiagnostics();
  }
  void updateStatusText() {
    boolean debug = DebugOverlay.enabled(this);
    banner.status.setMaxLines(debug || playbackStatus.indexOf(10) >= 0 ? 3 : 1);
    String text = DebugOverlay.status(debug, error, playbackStatus, digits);
    banner.status.setText(text);
    banner.status.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
  }
  String collectDiagnostics() {
    StringBuilder text = new StringBuilder();
    if (pcmNote.length() > 0) text.append(pcmNote).append('\n');
    text.append("VLC state ").append(playbackStatus).append(". Decoder ").append(software ? "software" : "automatic").append('.');
    if (live) text.append(" ").append(holdDiag());
    if (live && liveBuffer != null) text.append(" Network buffer ").append(liveBuffer.cacheMs).append(" ms").append(" (" + liveBuffer.targetSource() + ").");
    if (!nativeState.diagnostics.isEmpty()) text.append("\n").append(nativeState.diagnostics);
    if (!playlistWarning.isEmpty()) text.append("\n").append(playlistWarning);
    if (!terminalReason.isEmpty()) text.append("\nFailure. ").append(terminalReason);
    if (!lastFailure.isEmpty()) text.append("\nFirst attempt failed. ").append(lastFailure);
    if (captions != null) text.append("\n").append(captions.diagnostics());
    if (surfaces != null) {
      android.graphics.Rect frame = surfaces.subtitles.getHolder().getSurfaceFrame();
      if (frame != null) text.append("\nSubtitle surface ").append(frame.width()).append('x').append(frame.height());
      else text.append("\nSubtitle surface not ready");
    }
    String recent = vlc == null ? "" : PlayerLog.recent().trim();
    if (!recent.isEmpty()) text.append("\n").append(recent);
    return text.toString();
  }
  void updateDiagnostics() {
    diagnosticText = collectDiagnostics();
    if (!DebugOverlay.enabled(this)) {
      banner.details.setText("");
      banner.details.setVisibility(View.GONE);
      return;
    }
    banner.details.setVisibility(View.VISIBLE);
    // Keep state, codecs and counters at the top; newest VLC messages below.
    String text = diagnosticText;
    if (text.length() > 1900) {
      int split = text.indexOf('\n', text.indexOf("Read "));
      String heading = split > 0 ? text.substring(0, split) : "";
      text = heading + "\n...\n" + text.substring(text.length() - 1300);
    }
    banner.details.setText(text);
  }
  void showDiagnostics() {
    if (!DebugOverlay.enabled(this)) { showManualInfo(); return; }
    showManualInfo();
    ScrollView scroll = new ScrollView(this); TextView text = new TextView(this);
    text.setText(collectDiagnostics()); text.setTextIsSelectable(true); text.setTextSize(14); text.setPadding(24, 16, 24, 16);
    scroll.addView(text);
    new OsdDialog.Builder(this).setTitle("Playback diagnostics").setView(scroll)
      .setPositiveButton("Close", null)
      .setNeutralButton("Refresh", new android.content.DialogInterface.OnClickListener() {
        public void onClick(android.content.DialogInterface dialog, int which) { showDiagnostics(); }
      })
      .setNegativeButton("Retry channel", new android.content.DialogInterface.OnClickListener() {
        public void onClick(android.content.DialogInterface dialog, int which) { tune(index); }
      }).show();
  }
  final Runnable menuHide = new Runnable() { public void run() { closeMenu(); } };
  final Runnable signalTick = new Runnable() { public void run() {
    if (menu == null || !menu.signalOpen() || destroyed) return;
    menu.updateSignal(SignalInfo.lines(signalInput())); h.postDelayed(this, 1000);
  }};
  void ensureOverlays() {
    if (menu == null) { menu = new PlayerMenu(this, root); menu.setListener(new PlayerMenu.Listener() { public void onRow(int i) { menuSelect(); } }); }
    if (blackout == null) {
      blackout = new View(this); blackout.setBackgroundColor(0xff000000); blackout.setVisibility(View.GONE);
      PlayerSurfaces.noHighlight(blackout); top.addView(blackout, new FrameLayout.LayoutParams(-1, -1));
    }
  }
  boolean menuAvailable() { return live && !error && !destroyed && active && !blank; }
  void openMenu() {
    if (!menuAvailable()) return;
    ensureOverlays(); showTop(0);
  }
  void showTop(int sel) {
    menuMode = 1;
    String cc = captions.statusText();
    boolean noCc = captions.trackCount() == 0;
    menu.show(PlayerOk.MENU_LABELS, new String[] {noCc ? "" : cc, "", ""}, new boolean[] {noCc, false, false},
        new String[] {noCc ? "CC, unavailable, no captions available" : null, null, null}, noCc ? 1 : sel);
    h.removeCallbacks(menuHide); h.postDelayed(menuHide, 8000);
  }
  private int menuBackKey;
  void backMenu() {
    if (menu != null && menu.open()) {
      if (menuMode == 2 || menu.signalOpen()) { h.removeCallbacks(signalTick); showTop(0); }
      else closeMenu();
    }
  }
  void closeMenu() {
    menuMode = 0; h.removeCallbacks(menuHide); h.removeCallbacks(signalTick);
    if (menu != null) menu.hide();
  }
  void refreshMenu() { if (menu != null && menu.open() && menuMode == 1 && !menu.signalOpen()) showTop(menu.selected()); }
  void menuSelect() {
    int sel = menu.selected();
    if (menuMode == 2) {
      if (sel == 0) { if (captions.enabled()) captions.toggle(); closeMenu(); }
      else if (captions.pickDisplayed(sel - 1)) closeMenu();
      else { menuMode = 1; showTop(0); }
      return;
    }
    if (sel == 0) {
      if (captions.trackCount() == 0) { showTop(1); return; }
      if (captions.multiple()) {
        String[] n = captions.beginPick(); String[] l = new String[n.length + 1]; l[0] = "Off";
        System.arraycopy(n, 0, l, 1, n.length);
        menuMode = 2; menu.show(l, new String[l.length], 0); h.removeCallbacks(menuHide); h.postDelayed(menuHide, 8000); return;
      }
      captions.toggle(); showTop(0);
    } else if (sel == 1) {
      menuMode = 3; h.removeCallbacks(menuHide); sigBytes = -1; sigBps = -1;
      menu.showSignal(SignalInfo.lines(signalInput())); h.removeCallbacks(signalTick); h.postDelayed(signalTick, 1000);
    } else blank();
  }
  SignalInfo.In signalInput() {
    SignalInfo.In in = new SignalInfo.In();
    boolean ready = mp != null && !destroyed && !pendingTune;
    if (ready) { in.width = videoWidth; in.height = videoHeight; }
    if (ready) {
      IMedia.Track[] tracks = nativeState.tracks;
      if (tracks != null && nativeState.video >= 0) for (IMedia.Track track : tracks)
        if (track instanceof IMedia.VideoTrack && track.id == nativeState.video) in.videoCodec = track.codec == null ? "" : track.codec;
      IMedia.AudioTrack audio = tracks == null ? null : FormatMetadata.selectedAudio(tracks, nativeState.audio);
      in.audio = audio == null ? "" : FormatMetadata.audioLabel(audio);
    }
    long now = SystemClock.elapsedRealtime(), b = ready ? readStat(true) : -1;
    if (b < 0) { sigBytes = -1; sigBps = -1; }
    else if (sigBytes < 0) { sigBytes = b; sigMs = now; sigBps = -1; }
    else { double r = SignalInfo.rate(sigBytes, sigMs, b, now); sigBps = r; sigBytes = b; sigMs = now; }
    in.measuredBps = sigBps; in.learnedStreamBps = streamBps();
    in.bufferReportedPct = ready && bufferingSeen ? nativePct : -1; in.bufferTargetMs = liveBuffer == null ? -1 : liveBuffer.cacheMs;
    in.bufferTargetSource = liveBuffer == null ? "" : liveBuffer.targetSource();
    in.stalls = sessionStalls;
    boolean okCh = channels != null && index >= 0 && index < channels.length && channels[index] != null;
    LiveBufferStore.Entry srv = bufStore == null || !okCh ? null : bufStore.server(channels[index].url);
    in.serverBps = srv == null ? -1 : srv.speedBps;
    in.health = okCh ? ChannelHealth.badness(this, channels[index]) : -1;
    return in;
  }
  /** Black cover above video, subtitles and every OSD. Playback and audio are untouched. */
  void blank() {
    if (destroyed || blank) return;
    closeMenu(); ensureOverlays(); blank = true;
    blackout.setVisibility(View.VISIBLE); blackout.bringToFront();
    RemoteControl.setBlank(this, true);
  }
  void unblank() {
    if (!blank) return;
    blank = false;
    if (blackout != null) blackout.setVisibility(View.GONE);
    RemoteControl.setBlank(this, false);
  }
  void showInfo() {
    if (banner == null) return;
    if (mp != null && !pendingTune) inspectAudioTrack();
    if (blank && blackout != null) blackout.bringToFront();
    if (transport != null) transport.show();
    updateBanner(); banner.floatingFormat.setVisibility(View.GONE); banner.view.setVisibility(View.VISIBLE); h.removeCallbacks(hide);
    if (live) scheduleLiveBannerHide();
    else if (!error) h.postDelayed(hide, 4000);
  }
  /** Touch buttons follow the persisted last-input kind, on Live TV only. */
  void syncTouchButtons() {
    if (banner == null) return;
    banner.setTouchButtons(live && "touch".equals(LastInput.kind(this)));
  }
  void publishNowPlaying() {
    if (nowPlaying == null || destroyed) return;
    boolean playing = mp != null && nativeState.playing && !pendingTune && !error && !userPaused && !netDown;
    String title = music ? trackTitle : titles != null && index >= 0 && index < titles.length ? titles[index] : "";
    nowPlaying.update(playing, title, music ? trackArtist : "", music ? trackAlbum : "", playing ? nativeState.time : 0);
  }
  void refreshTrack() {
    if (!music || destroyed || pendingTune) return;
    trackTitle = nativeState.title.isEmpty() ? (titles != null && index < titles.length ? titles[index] : "Unknown track") : nativeState.title;
    trackArtist = nativeState.artist; trackAlbum = nativeState.album; trackArt = nativeState.art;
    if (musicChannel != null) musicChannel.update(trackTitle, trackArtist, trackAlbum, trackArt);
  }
  void createTransport() {
    transport = new PlayerTransport(this, root, new PlayerTransport.Port() {
      boolean usable() { return mp != null && !destroyed && !pendingTune && !error; }
      public long position() { return usable() ? nativeState.time : 0; }
      public long duration() { return usable() ? nativeState.length : 0; }
      public boolean playing() { return usable() && nativeState.playing; }
      public boolean seekable() { return usable() && nativeState.seekable; }
      public void seek(long ms) { if (seekable()) requestSeek(ms); }
      public void toggle() { PlayerActivity.this.toggle(); }
      public void stop() { hardExit(); }
      public void previous() { go(-1); }
      public void next() { go(1); }
    });
  }
  void wireBannerButtons() {
    banner.backBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hardExit(); }});
    banner.infoBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showProgramInfo(); }});
  }
  void showProgramInfo() {
    LiveData.Channel ch = channels == null || index >= channels.length ? null : channels[index];
    LiveData.Prog[] nn = ch == null ? new LiveData.Prog[]{null, null} : LiveData.nowNext(ch.id, System.currentTimeMillis());
    java.text.SimpleDateFormat f = ClockFormat.timeFormatter(this);
    String body = nn[0] == null ? "No programme information" : f.format(new java.util.Date(nn[0].start)) + " to " + f.format(new java.util.Date(nn[0].stop))
        + "\n\n" + (nn[0].desc == null || nn[0].desc.isEmpty() ? "No description available." : nn[0].desc);
    new OsdDialog.Builder(this).setTitle(nn[0] == null ? (titles != null && index < titles.length ? titles[index] : "Live TV") : nn[0].title)
      .setMessage(body).setPositiveButton("Close", null).show();
  }
  void showManualInfo() {
    if (live) bannerTiming.manualInfo(SystemClock.uptimeMillis());
    showInfo();
  }
  boolean retryFailed() {
    if (!PlayerRetry.canRetry(error, destroyed, retrying, uris == null ? 0 : uris.length)) return false;
    if (mp == null) {
      // One key requests init and its eventual tune, not a second Play after async init.
      pendingTune = true; retrying = true; error = false;
      setStatus("Tuning...", false); showInfo(); initVlc(); return true;
    }
    tune(index); return true;
  }
  void requestSeek(long millis) {
    final long target = PlayerTransport.clamp(millis, nativeState.length);
    pendingSeek = target;
    nativeCommand("seek", new Runnable() { public void run() { mp.setTime(target); }});
  }
  void seekBy(long delta) {
    requestSeek((pendingSeek >= 0 ? pendingSeek : nativeState.time) + delta);
  }
  void requestPlaying(final boolean play) {
    if (holdActive && hold != null && (userPaused || !play))
      hold.restartSamplesAt(android.os.SystemClock.elapsedRealtime());
    pendingPlaying = play; userPaused = !play;
    if (!play || ready) nativeCommand("transport", new Runnable() { public void run() { if (play) mp.play(); else mp.pause(); }});
  }
  void toggle() {
    if (error) { retryFailed(); return; }
    if (mp == null) return;
    requestPlaying(!(pendingPlaying != null ? pendingPlaying.booleanValue() : nativeState.playing));
    showManualInfo();
  }
  void digit(int value) {
    if (digits.length() >= 8) digits = "";
    digits += value; h.removeCallbacks(commitDigits); h.postDelayed(commitDigits, 2000); showManualInfo();
  }
  @Override public boolean dispatchKeyEvent(KeyEvent event) {
    LastInput.note(this, event); syncTouchButtons();
    if (!playlistReady) {
      int key=event.getKeyCode();
      if ((key==KeyEvent.KEYCODE_BACK || key==KeyEvent.KEYCODE_BUTTON_B || key==KeyEvent.KEYCODE_ESCAPE) && event.getAction()==KeyEvent.ACTION_DOWN) {hardExit();return true;}
      return super.dispatchKeyEvent(event);
    }
    if (blankTail.consume(event)) return true;
    if (ccKeyHeld && event.getKeyCode() == KeyEvent.KEYCODE_CAPTIONS && event.getAction() == KeyEvent.ACTION_UP) { ccKeyHeld = false; return true; }
    if (blank) { if (event.getAction() == KeyEvent.ACTION_DOWN) { blankTail.remember(event); unblank(); } return true; }
    int backKey = event.getKeyCode();
    if ((backKey == KeyEvent.KEYCODE_BACK || backKey == KeyEvent.KEYCODE_BUTTON_B || backKey == KeyEvent.KEYCODE_ESCAPE)
        && ((menu != null && menu.open()) || menuBackKey != 0)) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) menuBackKey = backKey;
      if (event.getAction() == KeyEvent.ACTION_UP) {
        boolean up = menuBackKey == backKey && !event.isCanceled(); menuBackKey = 0;
        if (up) backMenu();
      }
      return true;
    }
    if (!live && transport != null && event.getAction() == KeyEvent.ACTION_DOWN) {
      if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && !transport.view.hasFocus()) {
        showManualInfo(); transport.play.requestFocus(); return true;
      }
      if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP && transport.view.hasFocus()) {
        transport.view.findFocus().clearFocus(); return true;
      }
    }
    if (RemoteActions.dispatch(this,event)) return true;
    return super.dispatchKeyEvent(event);
  }
  @Override public boolean onKeyDown(int key, KeyEvent event) {
    if (!playlistReady) return super.onKeyDown(key,event);
    if (netDown && netMonitor != null && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_BUTTON_A
        || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_MEDIA_PLAY)) {
      if (event.getRepeatCount() == 0) retryNetwork();
      return true;
    }
    if (menu != null && menu.open() && live) {
      if (menu.signalOpen()) { if (event.getRepeatCount() == 0) closeMenu(); return true; }
      if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
        if (menuMode != 3) { menu.move(key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1); h.removeCallbacks(menuHide); h.postDelayed(menuHide, 8000); }
        return true;
      }
      if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
      if (!PlayerOk.isOk(key) && key != KeyEvent.KEYCODE_BUTTON_B && key != KeyEvent.KEYCODE_CAPTIONS) closeMenu();
    }
    if (live && key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
      if (event.getRepeatCount() == 0) digit(key - KeyEvent.KEYCODE_0); return true;
    }
    if (live && key >= KeyEvent.KEYCODE_NUMPAD_0 && key <= KeyEvent.KEYCODE_NUMPAD_9) {
      if (event.getRepeatCount() == 0) digit(key - KeyEvent.KEYCODE_NUMPAD_0); return true;
    }
    switch (key) {
      case KeyEvent.KEYCODE_BUTTON_START: if (event.getRepeatCount() == 0) RemoteActions.run(this,"options"); return true;
      case KeyEvent.KEYCODE_INFO:
        if (event.getRepeatCount() == 1) showDiagnostics(); else if (event.getRepeatCount() == 0) showManualInfo(); return true;
      case KeyEvent.KEYCODE_CAPTIONS:
        ccKeyHeld = true;
        if (captions.toggleKey(true, event.getRepeatCount())) {
          Toast.makeText(this, captions.enabled() ? "Captions On" : "Captions Off", Toast.LENGTH_SHORT).show(); refreshMenu();
        } return true;
      case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
        if (event.getRepeatCount() == 0) {
          int r = PlayerOk.route(PlayerRetry.routes(key, 0, live, error), live, !digits.isEmpty(),
              banner.view.getVisibility() == View.VISIBLE, menu != null && menu.open(), 0);
          if (r == PlayerOk.COMMIT) { h.removeCallbacks(commitDigits); commitDigits.run(); }
          else if (r == PlayerOk.RETRY) retryFailed();
          else if (r == PlayerOk.SELECT) { blankTail.remember(event); menuSelect(); }
          else if (r == PlayerOk.MENU) openMenu();
          else if (r == PlayerOk.INFO) showManualInfo();
          else if (r == PlayerOk.TOGGLE) toggle();
        } return true;
      case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: if (event.getRepeatCount() == 0) toggle(); return true;
      case KeyEvent.KEYCODE_MEDIA_PLAY: if (event.getRepeatCount() != 0) return true; if (error) { retryFailed(); } else if (mp != null) { { requestPlaying(true); showManualInfo(); }} return true;
      case KeyEvent.KEYCODE_MEDIA_PAUSE: if (mp != null) { requestPlaying(false); showManualInfo(); } return true;
      case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
        if (!live && mp != null) seekBy(10000); showManualInfo(); return true;
      case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND:
        if (!live && mp != null) seekBy(-10000); showManualInfo(); return true;
      case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_MEDIA_NEXT: go(1); return true;
      case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: go(-1); return true;
      case KeyEvent.KEYCODE_DPAD_UP:
        if (!live || banner.view.getVisibility() != View.VISIBLE) go(1); return true;
      case KeyEvent.KEYCODE_DPAD_DOWN:
        if (!live || banner.view.getVisibility() != View.VISIBLE) go(-1); return true;
      case KeyEvent.KEYCODE_LAST_CHANNEL: if (live && event.getRepeatCount() == 0) previousChannel(); return true;
      case KeyEvent.KEYCODE_BUTTON_B: hardExit(); return true;
    }
    return super.onKeyDown(key, event);
  }
  @android.annotation.TargetApi(33)
  static final class BackCallback {
    static void register(final PlayerActivity player) {
      player.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
          new android.window.OnBackInvokedCallback() { public void onBackInvoked() { player.onBackPressed(); }});
    }
  }
  @Override public void onBackPressed() { if (menu != null && menu.open()) backMenu(); else hardExit(); }
  void hardExit() {
    stopWorkers(); resetBannerTiming(); unblank(); RemoteControl.clearOwned(this); if (PlayerKill.kill(PlayerKill.sys(this))) return; finish(); }
  @Override public void onConfigurationChanged(Configuration config) {
    super.onConfigurationChanged(config);
    if (root != null && banner != null) {
      boolean wasVisible = banner.view.getVisibility() == View.VISIBLE;
      banner.removeFrom(root); banner = new PlayerBanner(this, root); wireBannerButtons();
      if (musicChannel != null) { musicChannel.close(); root.removeView(musicChannel.view); musicChannel = new MusicChannel(this, root); refreshTrack(); }
      if (transport != null) { transport.detach(root); createTransport(); }
      banner.view.bringToFront();
      if (wasVisible) showInfo();
      else { banner.view.setVisibility(View.GONE); updateFormatBadge(); syncFormatPopup(); }
      resizeVideo();
    }
  }
  @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putInt("channel_index", index); out.putInt("previous_index", previous); }
  void closeDescriptor() { if (pfd != null) { try { pfd.close(); } catch (Exception ignored) {} pfd = null; }}
  @Override protected void onPause() {
    if(cornerClock!=null)cornerClock.stop();
    h.removeCallbacks(formatPoll);
    super.onPause();
  }
  @Override protected void onResume() {
    if(cornerClock!=null)cornerClock.start();
    super.onResume();
    if (active && !destroyed) { h.removeCallbacks(formatPoll); h.postDelayed(formatPoll, FORMAT_POLL_MS); }
  }
  @Override protected void onUserLeaveHint() {
    if (current == this) { hardExit(); return; }
    super.onUserLeaveHint();
  }
  @Override protected void onStop() {
    unregisterControl(); unblank(); closeMenu();
    if (current == this && !isChangingConfigurations()) { hardExit(); return; }
    if (netMonitor != null) netMonitor.dispose();
    generation++; snapshotQueued = false; nativeWorker.clearExcept("init");
    resetBannerTiming(); active = false; h.removeCallbacksAndMessages(null); hideFormat.run(); digits = ""; backAt = 0;
    ready = false;
    if (!fixedTV && getRequestedOrientation() != initialOrientation) setRequestedOrientation(initialOrientation);
    super.onStop();
  }
  @Override protected void onDestroy() {
    unregisterControl(); unblank();
    if (current == this) { hardExit(); }
    if (nowPlaying != null) nowPlaying.close();
    if (musicChannel != null) musicChannel.close();
    if (cornerClock != null) cornerClock.detach();
    stopWorkers(); resetBannerTiming(); h.removeCallbacksAndMessages(null);
    if (current == this) current = null;
    if (!fixedTV && getRequestedOrientation() != initialOrientation) setRequestedOrientation(initialOrientation);
    super.onDestroy();
  }
  @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
    LastInput.note(this, e); syncTouchButtons(); return super.dispatchGenericMotionEvent(e);
  }
  @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
    LastInput.note(this, e); syncTouchButtons();
    int ta = e.getActionMasked();
    if (touchSwallow) { if (ta == android.view.MotionEvent.ACTION_UP || ta == android.view.MotionEvent.ACTION_CANCEL) touchSwallow = false; return true; }
    if (blank) { if (ta == android.view.MotionEvent.ACTION_DOWN) { unblank(); touchSwallow = true; } return true; }
    return super.dispatchTouchEvent(e);
  }

}
