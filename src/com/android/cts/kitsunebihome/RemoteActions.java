package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

/** The same action routing for the optional service and foreground activities. */
final class RemoteActions {
  static PlayerActivity player() {
    PlayerActivity p = PlayerActivity.current;
    return p != null && p.active && !p.destroyed ? p : null;
  }
  static android.app.Activity optionsActivity() {
    PlayerActivity p = player();
    if (p != null && p.hasWindowFocus()) return p;
    MainActivity a = MainActivity.foreground;
    return a != null && a.hasWindowFocus() ? a : null;
  }
  static boolean canHandle(Context c, String action) {
    if (action == null || action.equals("system")) return false;
    if (RemoteAppActions.packageName(action) != null) return RemoteAppActions.launchIntent(c, action) != null;
    if (action.equals("options")) return optionsActivity() != null;
    PlayerActivity p = player();
    if (p == null && RemoteControl.allowed(action) && RemoteControl.playerAvailable(c, action)) return true;
    if ((action.equals("channel_up") || action.equals("channel_down") || action.equals("rewind") || action.equals("fast_forward"))
        && p == null && GuidePager.current() != null) return true;
    if (action.equals("channel_up") || action.equals("channel_down")) return p != null && p.live;
    if (action.equals("info") || action.equals("play_pause") || action.equals("rewind") || action.equals("fast_forward")) return p != null;
    return action.equals("home") || action.equals("settings") || action.equals("guide") || action.equals("inputs");
  }
  static void run(Context c, String action) {
    if (action == null) return;
    if (RemoteAppActions.packageName(action) != null) {
      RemoteAppActions.launch(c, action);
      return;
    }
    // A mapped TV key reaches this path before MainActivity.onKeyDown.
    // With no playlist it must not dismiss controls, switch apps or stop playback.
    if (action.equals("guide") && !TabState.detectLiveTv(c)) {
      android.widget.Toast.makeText(c, "Configure a playlist in Control Panel / Live TV Settings", android.widget.Toast.LENGTH_SHORT).show();
      return;
    }
    if (action.equals("options")) {
      android.app.Activity a = optionsActivity();
      if (a != null) {
        android.view.View focused = a.getCurrentFocus();
        if (focused != null) focused.performLongClick();
        else if (a instanceof PlayerActivity) ((PlayerActivity)a).root.performLongClick();
      }
      return;
    }
    PlayerActivity p = player();
    if (p != null) {
      if (action.equals("channel_up")) { if (p.live) p.go(1); return; }
      if (action.equals("channel_down")) { if (p.live) p.go(-1); return; }
      if (action.equals("info")) { p.showInfo(); return; }
      if (action.equals("play_pause")) { p.toggle(); return; }
      if (action.equals("rewind") || action.equals("fast_forward")) {
        if (!p.live && p.mp != null) p.mp.setTime(Math.max(0, p.mp.getTime() + (action.equals("rewind") ? -10000 : 10000)));
        p.showInfo(); return;
      }
    }
    if (p == null && RemoteControl.allowed(action) && RemoteControl.send(c, action)) return;
    GuidePager guide = GuidePager.current();
    if (guide != null && (action.equals("channel_up") || action.equals("channel_down") || action.equals("rewind") || action.equals("fast_forward"))) {
      guide.page(action.equals("channel_up") || action.equals("rewind") ? -1 : 1); return;
    }
    if (!canHandle(c, action)) return;
    if (action.equals("settings")) { OsdWindow.open(c); return; }
    if (!action.equals("settings")) GlobalOsd.dismiss();
    MainActivity foreground = MainActivity.foreground;
    if (action.equals("guide") && foreground != null && !foreground.isFinishing() && !foreground.isDestroyed()) {
      // Use the same reload-and-select path without restarting the visible launcher.
      foreground.onKeyDown(KeyEvent.KEYCODE_GUIDE, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_GUIDE));
      PlayerActivity.stopCurrent(c);
      return;
    }
    Intent i = new Intent(c, MainActivity.class);
    if (action.equals("guide")) i.putExtra("openTab", "livetv");
    else if (action.equals("inputs")) i.putExtra("showInputs", true);
    else if (action.equals("settings")) i.putExtra("showOsd", true);
    else i.putExtra("goHome", true);
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    c.startActivity(i);
    if (action.equals("home") || action.equals("guide")) PlayerActivity.stopCurrent(c);
  }
  static boolean dispatch(Context c, KeyEvent event) {
    String action = RemoteMap.actionFor(c,event);
    if (!canHandle(c, action)) return false;
    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) run(c,action);
    return true;
  }
}
