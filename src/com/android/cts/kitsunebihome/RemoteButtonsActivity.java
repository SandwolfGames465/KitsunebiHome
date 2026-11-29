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
  final RemoteLearning.KeyTail fallbackTail = new RemoteLearning.KeyTail();
  LinearLayout list; String learnFor; TextView learnMsg;

  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    ScrollView sv = new ScrollView(this); sv.setBackgroundColor(DARK); sv.setFillViewport(true);
    list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(16), dp(20), dp(16), dp(20)); sv.addView(list);
    setContentView(sv); render();
  }
  @Override protected void onResume() { super.onResume(); render(); }
  @Override protected void onPause() { super.onPause(); RemoteLearning.cancel(); learnFor = null; }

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
    if (!svc) list.addView(txt("Limited learning without the accessibility service. Enable it for full remote-button learning.", 15, 0xffff8866));
    if (!svc) list.addView(btn("Open Accessibility settings", new View.OnClickListener() { public void onClick(View v) {
      try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable t) {} }}));
    for (int i = 0; i < RemoteMap.NAMES.length; i++) {
      final String n = RemoteMap.NAMES[i];
      LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(12), dp(10), dp(12), dp(10));
      GradientDrawable g = new GradientDrawable(); g.setColor(0x33000000); g.setCornerRadius(dp(8)); card.setBackground(g);
      card.addView(txt(RemoteMap.LABELS[i], 18, 0xffffffff));
      TextView h = txt(RemoteMap.HELP[i], 14, 0xffbbbbbb); h.setPadding(0, dp(2), 0, dp(6)); card.addView(h);
      final boolean on = RemoteMap.enabled(this, n);
      card.addView(txt("Key: " + RemoteMap.describe(this, n), 14, 0xffdddddd));
      LinearLayout row = new LinearLayout(this);
      row.addView(btn(on ? "Enabled: ON" : "Enabled: OFF", new View.OnClickListener() { public void onClick(View v) {
        if (!on && !RemoteMap.configured(RemoteButtonsActivity.this, n)) { Toast.makeText(RemoteButtonsActivity.this, "Learn a button first", Toast.LENGTH_SHORT).show(); return; }
        RemoteMap.setEnabled(RemoteButtonsActivity.this, n, !on); render(); }}));
      row.addView(btn("Learn", new View.OnClickListener() { public void onClick(View v) { beginLearn(n); }}));
      if (RemoteMap.DEF_CODE[i] != 0) row.addView(btn("Default", new View.OnClickListener() { public void onClick(View v) {
        RemoteMap.set(RemoteButtonsActivity.this, n, RemoteMap.DEF_ON[RemoteMap.idx(n)], RemoteMap.DEF_CODE[RemoteMap.idx(n)]); render(); }}));
      card.addView(row);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); list.addView(card, lp);
    }
    if (learnFor != null) {
      learnMsg = txt("Press the button to learn for " + RemoteMap.LABELS[RemoteMap.idx(learnFor)] + ". Back cancels.", 18, ORANGE);
      learnMsg.setPadding(0, dp(14), 0, dp(6)); list.addView(learnMsg);
      list.addView(btn("Cancel", new View.OnClickListener() { public void onClick(View v) { learnFor = null; RemoteLearning.cancel(); render(); }}));
    }
  }

  void beginLearn(String name) {
    learnFor = name;
    if (HomeKeyService.enabled(this)) RemoteLearning.begin(new RemoteLearning.Listener() {
      public void captured(KeyEvent event) { finishLearn(event); }
    });
    else RemoteLearning.cancel();
    render();
  }

  void finishLearn(KeyEvent e) {
    String name = learnFor;
    RemoteLearning.cancel(); learnFor = null;
    if (name == null) return;
    if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) {
      boolean saved = RemoteMap.learn(this, name, e);
      Toast.makeText(this, saved ? "Learned " + RemoteMap.describe(this, name) :
        "Could not save this button. Try again; Android must provide a key code or scan code.", Toast.LENGTH_LONG).show();
    }
    render();
  }

  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    if (fallbackTail.consume(e)) return true;
    // Enabled services capture before the system handles keys. Activity capture is
    // strictly a fallback; it cannot receive all remote/system buttons.
    if (learnFor == null || HomeKeyService.enabled(this)) return super.dispatchKeyEvent(e);
    if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
      fallbackTail.remember(e); finishLearn(e);
    }
    return true;
  }
}
