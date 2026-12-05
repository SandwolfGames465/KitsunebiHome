package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Simple "Remote buttons" screen: enable each mapping and learn its key by pressing it. */
final class RemoteButtonsMenu extends android.content.ContextWrapper {
  OsdDialog dialog;
  // First-run learning is an explicit Activity page, never an OSD permission fallback.
  Activity pageHost;
  android.app.AlertDialog pageChoice;
  int miniStep = -1;
  KeyEvent miniLeft;
  static RemoteButtonsMenu page(Activity host) { return page(host, null); }
  static RemoteButtonsMenu page(Activity host, Bundle state) {
    RemoteButtonsMenu menu = new RemoteButtonsMenu(host); menu.pageHost = host;
    menu.list = new LinearLayout(menu); menu.list.setOrientation(LinearLayout.VERTICAL);
    menu.list.setPadding(menu.dp(16), menu.dp(20), menu.dp(16), menu.dp(20));
    host.setContentView(OsdDialog.page(host, menu.list, 560));
    if (CompactClass.is(host)) menu.startMini(state); else menu.render();
    return menu;
  }
  void closePage() {
    RemoteLearning.cancel(); learnFor = null;
    if (pageChoice != null) { pageChoice.dismiss(); pageChoice = null; }
  }
  void choices(final String title, final String[] labels,
      final android.content.DialogInterface.OnClickListener selected) {
    Runnable show = new Runnable() { public void run() {
      if (pageHost != null) pageChoice = new android.app.AlertDialog.Builder(pageHost).setTitle(title)
        .setItems(labels, selected).setNegativeButton("Cancel", null).show();
      else new OsdDialog.Builder(RemoteButtonsMenu.this).setTitle(title)
        .setItems(labels, selected).setNegativeButton("Cancel", null).show();
    }};
    if (dialog != null) dialog.childAction(show); else show.run();
  }
  RemoteButtonsMenu(android.content.Context c) { super(c); }
  static void show(android.content.Context c) { new RemoteButtonsMenu(c).open(); }
  static int ORANGE = Accent.ORANGE; static final int DARK = 0xff232f3e;
  final RemoteLearning.KeyTail fallbackTail = new RemoteLearning.KeyTail();
  LinearLayout list; String learnFor; TextView learnMsg;

  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  void open() {
    list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(16), dp(20), dp(16), dp(20));
    dialog = new OsdDialog(this) {
      @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (RemoteButtonsMenu.this.captureKey(e)) return true;
        return super.dispatchKeyEvent(e);
      }
      @Override public void dismiss() {
        RemoteLearning.cancel(); learnFor = null; super.dismiss();
      }
    };
    dialog.setContentView(OsdDialog.page(this, list, 560)); render(); dialog.show();
  }


  TextView btn(String label, View.OnClickListener c) {
    TextView t = new TextView(this); t.setText(label); t.setTextColor(ORANGE); t.setTextSize(16); t.setPadding(dp(14), dp(10), dp(14), dp(10));
    t.setFocusable(true); t.setClickable(true); t.setOnClickListener(c);
    StateListDrawable sl = new StateListDrawable(); GradientDrawable f = new GradientDrawable(); f.setColor(Accent.fill(0x33)); f.setStroke(dp(2), ORANGE); f.setCornerRadius(dp(8));
    sl.addState(new int[]{android.R.attr.state_focused}, f); sl.addState(new int[]{}, new ColorDrawable(0)); t.setBackground(sl); return t;
  }
  TextView txt(String s, int size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }

  void render() {
    View focused = list.findFocus();
    render(focused != null && focused.getTag() instanceof String ? (String) focused.getTag() : null);
  }

  void render(String restore) {
    if (miniStep >= 0) { renderMini(); return; }
    list.removeAllViews();
    list.addView(txt("Remote buttons", 26, 0xffffffff));
    if (pageHost != null) list.addView(btn("Done", new View.OnClickListener() {
      public void onClick(View v) { closePage(); pageHost.finish(); }
    }));
    TextView intro = txt("Pick an action, learn its key, then enable it. Menu means item options (hold / Start); gear 83 means OSD. Input/star, Free TV and app shortcuts stay unmapped until you choose. Use the accessibility service for system keys and mouse mode. Fire TV can reserve app shortcut keys; only keys Android delivers can be learned or remapped.", 15, 0xffdddddd);
    intro.setPadding(0, dp(6), 0, dp(8)); list.addView(intro);
    boolean svc = HomeKeyService.enabled(this);
    final android.content.SharedPreferences cursorPrefs = getSharedPreferences("k", android.content.Context.MODE_MULTI_PROCESS);
    final boolean xboxCursor = cursorPrefs.getBoolean("xboxCursor", false);
    list.addView(txt("Touch cursor: Center or A taps. Hold still for a touch long-press; hold and move for touch drag. Android 8+ follows live. Android 7 replays the drag when released. Android 5/6 cannot inject accessibility gestures.",14,0xffbbbbbb));
    list.addView(btn("Xbox right-stick cursor: " + (xboxCursor ? "ON" : "OFF"), new View.OnClickListener() { public void onClick(View v) {
      cursorPrefs.edit().putBoolean("xboxCursor", !xboxCursor).apply(); render();
    }}));
    list.addView(txt(android.os.Build.VERSION.SDK_INT >= 34 ?
      "Android 14+ global capture outside games, with this service enabled. Microsoft Xbox controllers only. While active Android diverts ALL joystick axes, including left stick and other pads; no per-axis pass-through exists. Games and unknown foreground apps release capture. Apps/Games overrides also apply." :
      "Global joystick input is unavailable before Android 14. With the service enabled, right-stick cursor works only while Kitsunebi itself has focus (Android 7+). Other apps keep their joystick input.",14,0xffbbbbbb));
    list.addView(txt("Service: " + (svc ? "ON" : "OFF"), 16, svc ? 0xff66dd66 : 0xffff8866));
    if (!svc) list.addView(txt("Limited learning without the accessibility service. Enable it for full remote-button learning.", 15, 0xffff8866));
    if (!svc) list.addView(btn("Open Accessibility settings", new View.OnClickListener() { public void onClick(View v) {
      try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) {} }}));
    list.addView(btn("Remote artwork: " + RemoteProfiles.label(this), new View.OnClickListener() { public void onClick(View v) {
      choices("Remote artwork", RemoteProfiles.labels(),
        new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d,int which) {
          RemoteProfiles.select(RemoteButtonsMenu.this,RemoteProfiles.ids()[which]); render();
        }});
    }}));
    list.addView(txt("Artwork does not change learned keys. Choose older Onn manually when needed.",14,0xffbbbbbb));
    if (CompactClass.is(this)) list.addView(btn("Learn flip softkeys", new View.OnClickListener() {
      public void onClick(View v) { startMini(null); }
    }));
    String controllerLegend = ControllerHints.legend(LastInput.kind(this));
    if (!controllerLegend.isEmpty()) list.addView(txt(controllerLegend,14,0xffbbbbbb));
    learnMsg = null;
    for (int i = 0; i < RemoteMap.NAMES.length; i++) {
      final String n = RemoteMap.NAMES[i];
      LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(12), dp(10), dp(12), dp(10));
      GradientDrawable g = new GradientDrawable(); g.setColor(0x33000000); g.setCornerRadius(dp(8)); card.setBackground(g);
      TextView label = txt(RemoteMap.LABELS[i],18,0xffffffff);
      if (!RemoteProfiles.glyph(this,n).isEmpty()) {
        label.setCompoundDrawables(RemoteProfiles.drawable(this,n,Accent.get()),null,null,null);
        label.setCompoundDrawablePadding(dp(8));
      }
      card.addView(label);
      TextView h = txt(RemoteMap.HELP[i], 14, 0xffbbbbbb); h.setPadding(0, dp(2), 0, dp(6)); card.addView(h);
      final boolean on = RemoteMap.enabled(this, n);
      card.addView(txt("Key: " + RemoteMap.describe(this, n), 14, 0xffdddddd));
      TextView action = btn("Action: " + RemoteMap.actionLabel(this,n), new View.OnClickListener() { public void onClick(View v) {
        choices("Button action", RemoteMap.ACTION_LABELS,
          new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d,int which) {
            if ("choose_app".equals(RemoteMap.ACTIONS[which])) {
              pickApp(n);
            } else { RemoteMap.setAction(RemoteButtonsMenu.this,n,RemoteMap.ACTIONS[which]); render(); }
          }});
      }}); action.setTag(n + "/action"); card.addView(action);
      LinearLayout row = new LinearLayout(this);
      TextView enabled = btn(on ? "Enabled: ON" : "Enabled: OFF", new View.OnClickListener() { public void onClick(View v) {
        if (!on && !RemoteMap.configured(RemoteButtonsMenu.this, n)) { Toast.makeText(RemoteButtonsMenu.this, "Learn a button first", Toast.LENGTH_SHORT).show(); return; }
        RemoteMap.setEnabled(RemoteButtonsMenu.this, n, !on); render(n + "/enabled"); }});
      enabled.setTag(n + "/enabled"); row.addView(enabled);
      TextView learn = btn(n.equals(learnFor) ? "Cancel learning" : "Learn", new View.OnClickListener() {
        public void onClick(View v) {
          if (n.equals(learnFor)) { learnFor = null; RemoteLearning.cancel(); render(n + "/learn"); }
          else beginLearn(n);
        }
      });
      learn.setTag(n + "/learn"); row.addView(learn);
      if (RemoteMap.DEF_CODE[i] != 0) row.addView(btn("Default", new View.OnClickListener() { public void onClick(View v) {
        RemoteMap.set(RemoteButtonsMenu.this, n, RemoteMap.DEF_ON[RemoteMap.idx(n)], RemoteMap.DEF_CODE[RemoteMap.idx(n)]); render(); }}));
      card.addView(row);
      if (n.equals(learnFor)) {
        learnMsg = txt("Press the button for " + RemoteMap.LABELS[i] +
          ("back".equals(n) ? ". Use Cancel to stop." : ". Back cancels."), 18, ORANGE);
        card.addView(learnMsg);
      }
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10); list.addView(card, lp);
    }
    final View target = restore == null ? null : list.findViewWithTag(restore);
    if (target != null) {
      target.requestFocus();
      final View reveal = learnMsg != null && restore.equals(learnFor + "/learn") ? learnMsg : target;
      list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
        public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
          list.removeOnLayoutChangeListener(this);
          if (!target.isFocused() || target.getParent() == null || reveal.getParent() == null) return;
          if (reveal == target) {
            target.requestRectangleOnScreen(new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight()), true);
          } else {
            View card = (View) reveal.getParent();
            View row = (View) target.getParent();
            card.requestRectangleOnScreen(new android.graphics.Rect(0, row.getTop(), card.getWidth(), reveal.getBottom()), true);
          }
        }
      });
    }
  }

  void startMini(Bundle state) {
    RemoteLearning.cancel(); learnFor = null; miniLeft = null; miniStep = 0;
    if (state != null && state.containsKey("flip.step")) {
      miniStep = state.getInt("flip.step", 0);
      miniLeft = state.getParcelable("flip.left");
      if (miniStep < 0 || miniStep > 2 || (miniStep == 1 && miniLeft == null)) miniStep = 0;
    }
    renderMini(); armMini();
  }
  void saveMini(Bundle out) {
    if (miniStep >= 0) { out.putInt("flip.step", miniStep); out.putParcelable("flip.left", miniLeft); }
  }
  void armMini() {
    if (miniStep < 0 || miniStep >= 2) return;
    if (OsdWindow.service() != null) RemoteLearning.begin(new RemoteLearning.Listener() {
      public void captured(KeyEvent e) { captureMini(e); }
      public boolean accepts(KeyEvent e) { return miniKey(e); }
    });
  }
  void renderMini() {
    list.removeAllViews();
    list.addView(txt("Flip softkeys", 24, 0xffffffff));
    list.addView(txt(miniStep == 0 ? "Press LEFT softkey" : miniStep == 1 ? "Press RIGHT softkey" : "Softkeys learned", 18, ORANGE));
    list.addView(btn(miniStep < 2 ? "Skip" : "Done", new View.OnClickListener() {
      public void onClick(View v) {
        RemoteLearning.cancel(); miniStep = -1; miniLeft = null;
        if (pageHost != null) pageHost.finish(); else render();
      }
    }));
  }
  static boolean miniKey(KeyEvent e) {
    int code = e.getKeyCode();
    return code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_DPAD_CENTER &&
        code != KeyEvent.KEYCODE_ENTER && !(code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT);
  }
  void captureMini(KeyEvent e) {
    if (miniStep < 0 || miniStep >= 2 || !CompactKeyMap.usable(e)) { armMini(); return; }
    if (miniStep == 0) { miniLeft = new KeyEvent(e); miniStep = 1; }
    else if (CompactKeyMap.save(this, miniLeft, e)) miniStep = 2;
    renderMini(); armMini();
  }

  void pickApp(final String name) {
    final java.util.List<RemoteAppActions.App> apps = RemoteAppActions.apps(this);
    if (apps.isEmpty()) {
      Toast.makeText(this, "No launchable installed apps found", Toast.LENGTH_LONG).show();
      return;
    }
    String[] labels = new String[apps.size()];
    for (int i=0; i<labels.length; i++) labels[i] = apps.get(i).label + "\n" + apps.get(i).packageName;
    choices("Open installed app", labels, new android.content.DialogInterface.OnClickListener() {
        public void onClick(android.content.DialogInterface d, int which) {
          // Selecting an app never learns, enables, or replaces the physical binding.
          RemoteMap.setAction(RemoteButtonsMenu.this, name, RemoteAppActions.action(apps.get(which).packageName));
          render();
        }
      });
  }

  void beginLearn(String name) {
    learnFor = name;
    if (OsdWindow.service() != null) RemoteLearning.begin(new RemoteLearning.Listener() {
      public void captured(KeyEvent event) { finishLearn(event); }
    });
    else RemoteLearning.cancel();
    render(name + "/learn");
  }

  void finishLearn(KeyEvent e) {
    String name = learnFor;
    RemoteLearning.cancel(); learnFor = null;
    if (name == null) return;
    if (e.getKeyCode() != KeyEvent.KEYCODE_BACK || "back".equals(name)) {
      boolean saved = RemoteMap.learn(this, name, e);
      Toast.makeText(this, saved ? "Learned " + RemoteMap.describe(this, name) :
        "Could not save this button. Try again; Android must provide a key code or scan code.", Toast.LENGTH_LONG).show();
    }
    render(name + "/learn");
  }

  boolean captureKey(KeyEvent e) {
    LastInput.note(this, e);
    if (fallbackTail.consume(e)) return true;
    if (miniStep >= 0 && miniStep < 2) {
      if (!miniKey(e)) return false;
      if (OsdWindow.service() != null) return false;
      if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
        fallbackTail.remember(e); captureMini(e);
      }
      return true;
    }
    // Enabled services capture before the system handles keys. Activity capture is
    // strictly a fallback; it cannot receive all remote/system buttons.
    if (learnFor == null || OsdWindow.service() != null) return false;
    if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
      fallbackTail.remember(e); finishLearn(e);
    }
    return true;
  }

}
