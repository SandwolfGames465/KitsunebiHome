package com.android.cts.kitsunebihome;

import android.content.Intent;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.*;
import android.widget.FrameLayout;
import java.util.List;

/** Draw feedback in the already-running guide window before preparing the full player handoff.
 * onDraw is an app drawing milestone, NOT evidence that the compositor presented a frame.
 * No logging, persistence, telemetry, playlist copies or native calls on the click path.
 */
final class GuideTuneFeedback {
  final MainActivity host;
  final PageRecord owner;
  final FrameLayout view;
  final PlayerBanner banner;
  volatile boolean cancelled;
  boolean drawn, handedOff;
  Thread worker;
  long requestedUptime = SystemClock.uptimeMillis(), drawnUptime;
  GuideTuneFeedback(final MainActivity host, final PageRecord owner, LiveData.Channel selected,
      final List<LiveData.Channel> full) {
    this.host = host; this.owner = owner;
    view = new FrameLayout(host) {
      @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!drawn && !cancelled) {
          drawn = true; drawnUptime = SystemClock.uptimeMillis();
          // A posted callback alone would not guarantee a draw happened first.
          post(new Runnable() { public void run() { prepare(full, selected); }});
        }
      }
    };
    view.setBackgroundColor(0xff000000);
    view.setOnTouchListener((v, event) -> true);
    banner = new PlayerBanner(host, view); banner.setLive(true);
    banner.number.setText(selected.number); banner.name.setText(selected.name);
    banner.status.setText("Tuning...");
    ((FrameLayout)host.getWindow().getDecorView().findViewById(android.R.id.content))
        .addView(view, new FrameLayout.LayoutParams(-1, -1));
  }
  boolean valid() { return !cancelled && host.guideTune == this && !host.isFinishing() && owner.active && owner.alive(); }
  void prepare(final List<LiveData.Channel> full, final LiveData.Channel selected) {
    if (!valid()) { cancel(); return; }
    worker = new Thread(new Runnable() { public void run() {
      final Intent intent;
      try { intent = payload(full, selected); }
      catch (RuntimeException ex) { host.runOnUiThread(() -> cancel()); return; }
      if (cancelled) return;
      host.runOnUiThread(new Runnable() { public void run() {
        if (!valid()) { cancel(); return; }
        try { handedOff = true; host.startActivity(intent); }
        catch (RuntimeException ex) { handedOff = false; cancel(); }
      }});
    }}, "guide-player-handoff");
    worker.setDaemon(true); worker.start();
  }
  Intent payload(List<LiveData.Channel> full, LiveData.Channel selected) {
    int n = full.size(), at = 0;
    String[] uris = new String[n], ids = new String[n], titles = new String[n], subs = new String[n];
    for (int k = 0; k < n; k++) {
      if (cancelled) throw new IllegalStateException("Cancelled");
      LiveData.Channel ch = full.get(k);
      uris[k] = ch.url; ids[k] = ch.id; titles[k] = ch.name;
      subs[k] = LiveData.nowNextText(host.getApplicationContext(), ch.id);
      if (ch == selected) at = k; // Preserve duplicate-id identity and unfiltered navigation order.
    }
    return new Intent(host, PlayerActivity.class).putExtra("uris", uris).putExtra("channel_ids", ids)
        .putExtra("titles", titles).putExtra("subs", subs).putExtra("index", at).putExtra("live", true);
  }
  boolean key(KeyEvent event) {
    int key = event.getKeyCode();
    if ((key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_BUTTON_B) && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) cancel();
    return true; // No duplicate OK launch, guide navigation or held-key activation underneath.
  }
  void cancel() {
    cancelled = true;
    if (view.getParent() instanceof ViewGroup) ((ViewGroup)view.getParent()).removeView(view);
    if (host.guideTune == this) host.guideTune = null;
  }
}
