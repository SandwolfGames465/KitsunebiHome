package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Gear-key OSD drawn over the current app. Only used when the user granted "Display over other apps". */
final class GlobalOsd {
  static final String EXTRA_SECTION = "openOsdSection";
  /** Sections MainActivity may open from this overlay. Anything else is ignored. */
  static final String[] SECTIONS = {"kitsunebi", "getMoreApps", "appsOrder", "updater", "general", "inputs", "amlogic", "captions", "tabs", "live", "libraries", "files", "softmod", "accessibility"};

  private static GlobalOsd current;
  private static long returnGeneration;
  private boolean softmod; private int shownType; private WindowManager.LayoutParams params;
  static View panelForTest() { return current == null ? null : current.panel; }
  static WindowManager.LayoutParams paramsForTest() { return current == null ? null : current.params; }
  private final Context ctx; private final WindowManager wm; private Panel panel; private boolean closed;

  static boolean visible() { return current != null && !current.closed; }
  static boolean allowedSection(String s) { for (String a : SECTIONS) if (a.equals(s)) return true; return false; }

  static boolean canDraw(Context c) {
    try {
      if (Build.VERSION.SDK_INT >= 23) return Settings.canDrawOverlays(c);
      return c.checkPermission(android.Manifest.permission.SYSTEM_ALERT_WINDOW, android.os.Process.myPid(), android.os.Process.myUid()) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    } catch (RuntimeException t) { return false; }
  }
  static int overlayType() {
    return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
  }

