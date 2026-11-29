package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Simple "Remote buttons" screen: enable each mapping and learn its key by pressing it. */
public class RemoteButtonsActivity extends Activity {
  static final int ORANGE = 0xffff9900, DARK = 0xff232f3e;
  LinearLayout list; String learnFor; TextView learnMsg;

  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    ScrollView sv = new ScrollView(this); sv.setBackgroundColor(DARK); sv.setFillViewport(true);
    list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(16), dp(20), dp(16), dp(20)); sv.addView(list);
    setContentView(sv); render();
  }
  @Override protected void onResume() { super.onResume(); render(); }
  @Override protected void onPause() { super.onPause(); RemoteMap.learning = false; learnFor = null; }

  TextView btn(String label, View.OnClickListener c) {
    TextView t = new TextView(this); t.setText(label); t.setTextColor(ORANGE); t.setTextSize(16); t.setPadding(dp(14), dp(10), dp(14), dp(10));
    t.setFocusable(true); t.setClickable(true); t.setOnClickListener(c);
    StateListDrawable sl = new StateListDrawable(); GradientDrawable f = new GradientDrawable(); f.setColor(0x33ff9900); f.setStroke(dp(2), ORANGE); f.setCornerRadius(dp(8));
    sl.addState(new int[]{android.R.attr.state_focused}, f); sl.addState(new int[]{}, new ColorDrawable(0)); t.setBackground(sl); return t;
  }
  TextView txt(String s, int size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }

  void render() {
    list.removeAllViews();
    list.addView(txt("Remote buttons", 26, 0xffffffff));
    TextView intro = txt("These buttons are handled by the Kitsunebi Home button accessibility service, which has to be turned on in Settings > Accessibility. Each mapping is off by default except Home. Pick Learn, then press the button on your remote. Unmapped buttons work normally.", 15, 0xffdddddd);
    intro.setPadding(0, dp(6), 0, dp(8)); list.addView(intro);
    boolean svc = HomeKeyService.enabled(this);
    list.addView(txt("Service: " + (svc ? "ON" : "OFF"), 16, svc ? 0xff66dd66 : 0xffff8866));
    if (!svc) list.addView(btn("Open Accessibility settings", new View.OnClickListener() { public void onClick(View v) {
      try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable t) {} }}));
    for (int i = 0; i < RemoteMap.NAMES.length; i++) {
      final String n = RemoteMap.NAMES[i];
      LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(12), dp(10), dp(12), dp(10));
      GradientDrawable g = new GradientDrawable(); g.setColor(0x33000000); g.setCornerRadius(dp(8)); card.setBackground(g);
      card.addView(txt(RemoteMap.LABELS[i], 18, 0xffffffff));
      TextView h = txt(RemoteMap.HELP[i], 14, 0xffbbbbbb); h.setPadding(0, dp(2), 0, dp(6)); card.addView(h);
      final boolean on = RemoteMap.enabled(this, n); final int code = RemoteMap.code(this, n);
      card.addView(txt("Key: " + (code == 0 ? "not set" : KeyEvent.keyCodeToString(code) + " (" + code + ")"), 14, 0xffdddddd));
      LinearLayout row = new LinearLayout(this);
      row.addView(btn(on ? "Enabled: ON" : "Enabled: OFF", new View.OnClickListener() { public void onClick(View v) {
        if (!on && RemoteMap.code(RemoteButtonsActivity.this, n) == 0) { Toast.makeText(RemoteButtonsActivity.this, "Learn a button first", Toast.LENGTH_SHORT).show(); return; }
        RemoteMap.set(RemoteButtonsActivity.this, n, !on, RemoteMap.code(RemoteButtonsActivity.this, n)); render(); }}));
      row.addView(btn("Learn", new View.OnClickListener() { public void onClick(View v) { learnFor = n; RemoteMap.learning = true; render(); }}));
      if (RemoteMap.DEF_CODE[i] != 0) row.addView(btn("Default", new View.OnClickListener() { public void onClick(View v) {
        RemoteMap.set(RemoteButtonsActivity.this, n, RemoteMap.DEF_ON[RemoteMap.idx(n)], RemoteMap.DEF_CODE[RemoteMap.idx(n)]); render(); }}));
      card.addView(row);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); list.addView(card, lp);
    }
    if (learnFor != null) {
      learnMsg = txt("Press the button to learn for " + RemoteMap.LABELS[RemoteMap.idx(learnFor)] + ". Back cancels.", 18, ORANGE);
      learnMsg.setPadding(0, dp(14), 0, dp(6)); list.addView(learnMsg);
      list.addView(btn("Cancel", new View.OnClickListener() { public void onClick(View v) { learnFor = null; RemoteMap.learning = false; render(); }}));
    }
  }

  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    if (learnFor == null) return super.dispatchKeyEvent(e);
    if (e.getAction() == KeyEvent.ACTION_UP) {
      int k = e.getKeyCode();
      if (k == KeyEvent.KEYCODE_BACK) { learnFor = null; RemoteMap.learning = false; render(); return true; }
      if (k == KeyEvent.KEYCODE_UNKNOWN) { Toast.makeText(this, "Android gave no keycode for that button (scan code " + e.getScanCode() + ")", Toast.LENGTH_LONG).show(); return true; }
      for (String o : RemoteMap.NAMES) if (!o.equals(learnFor) && RemoteMap.code(this, o) == k) RemoteMap.set(this, o, false, 0);
      RemoteMap.set(this, learnFor, RemoteMap.enabled(this, learnFor), k);
      Toast.makeText(this, "Learned " + KeyEvent.keyCodeToString(k) + " (" + k + ")", Toast.LENGTH_SHORT).show();
      learnFor = null; RemoteMap.learning = false; render();
    }
    return true;
  }
}
