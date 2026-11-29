package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.videolan.libvlc.*;
import org.videolan.libvlc.interfaces.IVLCVout;
import java.util.*;

/** Fullscreen libVLC player for video, music, audiobooks and live TV. */
public class PlayerActivity extends Activity implements SurfaceHolder.Callback, MediaPlayer.EventListener {
  android.os.ParcelFileDescriptor pfd; LibVLC vlc; MediaPlayer mp; SurfaceView sv; TextView overlay; Handler h = new Handler(Looper.getMainLooper());
  String[] uris, titles, subs; int idx; boolean live; Runnable hide = new Runnable() { public void run() { overlay.setVisibility(View.GONE); }};
  boolean attached;
  static PlayerActivity current;
  static void stopCurrent() { PlayerActivity p = current; if (p != null) p.finish(); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b); current = this;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    uris = getIntent().getStringArrayExtra("uris"); titles = getIntent().getStringArrayExtra("titles"); subs = getIntent().getStringArrayExtra("subs");
    idx = getIntent().getIntExtra("index", 0); live = getIntent().getBooleanExtra("live", false);
    if (uris == null && getIntent().getData() != null && !"kitsunebi".equals(getIntent().getData().getScheme())) { uris = new String[]{getIntent().getData().toString()}; titles = new String[]{getIntent().getData().getLastPathSegment()}; }
    if (uris == null && getIntent().getData() != null && "kitsunebi".equals(getIntent().getData().getScheme())) {
      LiveData.loadCache(this); LiveData.Channel ch = LiveData.byId(getIntent().getData().getLastPathSegment());
      if (ch != null) { uris = new String[]{ch.url}; titles = new String[]{ch.name}; live = true; }
    }
    if (uris == null) { finish(); return; }
    FrameLayout f = new FrameLayout(this); f.setBackgroundColor(0xff000000);
    sv = new SurfaceView(this); f.addView(sv, new FrameLayout.LayoutParams(-1, -1));
    overlay = new TextView(this); overlay.setTextColor(0xffffffff); overlay.setBackgroundColor(0xaa000000); overlay.setPadding(32, 24, 32, 24); overlay.setTextSize(18);
    f.addView(overlay, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggle(); }});
    setContentView(f);
    ArrayList<String> o = new ArrayList<String>(); o.add("--network-caching=1500"); o.add("--audio-time-stretch");
    vlc = new LibVLC(this, o); mp = new MediaPlayer(vlc); mp.setEventListener(this);
    sv.getHolder().addCallback(this);
  }

  void start() {
    Media m;
    Uri cu = Uri.parse(uris[idx]);
    try { if (pfd != null) { try { pfd.close(); } catch (Exception x) {} pfd = null; }
      if ("content".equals(cu.getScheme())) { pfd = getContentResolver().openFileDescriptor(cu, "r"); m = new Media(vlc, pfd.getFileDescriptor()); } else m = new Media(vlc, cu);
    } catch (Exception ex) { m = new Media(vlc, cu); }
    mp.setMedia(m); m.release(); mp.play(); showInfo();
  }
  void showInfo() {
    String t = titles != null && idx < titles.length ? titles[idx] : uris[idx];
    String s = subs != null && idx < subs.length && subs[idx] != null ? "\n" + subs[idx] : "";
    overlay.setText(t + s); overlay.setVisibility(View.VISIBLE); h.removeCallbacks(hide); h.postDelayed(hide, 4000);
  }
  void toggle() { if (mp.isPlaying()) mp.pause(); else mp.play(); showInfo(); }
  void go(int d) { int n = idx + d; if (n < 0 || n >= uris.length) return; idx = n; start(); }

  @Override public void surfaceCreated(SurfaceHolder holder) {
    IVLCVout v = mp.getVLCVout(); if (!attached) { v.setVideoView(sv); v.attachViews(); attached = true; }
    start();
  }
  @Override public void surfaceChanged(SurfaceHolder holder, int fm, int w, int hh) { mp.getVLCVout().setWindowSize(w, hh); }
  @Override public void surfaceDestroyed(SurfaceHolder holder) {}

  @Override public void onEvent(MediaPlayer.Event e) {
    if (e.type == MediaPlayer.Event.EndReached) { if (idx + 1 < uris.length) h.post(new Runnable() { public void run() { go(1); }}); else finish(); }
  }

  @Override public boolean onKeyDown(int k, KeyEvent e) {
    switch (k) {
      case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: toggle(); return true;
      case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: if (!live) mp.setTime(mp.getTime() + 10000); showInfo(); return true;
      case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND: if (!live) mp.setTime(Math.max(0, mp.getTime() - 10000)); showInfo(); return true;
      case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_MEDIA_NEXT: go(1); return true;
      case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: go(-1); return true;
      case KeyEvent.KEYCODE_BUTTON_B: finish(); return true;
    }
    return super.onKeyDown(k, e);
  }

  @Override protected void onStop() { super.onStop(); if (mp != null) mp.pause(); }
  @Override protected void onDestroy() {
    super.onDestroy(); if (current == this) current = null; h.removeCallbacksAndMessages(null);
    if (mp != null) { mp.stop(); try { mp.getVLCVout().detachViews(); } catch (Exception e) {} mp.release(); }
    if (vlc != null) vlc.release();
  }
}