  /** True if the overlay is now showing (or already showing). False means it failed closed (a message was shown); there is no launcher fallback. */
  static boolean open(Context c) {
    if (visible()) return revalidate(c);
    c = OsdWindow.host(c);
    if (OsdWindow.type(c) == OsdWindow.NONE) { OsdWindow.fail(c, "gear key: no overlay type (no SAW grant, no connected service)"); return false; }
    if (locked(c)) return false;
    GlobalOsd o = new GlobalOsd(c);
    if (!o.show()) return false;
    current = o;
    LauncherProbe.get(o.ctx).pulse(LauncherProbe.OSD, o.panel, 230);
    return true;
  }
  static boolean locked(Context c) {
    try { android.app.KeyguardManager k = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE); return k != null && k.isKeyguardLocked(); }
    catch (RuntimeException e) { return true; }
  }
  /** Called on every key event while visible: closes if permission was revoked, the keyguard is up, or the grant changed. */
  static boolean revalidate(Context c) {
    OsdDialog.revalidateAll();
    if (current == null) return false;
    if (OsdWindow.type(current.ctx) != current.shownType || locked(c) || (current.softmod != SoftmodSettings.granted(c))) { current.close(); return false; }
    return true;
  }
  static void dismiss() { returnGeneration++; if (current != null) current.close(); }

  private GlobalOsd(Context c) { ctx = c; wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE); }

  /** Blank rows of space kept between the last entry and Close. */
  static final int BLANK_ROWS = 1;
  /** Approved total is six rows: four action entries (System, Kitsunebi, Softmod, Accessibility), one blank row, and Close. Reserved now so the card does not resize when Accessibility lands; without the Softmod grant the extra space stays blank. */
  static final int ACTION_SLOTS = 4;
  /** OsdDialog.styledRow minimum height in dp. */
  static final int OSD_ROW_DP = 52;
  static int cardWidth(Context c) {
    android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
    return Math.min((int)(440 * m.density), (int)(m.widthPixels * 0.92f));
  }
  /** The old fixed size is now only the ceiling, so small windows clamp as before. */
  static int cardMaxHeight(Context c) {
    android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
    return Math.min((int)(560 * m.density), (int)(m.heightPixels * 0.85f));
  }
  /** Title, padding and six row footprints (entries, blank, Close), measured at the card width, never above the ceiling. */
  static int cardHeight(Context c, View card) {
    card.measure(View.MeasureSpec.makeMeasureSpec(cardWidth(c), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    return Math.min(card.getMeasuredHeight(), cardMaxHeight(c));
  }

  private boolean show() {
    try {
      float d = ctx.getResources().getDisplayMetrics().density;
      android.util.DisplayMetrics m = ctx.getResources().getDisplayMetrics();
      panel = new Panel(ctx);
      panel.setOrientation(LinearLayout.VERTICAL);
      int p = (int)(12 * d); panel.setPadding(p, p, p, p);
      GradientDrawable bg = new GradientDrawable(); bg.setColor(0xe6172332); bg.setCornerRadius(18 * d); bg.setStroke((int)(2 * d), OsdDialog.ORANGE);
      panel.setBackground(bg);
      TextView title = new TextView(ctx); title.setText("Control Panel"); title.setTextSize(22); title.setTextColor(OsdDialog.ORANGE);
      title.setPadding((int)(16 * d), (int)(16 * d), (int)(16 * d), (int)(20 * d)); panel.addView(title);
      ScrollView scroll = new ScrollView(ctx); LinearLayout body = new LinearLayout(ctx); body.setOrientation(LinearLayout.VERTICAL);
      scroll.addView(body); panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
      softmod = SoftmodSettings.granted(ctx);
      java.util.List<LauncherControls.MenuEntry> entries = LauncherControls.topLevelModel(ctx);
      for (LauncherControls.MenuEntry e : entries) item(body, e.label, e.section, "system".equals(e.section) ? new Intent(Settings.ACTION_SETTINGS) : null);
      // The card is sized to its content, not the screen: six rows total: four action slots, one blank row, then Close.
      body.setMinimumHeight(Math.max(entries.size() + BLANK_ROWS, ACTION_SLOTS + BLANK_ROWS) * (int)(OSD_ROW_DP * d + 0.5f));
      TextView close = OsdDialog.styledRow(ctx, "Close menu");
      close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { GlobalOsd.dismiss(); OsdDialog.dismissAll(); }});
      panel.addView(close, new LinearLayout.LayoutParams(-1, -2));
      int w = cardWidth(ctx), h = cardHeight(ctx, panel);
      WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h, OsdWindow.type(ctx),
        WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT);
      lp.dimAmount = 0.5f; lp.gravity = Gravity.CENTER;
      params = lp; shownType = lp.type; wm.addView(panel, lp);
      panel.attached = true;
      body.getChildAt(0).requestFocus();
      return true;
    } catch (SecurityException | WindowManager.BadTokenException | IllegalStateException | IllegalArgumentException t) {
      close(); OsdWindow.fail(ctx, "overlay add failed: " + t); return false;
    }
  }

  private void item(LinearLayout body, String label, final String section, final Intent system) {
    TextView t = OsdDialog.styledRow(ctx, label);
    if("updater".equals(section)||"kitsunebi".equals(section))UpdaterBadge.bindEntry(t,label);
    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      close();
      try {
        Intent i;
        if (system != null) i = new Intent(system);
        else if (allowedSection(section)) {
          final long token = returnGeneration;
          OsdDialog.withParent(new Runnable() { public void run() {
            if (token == returnGeneration && OsdWindow.available(ctx) && !locked(ctx)) GlobalOsd.open(ctx);
          } }, new Runnable() { public void run() { LauncherControls.open(ctx, section); } });
          return;
        }
        else return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
      } catch (RuntimeException ex) {
        try { android.widget.Toast.makeText(ctx, "Could not open that screen", android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {}
      }
    }});
    body.addView(t, new LinearLayout.LayoutParams(-1, -2));
  }

  void close() {
    if (closed) return;
    closed = true;
    if (current == this) current = null;
    try { if (panel != null && panel.attached) wm.removeView(panel); } catch (RuntimeException ignored) {}
    if (panel != null) panel.attached = false;
    panel = null;
  }

  /** Root view: Back/B/Escape close it on key up, down is swallowed so no tail leaks to the app below. */
  static final class Panel extends LinearLayout {
    boolean attached, backDown;
    Panel(Context c) { super(c); }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
      LauncherProbe.get(getContext()).overlayInput(this, e.getActionMasked());
      return super.dispatchTouchEvent(e);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
      LauncherProbe.get(getContext()).pulse(LauncherProbe.OSD, this, 220);
      int k = e.getKeyCode();
      if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_ESCAPE) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) backDown = true;
        if (e.getAction() == KeyEvent.ACTION_UP) {
          boolean close = backDown && !e.isCanceled(); backDown = false;
          if (close && current != null) { returnGeneration++; current.close(); }
        }
        return true;
      }
      return super.dispatchKeyEvent(e);
    }
    @Override protected void onDetachedFromWindow() { LauncherProbe.get(getContext()).stop(this); super.onDetachedFromWindow(); attached = false; if (current != null && current.panel == this) { current.closed = true; current = null; } }
  }
}
