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
  static void stopCurrent() { PlayerActivity p = current; if (p != null) p.finish(); }
  final Handler h = new Handler(Looper.getMainLooper());
  LibVLC vlc; MediaPlayer mp; ParcelFileDescriptor pfd;
  FrameLayout root; SurfaceView video; PlayerBanner banner;
  String[] uris, titles, subs, numbers; LiveData.Channel[] channels;
  int index, previous = -1, generation, initialOrientation;
  boolean live, active, destroyed, ready, pendingTune = true, software, userPaused, fixedTV, retrying, error;
  int videoWidth, videoHeight; double videoRatio;
  String digits = "", playbackStatus = "Tuning...";
  long backAt;
  final Runnable hide = new Runnable() { public void run() {
    if (banner == null || error) return;
    if (active && (playbackStatus.startsWith("Tuning") || playbackStatus.startsWith("Buffering") || playbackStatus.startsWith("Retrying"))) {
      h.postDelayed(this, 1000); return;
    }
    banner.view.setVisibility(View.GONE);
  }};
  final Runnable commitDigits = new Runnable() { public void run() {
    String entered = digits; digits = "";
    int found = PlaybackRequest.findNumber(numbers, entered);
    if (found >= 0) tune(found); else { setStatus("No channel " + entered, false); showInfo(); }
  }};
  final Runnable leave = new Runnable() { public void run() { backAt = 0; finish(); }};
  final Runnable tick = new Runnable() { public void run() {
    if (!active || destroyed) return;
    if (banner.view.getVisibility() == View.VISIBLE) updateBanner();
    h.postDelayed(this, 1000);
  }};
  final Runnable watchdog = new Runnable() { public void run() {
    if (!active || destroyed || pendingTune || userPaused || error) return;
    if (!mp.isPlaying()) fail("Stream did not start within 30 seconds");
  }};
  final Runnable frameCheck = new Runnable() { public void run() {
    if (!active || destroyed || pendingTune || userPaused || error || software) return;
    IMedia media = mp.getMedia();
    try {
      if (media != null) {
        boolean hasVideo = mp.getCurrentVideoTrack() != null;
        for (int i = 0; !hasVideo && i < media.getTrackCount(); i++) hasVideo = media.getTrack(i) instanceof IMedia.VideoTrack;
        IMedia.Stats stats = media.getStats();
        if (hasVideo && stats != null && stats.displayedPictures == 0) fallback("Video decoder produced no displayed frames");
      }
    } catch (RuntimeException e) { Log.w(TAG, "Could not read decoder statistics", e); }
    finally { if (media != null) media.release(); }
  }};

  @Override protected void onCreate(Bundle state) {
    super.onCreate(state); current = this; initialOrientation = getRequestedOrientation();
    PackageManager pm = getPackageManager(); UiModeManager ui = (UiModeManager) getSystemService(UI_MODE_SERVICE);
    fixedTV = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) || pm.hasSystemFeature("android.hardware.type.television")
        || (ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    uris = getIntent().getStringArrayExtra("uris"); titles = getIntent().getStringArrayExtra("titles");
    subs = getIntent().getStringArrayExtra("subs"); live = getIntent().getBooleanExtra("live", false);
    index = getIntent().getIntExtra("index", 0);
    Uri data = getIntent().getData();
    if (uris == null && data != null && !"kitsunebi".equals(data.getScheme())) {
      uris = new String[]{data.toString()}; titles = new String[]{data.getLastPathSegment()};
    }
    LiveData.loadCache(this);
    if (uris == null && data != null && "kitsunebi".equals(data.getScheme())) {
      LiveData.Channel ch = LiveData.byId(data.getLastPathSegment());
      if (ch != null) { uris = new String[]{ch.url}; titles = new String[]{ch.name}; live = true; }
    }
    if (uris == null || uris.length == 0) { finish(); return; }
    index = Math.max(0, Math.min(index, uris.length - 1));
    channels = new LiveData.Channel[uris.length]; numbers = new String[uris.length];
    String[] ids = getIntent().getStringArrayExtra("channel_ids");
    for (int i = 0; i < uris.length; i++) {
      if (live) {
        if (ids != null && i < ids.length) channels[i] = LiveData.byId(ids[i]);
        if (channels[i] == null) synchronized (LiveData.channels) {
          for (LiveData.Channel ch : LiveData.channels) if (ch.url.equals(uris[i])) { channels[i] = ch; break; }
        }
      }
      numbers[i] = channels[i] != null && !channels[i].number.isEmpty() ? channels[i].number : Integer.toString(i + 1);
    }
    if (state != null) {
      index = Math.max(0, Math.min(state.getInt("channel_index", index), uris.length - 1));
      previous = state.getInt("previous_index", -1);
    }
    root = new FrameLayout(this); root.setBackgroundColor(0xff000000); root.setFitsSystemWindows(true);
    video = new SurfaceView(this); root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    banner = new PlayerBanner(this, root); root.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { if (live) showInfo(); else toggle(); }
    });
    root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
      public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { resizeVideo(); }
    });
    setContentView(root); showInfo();
    if (Build.VERSION.SDK_INT >= 33) BackCallback.register(this);
    try {
      ArrayList<String> options = new ArrayList<String>();
      options.add("--network-caching=1500"); options.add("--audio-time-stretch");
      vlc = new LibVLC(this, options); vlc.setUserAgent("KitsunebiHome", "KitsunebiHome/0.2");
      PlayerLog.attach(vlc.getInstance());
      mp = new MediaPlayer(vlc); mp.getVLCVout().addCallback(this);
      Log.i(TAG, "VLC initialized; waiting for output surface");
    } catch (RuntimeException | LinkageError ex) { setStatus("Error: VLC initialization failed (" + ex.getClass().getSimpleName() + ")", true); }
  }

  @Override protected void onStart() {
    super.onStart(); active = true;
    if (mp == null) return;
    attachOutput(); inspectVideoTrack(); h.removeCallbacks(tick); h.post(tick);
  }
  void attachOutput() {
    if (!active || destroyed || mp == null) return;
    try {
      IVLCVout out = mp.getVLCVout();
      if (!out.areViewsAttached()) { ready = false; out.setVideoView(video); out.attachViews(this); }
      resizeVideo();
    } catch (RuntimeException ex) { setStatus("Error: could not attach video surface (" + ex.getClass().getSimpleName() + ")", true); Log.e(TAG, "Surface attachment failed", ex); }
  }
  @Override public void onSurfacesCreated(IVLCVout out) {
    if (!active || destroyed) return;
    ready = true; Log.i(TAG, "Video surface ready");
    if (pendingTune) startMedia(); else if (!userPaused && !error) mp.play();
  }
  @Override public void onSurfacesDestroyed(IVLCVout out) {
    ready = false; Log.i(TAG, "Video surface destroyed");
    if (active && !destroyed) {
      if (mp != null) mp.pause();
      // AWindow detaches on holder destruction, including an orientation change.
      h.post(new Runnable() { public void run() { attachOutput(); }});
    }
  }

  void startMedia() {
    if (!ready || !active || mp == null || destroyed) { pendingTune = true; return; }
    final int token = ++generation; retrying = true;
    h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck);
    try {
      mp.setEventListener(null); mp.stop(); closeDescriptor(); PlayerLog.clear();
      final LiveData.Channel ch = channels[index];
      PlaybackRequest request = new PlaybackRequest(uris[index], ch == null ? "" : ch.userAgent, ch == null ? "" : ch.referrer);
      Uri uri = Uri.parse(request.uri);
      String scheme = uri.getScheme();
      if (scheme == null) uri = Uri.fromFile(new java.io.File(request.uri));
      Media media;
      if ("content".equals(scheme)) {
        pfd = getContentResolver().openFileDescriptor(uri, "r");
        if (pfd == null) throw new java.io.IOException("No file descriptor");
        media = new Media(vlc, pfd.getFileDescriptor());
      } else media = new Media(vlc, uri);
      try {
        media.setHWDecoderEnabled(!software, false);
        media.addOption(":network-caching=1500"); media.addOption(":http-reconnect");
        if (!request.userAgent.isEmpty()) media.addOption(":http-user-agent=" + request.userAgent);
        if (!request.referrer.isEmpty()) media.addOption(":http-referrer=" + request.referrer);
        mp.setMedia(media);
      } finally { media.release(); }
      pendingTune = false; error = false; userPaused = false;
      mp.setEventListener(new MediaPlayer.EventListener() { public void onEvent(MediaPlayer.Event e) {
        if (token == generation && active && !destroyed && !pendingTune) handleEvent(e);
      }});
      setStatus(software ? "Tuning... (software decoder)" : "Tuning...", false); showInfo();
      Log.i(TAG, "Tune index=" + index + " scheme=" + scheme + " decoder=" + (software ? "software" : "automatic") + " userAgent=" + !request.userAgent.isEmpty() + " referrer=" + !request.referrer.isEmpty());
      mp.play(); h.postDelayed(watchdog, 30000);
    } catch (Exception ex) {
      pendingTune = false; setStatus("Error: " + ex.getClass().getSimpleName() + ". Check the stream or media permission.", true);
      Log.e(TAG, "Could not open media (" + ex.getClass().getSimpleName() + ")");
    } finally { retrying = false; }
  }
  void tune(int target) {
    if (target < 0 || target >= uris.length) return;
    h.removeCallbacks(commitDigits); h.removeCallbacks(leave); backAt = 0; digits = "";
    if (target != index) { previous = index; index = target; }
    software = false; userPaused = false; error = false;
    videoWidth = videoHeight = 0; videoRatio = 0; pendingTune = true;
    setStatus("Tuning...", false); showInfo();
    if (ready) startMedia(); else attachOutput();
  }
  void go(int delta) {
    int target = PlaybackRequest.next(index, delta, uris.length, live);
    if (target >= 0) tune(target);
  }
  void previousChannel() { if (previous >= 0 && previous < uris.length && previous != index) tune(previous); else showInfo(); }
  void fallback(String reason) {
    if (retrying || destroyed || !active) return;
    if (software) { setStatus("Error: " + reason, true); return; }
    software = true; pendingTune = true;
    Log.w(TAG, "Retrying with software decoder. " + reason);
    setStatus("Retrying with software decoder...", false); showInfo();
    final int token = generation;
    h.post(new Runnable() { public void run() { if (active && !destroyed && token == generation && pendingTune) startMedia(); }});
  }
  void fail(String reason) {
    String nativeReason = PlayerLog.lastError();
    if (!nativeReason.isEmpty()) reason += ". " + nativeReason;
    if (!software) fallback(reason);
    else {
      h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck);
      setStatus("Error: " + reason, true); showInfo();
    }
  }
  void handleEvent(MediaPlayer.Event e) {
    if (error) return;
    switch (e.type) {
      case MediaPlayer.Event.Opening: setStatus("Tuning..." + (software ? " (software decoder)" : ""), false); break;
      case MediaPlayer.Event.Buffering:
        int percent = Math.round(e.getBuffering());
        setStatus("Buffering " + percent + "%" + (software ? " (software decoder)" : ""), false);
        if (percent >= 100 && mp.isPlaying()) setStatus("Playing" + (software ? " (software decoder)" : ""), false);
        break;
      case MediaPlayer.Event.Playing:
        setStatus("Playing" + (software ? " (software decoder)" : ""), false); showInfo();
        h.removeCallbacks(watchdog); h.removeCallbacks(frameCheck); h.postDelayed(frameCheck, 12000);
        inspectVideoTrack(); break;
      case MediaPlayer.Event.Paused: if (userPaused) setStatus("Paused", false); break;
      case MediaPlayer.Event.Vout: case MediaPlayer.Event.ESSelected: case MediaPlayer.Event.ESAdded:
        inspectVideoTrack(); break;
      case MediaPlayer.Event.EncounteredError: fail("VLC could not play this stream"); break;
      case MediaPlayer.Event.EndReached:
        if (live) { setStatus("Error: live stream ended. Press Play to retry.", true); showInfo(); }
        else if (index + 1 < uris.length) h.post(new Runnable() { public void run() { go(1); }});
        else finish();
        break;
    }
  }

  void inspectVideoTrack() {
    if (mp == null || destroyed) return;
    IMedia.VideoTrack track = mp.getCurrentVideoTrack();
    if (track != null && track.width > 0 && track.height > 0) {
      videoWidth = track.width; videoHeight = track.height;
      setAspect(track.width, track.height, track.sarNum, track.sarDen, track.orientation >= IMedia.VideoTrack.Orientation.LeftTop);
    }
  }
  @Override public void onNewVideoLayout(IVLCVout out, int width, int height, int visibleWidth, int visibleHeight, int sarNum, int sarDen) {
    if (!active || destroyed || width <= 0 || height <= 0) return;
    videoWidth = width; videoHeight = height;
    // Prefer the selected track, which also describes rotation. Do not request
    // two conflicting orientations from the same layout event.
    IMedia.VideoTrack track = mp == null ? null : mp.getCurrentVideoTrack();
    if (track != null && track.width > 0 && track.height > 0) inspectVideoTrack();
    else setAspect(visibleWidth > 0 ? visibleWidth : width, visibleHeight > 0 ? visibleHeight : height, sarNum, sarDen, false);
  }
  void setAspect(int width, int height, int sarNum, int sarDen, boolean rotated) {
    if (width <= 0 || height <= 0) return;
    double ratio = width * (sarNum > 0 && sarDen > 0 ? (double) sarNum / sarDen : 1.0) / height;
    videoRatio = rotated ? 1.0 / ratio : ratio; resizeVideo();
    if (!fixedTV && Math.abs(videoRatio - 1.0) > 0.005) {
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
    mp.getVLCVout().setWindowSize(w, hh);
    int vw = w, vh = hh;
    if (videoRatio > 0) {
      if ((double) w / hh > videoRatio) vw = (int) Math.round(hh * videoRatio);
      else vh = (int) Math.round(w / videoRatio);
    }
    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) video.getLayoutParams();
    if (lp.width != vw || lp.height != vh) { lp.width = vw; lp.height = vh; video.setLayoutParams(lp); }
  }
  void setStatus(String text, boolean isError) {
    boolean changed = !text.equals(playbackStatus); playbackStatus = text; error = isError;
    if (banner != null) banner.status.setText(digits.isEmpty() ? text : "Channel " + digits + "...");
    if (changed) {
      if (isError) Log.e(TAG, text); else Log.i(TAG, text);
      if (isError && banner != null) { banner.view.setVisibility(View.VISIBLE); h.removeCallbacks(hide); }
      else if (banner != null && text.startsWith("Buffering") && banner.view.getVisibility() != View.VISIBLE) showInfo();
    }
  }
  void updateBanner() {
    if (banner == null || channels == null) return;
    String title = titles != null && index < titles.length && titles[index] != null ? titles[index] : "Media";
    banner.update(channels[index], numbers[index], title, subs != null && index < subs.length ? subs[index] : "", live);
    banner.status.setText(digits.isEmpty() ? playbackStatus : "Channel " + digits + "...");
  }
  void showInfo() {
    if (banner == null) return;
    updateBanner(); banner.view.setVisibility(View.VISIBLE); h.removeCallbacks(hide);
    if (!error) h.postDelayed(hide, 4000);
  }
  void toggle() {
    if (mp == null) return;
    if (error) { tune(index); return; }
    userPaused = mp.isPlaying();
    if (userPaused) mp.pause(); else if (ready) mp.play();
    showInfo();
  }
  void digit(int value) {
    if (digits.length() >= 8) digits = "";
    digits += value; h.removeCallbacks(commitDigits); h.postDelayed(commitDigits, 2000); showInfo();
  }
  @Override public boolean onKeyDown(int key, KeyEvent event) {
    if (live && key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
      if (event.getRepeatCount() == 0) digit(key - KeyEvent.KEYCODE_0); return true;
    }
    if (live && key >= KeyEvent.KEYCODE_NUMPAD_0 && key <= KeyEvent.KEYCODE_NUMPAD_9) {
      if (event.getRepeatCount() == 0) digit(key - KeyEvent.KEYCODE_NUMPAD_0); return true;
    }
    switch (key) {
      case KeyEvent.KEYCODE_INFO: showInfo(); return true;
      case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
        if (event.getRepeatCount() == 0) {
          if (live && !digits.isEmpty()) { h.removeCallbacks(commitDigits); commitDigits.run(); }
          else if (live) showInfo(); else toggle();
        } return true;
      case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: if (event.getRepeatCount() == 0) toggle(); return true;
      case KeyEvent.KEYCODE_MEDIA_PLAY: if (mp != null) { if (error) tune(index); else { userPaused = false; if (ready) mp.play(); showInfo(); }} return true;
      case KeyEvent.KEYCODE_MEDIA_PAUSE: if (mp != null) { userPaused = true; mp.pause(); showInfo(); } return true;
      case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
        if (!live && mp != null) mp.setTime(mp.getTime() + 10000); showInfo(); return true;
      case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND:
        if (!live && mp != null) mp.setTime(Math.max(0, mp.getTime() - 10000)); showInfo(); return true;
      case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_MEDIA_NEXT: go(1); return true;
      case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: go(-1); return true;
      case KeyEvent.KEYCODE_DPAD_UP:
        if (!live || banner.view.getVisibility() != View.VISIBLE) go(1); return true;
      case KeyEvent.KEYCODE_DPAD_DOWN:
        if (!live || banner.view.getVisibility() != View.VISIBLE) go(-1); return true;
      case KeyEvent.KEYCODE_LAST_CHANNEL: if (live && event.getRepeatCount() == 0) previousChannel(); return true;
      case KeyEvent.KEYCODE_BUTTON_B: finish(); return true;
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
  @Override public void onBackPressed() {
    if (!live) { super.onBackPressed(); return; }
    long now = SystemClock.uptimeMillis();
    if (backAt != 0 && now - backAt <= 400) { h.removeCallbacks(leave); backAt = 0; previousChannel(); }
    else { backAt = now; h.removeCallbacks(leave); h.postDelayed(leave, 400); }
  }
  @Override public void onConfigurationChanged(Configuration config) {
    super.onConfigurationChanged(config);
    if (root != null && banner != null) {
      root.removeView(banner.view); banner = new PlayerBanner(this, root); showInfo(); resizeVideo();
    }
  }
  @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putInt("channel_index", index); out.putInt("previous_index", previous); }
  void closeDescriptor() { if (pfd != null) { try { pfd.close(); } catch (Exception ignored) {} pfd = null; }}
  @Override protected void onStop() {
    active = false; h.removeCallbacksAndMessages(null); digits = ""; backAt = 0;
    if (mp != null) { mp.pause(); mp.getVLCVout().detachViews(); }
    ready = false;
    if (!fixedTV && getRequestedOrientation() != initialOrientation) setRequestedOrientation(initialOrientation);
    super.onStop();
  }
  @Override protected void onDestroy() {
    destroyed = true; active = false; generation++; h.removeCallbacksAndMessages(null);
    if (current == this) current = null;
    if (mp != null) { mp.setEventListener(null); mp.stop(); mp.getVLCVout().removeCallback(this); mp.getVLCVout().detachViews(); mp.release(); }
    closeDescriptor();
    if (vlc != null) { PlayerLog.detach(vlc.getInstance()); vlc.release(); }
    if (!fixedTV && getRequestedOrientation() != initialOrientation) setRequestedOrientation(initialOrientation);
    super.onDestroy();
  }
}
