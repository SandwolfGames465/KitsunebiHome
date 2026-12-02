package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shared orange framed OSD dialog. Drop-in for the AlertDialog.Builder calls this app uses. */
public class OsdDialog extends Dialog {
  static int ORANGE = Accent.ORANGE;
  private final float density;
  LinearLayout body;
  BoundedScroll scroll;
  Panel panel;
  private LinearLayout buttons;
  private TextView btnPos, btnNeg, btnNeu;
  View selectedRow;
  View firstFocus;
  /** Panel width a page() content asked for, in dp; the dialog window must be at least this wide or the panel is clipped on both sides. */
  int pageWidthDp;
  @Override public void setContentView(View v) {
    pageWidthDp = v instanceof PageFrame ? ((PageFrame) v).maxWidthDp : 0;
    super.setContentView(v);
  }

  // Ownership is captured only when opening a child, never by replaying its row callback.
  private final Context owner;
  private Runnable parent;
  private long generation;
  private boolean backDown;
  private static long navigationGeneration;
  private static Runnable openingParent;
  static void withParent(Runnable parent, Runnable action) {
    Runnable previous = openingParent;
    openingParent = parent;
    try { action.run(); } finally { openingParent = previous; }
  }
  static Runnable captureParent() { return openingParent; }
  static long navigationToken() { return navigationGeneration; }
  static boolean currentToken(long token) { return token == navigationGeneration; }
  static void replaceNext(OsdDialog d) { openingParent = d.parent; }
  void childAction(final Runnable action) {
    withParent(new Runnable() { public void run() { restore(); } }, action);
  }
  private void restore() {
    if (isShowing()) return;
    if (generation == navigationGeneration && OsdWindow.type(owner) != OsdWindow.NONE && !GlobalOsd.locked(owner)) show();
  }
  void back() {
    Runnable up = parent;
    boolean valid = generation == navigationGeneration && OsdWindow.type(owner) == shownType && !GlobalOsd.locked(owner);
    dismiss();
    if (valid && up != null) up.run();
  }
  @Override public void onBackPressed() { back(); }

  /** Overlay type this dialog was attached with, or NONE when not showing. */
  int shownType = OsdWindow.NONE;
  static final java.util.List<OsdDialog> OPEN = new java.util.ArrayList<OsdDialog>();
  OsdDialog(Context c) {
    super(new android.view.ContextThemeWrapper(OsdWindow.host(c), android.R.style.Theme_DeviceDefault));
    owner = c;
    generation = navigationGeneration;
    parent = openingParent;
    density = c.getResources().getDisplayMetrics().density;
    requestWindowFeature(Window.FEATURE_NO_TITLE);
  }
  /** Close every showing dialog whose window type no longer matches what is available now (SAW revoked, service gone, or a better type appeared). */
  static void revalidateAll() {
    for (OsdDialog d : new java.util.ArrayList<OsdDialog>(OPEN)) if (OsdWindow.type(d.owner) != d.shownType || GlobalOsd.locked(d.owner)) { dismissAll(); break; }
  }
  static boolean visible() { return !OPEN.isEmpty(); }
  static void dismissAll() { navigationGeneration++; for (OsdDialog d : new java.util.ArrayList<OsdDialog>(OPEN)) d.dismiss(); }
  @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
    revalidateAll();
    if (!isShowing()) return true;
    int k = e.getKeyCode();
    if (k == android.view.KeyEvent.KEYCODE_BACK || k == android.view.KeyEvent.KEYCODE_BUTTON_B || k == android.view.KeyEvent.KEYCODE_ESCAPE) {
      if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) backDown = true;
      if (e.getAction() == android.view.KeyEvent.ACTION_UP) {
        boolean navigate = backDown && !e.isCanceled(); backDown = false;
        if (navigate) back();
      }
      return true;
    }
    return super.dispatchKeyEvent(e);
  }
  @Override public void dismiss() { if (panel != null) LauncherProbe.get(getContext()).stop(panel); OPEN.remove(this); shownType = OsdWindow.NONE; super.dismiss(); }


  static int dpx(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }
  static android.graphics.drawable.Drawable focusBg(Context c) {
    StateListDrawable s = new StateListDrawable();
    GradientDrawable f = new GradientDrawable(); f.setColor(Accent.fill(0x33)); f.setCornerRadius(dpx(c, 8)); f.setStroke(dpx(c, 3), ORANGE);
    s.addState(new int[]{android.R.attr.state_focused}, f);
    GradientDrawable p = new GradientDrawable(); p.setColor(0x22000000); p.setCornerRadius(dpx(c, 8));
    s.addState(new int[]{android.R.attr.state_pressed}, p);
    return s;
  }
  int dp(int v) { return (int) (v * density + 0.5f); }

  /** Returns a TextView styled as a button (not a Button), or null when that button was not set. */
  public TextView getButton(int which) {
    return which == DialogInterface.BUTTON_POSITIVE ? btnPos : which == DialogInterface.BUTTON_NEGATIVE ? btnNeg : btnNeu;
  }
  /** The row container (not a ListView). */
  public LinearLayout getListView() { return body; }

  /** ScrollView whose height never exceeds maxHeight, enforced during measure. */
  static class BoundedScroll extends ScrollView {
    int maxHeight = Integer.MAX_VALUE;
    BoundedScroll(Context c) { super(c); }
    @Override protected void onMeasure(int w, int h) {
      int mode = View.MeasureSpec.getMode(h), size = View.MeasureSpec.getSize(h);
      int cap = mode == View.MeasureSpec.UNSPECIFIED ? maxHeight : Math.min(maxHeight, size);
      super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(Math.max(0, cap), View.MeasureSpec.AT_MOST));
    }
  }

  /** Vertical panel capped at maxHeight; the scroll takes whatever the header and buttons leave. */
  static class Panel extends LinearLayout {
    int maxHeight;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
      LauncherProbe.get(getContext()).overlayInput(this, e.getActionMasked());
      return super.dispatchTouchEvent(e);
    }
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
      LauncherProbe.get(getContext()).pulse(LauncherProbe.OSD, this, 220);
      return super.dispatchKeyEvent(e);
    }
    Panel(Context c, int maxHeight) { super(c); setOrientation(VERTICAL); this.maxHeight = maxHeight; }
    @Override protected void onMeasure(int w, int h) {
      int used = getPaddingTop() + getPaddingBottom();
      BoundedScroll bs = null;
      int width = View.MeasureSpec.getSize(w);
      for (int i = 0; i < getChildCount(); i++) {
        View c = getChildAt(i);
        if (c instanceof BoundedScroll) { bs = (BoundedScroll) c; continue; }
        if (c.getVisibility() == GONE) continue;
        c.measure(View.MeasureSpec.makeMeasureSpec(Math.max(0, width - getPaddingLeft() - getPaddingRight()), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        used += c.getMeasuredHeight();
      }
      if (bs != null) bs.maxHeight = Math.max(0, maxHeight - used);
      int mode = View.MeasureSpec.getMode(h), size = View.MeasureSpec.getSize(h);
      int cap = mode == View.MeasureSpec.UNSPECIFIED ? maxHeight : Math.min(maxHeight, size);
      super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST));
    }
  }

  static int maxPanelHeight(Context c) {
    DisplayMetrics m = c.getResources().getDisplayMetrics();
    return Math.min((int) (560 * m.density + 0.5f), (int) (m.heightPixels * 0.85f));
  }
  static int panelWidth(Context c, int maxDp) {
    DisplayMetrics m = c.getResources().getDisplayMetrics();
    return Math.min((int) (maxDp * m.density + 0.5f), (int) (m.widthPixels * 0.92f));
  }

  /** Full-extent root of a page(): dims everything and keeps its one panel inside the width and height this root really has. */
  static class PageFrame extends android.widget.FrameLayout {
    final int maxWidthDp; Panel panel; int baseMaxHeight; final float dd;
    PageFrame(Context c, int maxWidthDp) { super(c); this.maxWidthDp = maxWidthDp; dd = c.getResources().getDisplayMetrics().density; }
    @Override protected void onMeasure(int w, int h) {
      int margin = (int) (32 * dd + 0.5f);
      int sw = View.MeasureSpec.getSize(w), sh = View.MeasureSpec.getSize(h);
      if (panel != null) {
        if (sw > 0) {
          int avail = Math.max(0, sw - getPaddingLeft() - getPaddingRight() - margin);
          ViewGroup.LayoutParams lp = panel.getLayoutParams();
          int target = Math.min((int) (maxWidthDp * dd + 0.5f), avail);
          if (lp.width != target) { lp.width = target; panel.setLayoutParams(lp); }
        }
        if (sh > 0) panel.maxHeight = Math.max(0, Math.min(baseMaxHeight, sh - getPaddingTop() - getPaddingBottom() - margin));
      }
      super.onMeasure(w, h);
    }
  }

  /** Centered orange panel page for Activity screens. content is placed in a measure-bounded scroll. Returns the root to pass to setContentView. */
  static View page(Context a, View content, int maxWidthDp) {
    float d = a.getResources().getDisplayMetrics().density;
    if (a instanceof android.app.Activity) ((android.app.Activity)a).getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xb0000000));
    PageFrame frame = new PageFrame(a, maxWidthDp);
    Panel panel = new Panel(a, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.92f));
    int p = (int) (8 * d); panel.setPadding(p, p, p, p);
    GradientDrawable pg = new GradientDrawable(); pg.setColor(0xf2172332); pg.setCornerRadius(18 * d); pg.setStroke((int) (2 * d), ORANGE);
    panel.setBackground(pg);
    BoundedScroll sc = new BoundedScroll(a); sc.setFillViewport(false);
    if (content.getParent() instanceof ViewGroup) ((ViewGroup) content.getParent()).removeView(content);
    sc.addView(content);
    panel.addView(sc, new LinearLayout.LayoutParams(-1, -2));
    frame.addView(panel, new android.widget.FrameLayout.LayoutParams(panelWidth(a, maxWidthDp), -2, Gravity.CENTER));
    frame.panel = panel; frame.baseMaxHeight = panel.maxHeight;
    frame.setBackgroundColor(0x80000000);
    return frame;
  }

  static TextView styledRow(Context c, CharSequence label) {
    float d = c.getResources().getDisplayMetrics().density;
    TextView t = new TextView(c); t.setText(label); t.setTextColor(0xffffffff); t.setTextSize(16);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
    t.setMinHeight((int) (52 * d)); t.setFocusable(true); t.setClickable(true);
    StateListDrawable s = new StateListDrawable();
    GradientDrawable f = new GradientDrawable(); f.setColor(Accent.fill(0x33)); f.setStroke((int) (2 * d), ORANGE); f.setCornerRadius(8 * d);
    s.addState(new int[]{android.R.attr.state_focused}, f);
    s.addState(new int[]{android.R.attr.state_pressed}, f);
    t.setBackground(s);
    return t;
  }

  static boolean containsEdit(View v) {
    if (v instanceof EditText) return true;
    if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) if (containsEdit(g.getChildAt(i))) return true; }
    return false;
  }

  public static class Builder {
    private final Context ctx;
    private CharSequence title, message;
    private View view;
    private CharSequence[] items; private boolean[] checked; private int single = -2;
    private DialogInterface.OnClickListener itemL;
    private DialogInterface.OnMultiChoiceClickListener multiL;
    private CharSequence posT, negT, neuT;
    private DialogInterface.OnClickListener posL, negL, neuL;
    private DialogInterface.OnDismissListener dismissL;
    private DialogInterface.OnCancelListener cancelL;
    private boolean cancelable = true;

    /** Menus use the connected service window whenever one is available, so they never depend on an Activity. */
    public Builder(Context c) { ctx = c; }
    Builder parent(Runnable p) { explicitParent = p; hasParent = true; return this; }
    private Runnable explicitParent; private boolean hasParent;
    public Builder setTitle(CharSequence t) { title = t; return this; }
    public Builder setTitle(int r) { title = ctx.getString(r); return this; }
    public Builder setMessage(CharSequence m) { message = m; return this; }
    public Builder setView(View v) { view = v; return this; }
    public Builder setItems(CharSequence[] i, DialogInterface.OnClickListener l) { items = i; itemL = l; single = -2; checked = null; multiL = null; return this; }
    public Builder setSingleChoiceItems(CharSequence[] i, int sel, DialogInterface.OnClickListener l) { items = i; single = sel; itemL = l; checked = null; multiL = null; return this; }
    public Builder setMultiChoiceItems(CharSequence[] i, boolean[] c, DialogInterface.OnMultiChoiceClickListener l) { items = i; checked = c; multiL = l; single = -2; itemL = null; return this; }
    public Builder setPositiveButton(CharSequence t, DialogInterface.OnClickListener l) { posT = t; posL = l; return this; }
    public Builder setNegativeButton(CharSequence t, DialogInterface.OnClickListener l) { negT = t; negL = l; return this; }
    public Builder setNeutralButton(CharSequence t, DialogInterface.OnClickListener l) { neuT = t; neuL = l; return this; }
    public Builder setOnDismissListener(DialogInterface.OnDismissListener l) { dismissL = l; return this; }
    public Builder setOnCancelListener(DialogInterface.OnCancelListener l) { cancelL = l; return this; }
    public Builder setCancelable(boolean b) { cancelable = b; return this; }

    public OsdDialog create() {
      final OsdDialog d = new OsdDialog(ctx);
      if (hasParent) d.parent = explicitParent;
      Panel panel = new Panel(ctx, maxPanelHeight(ctx)); d.panel = panel;
      panel.setPadding(d.dp(12), d.dp(12), d.dp(12), d.dp(12));
      GradientDrawable pg = new GradientDrawable(); pg.setColor(0xe6172332); pg.setCornerRadius(d.dp(18)); pg.setStroke(d.dp(2), ORANGE);
      panel.setBackground(pg);
      if (title != null) {
        TextView t = new TextView(ctx); t.setText(title); t.setTextSize(22); t.setTextColor(ORANGE);
        t.setPadding(d.dp(16), d.dp(16), d.dp(16), d.dp(16)); panel.addView(t);
      }
      d.scroll = new BoundedScroll(ctx); d.scroll.setFillViewport(false);
      d.body = new LinearLayout(ctx); d.body.setOrientation(LinearLayout.VERTICAL);
      d.scroll.addView(d.body);
      panel.addView(d.scroll, new LinearLayout.LayoutParams(-1, -2));
      if (message != null) {
        TextView m = new TextView(ctx); m.setText(message); m.setTextSize(16); m.setTextColor(0xffffffff);
        m.setPadding(d.dp(16), d.dp(8), d.dp(16), d.dp(8));
        if (items == null && view == null) { m.setFocusable(true); d.firstFocus = m; }
        d.body.addView(m);
      }
      if (view != null) {
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        d.body.addView(view, new LinearLayout.LayoutParams(-1, -2));
      }
      if (items != null) addItems(d);
      if (posT != null || negT != null || neuT != null) {
        d.buttons = new LinearLayout(ctx); d.buttons.setOrientation(LinearLayout.VERTICAL);
        if (neuT != null) d.btnNeu = btn(d, neuT, DialogInterface.BUTTON_NEUTRAL, neuL);
        if (negT != null) d.btnNeg = btn(d, negT, DialogInterface.BUTTON_NEGATIVE, negL);
        if (posT != null) d.btnPos = btn(d, posT, DialogInterface.BUTTON_POSITIVE, posL);
        panel.addView(d.buttons, new LinearLayout.LayoutParams(-1, -2));
      }
      d.setContentView(panel);
      d.setCancelable(cancelable);
      if (dismissL != null) d.setOnDismissListener(dismissL);
      if (cancelL != null) d.setOnCancelListener(cancelL);
      return d;
    }

    private TextView btn(final OsdDialog d, final CharSequence text, final int which, final DialogInterface.OnClickListener l) {
      TextView t = styledRow(ctx, text); t.setTextColor(ORANGE);
      t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        if (l == null && (which == DialogInterface.BUTTON_NEGATIVE || ("Done".contentEquals(text) || "Back".contentEquals(text)))) { d.back(); return; }
        d.childAction(new Runnable() { public void run() { if (l != null) l.onClick(d, which); }});
        if (d.isShowing()) d.dismiss();
      }});
      d.buttons.addView(t, new LinearLayout.LayoutParams(-1, -2));
      if (d.firstFocus == null) d.firstFocus = t;
      return t;
    }

    private static String mark(boolean on, boolean multi) { return multi ? (on ? "\u2611 " : "\u2610 ") : (on ? "\u25c9 " : "\u25cb "); }

    private void addItems(final OsdDialog d) {
      final boolean[] state = (checked != null && checked.length >= items.length) ? checked : (multiL != null ? new boolean[items.length] : null);
      final TextView[] rows = new TextView[items.length];
      final CharSequence[] labels = items;
      for (int i = 0; i < items.length; i++) {
        final int idx = i;
        final TextView t = styledRow(ctx, items[i]); rows[i] = t;
        if (multiL != null) {
          t.setText(mark(state[i], true) + labels[i]);
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            state[idx] = !state[idx];
            t.setText(mark(state[idx], true) + labels[idx]);
            multiL.onClick(d, idx, state[idx]);
          }});
        } else if (single != -2) {
          t.setText(mark(i == single, false) + labels[i]);
          if (i == single) d.selectedRow = t;
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            for (int j = 0; j < rows.length; j++) rows[j].setText(mark(j == idx, false) + labels[j]);
            d.selectedRow = t;
            d.childAction(new Runnable() { public void run() { if (itemL != null) itemL.onClick(d, idx); }});
          }});
        } else {
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            d.dismiss();
            d.childAction(new Runnable() { public void run() { if (itemL != null) itemL.onClick(d, idx); }});
          }});
        }
        d.body.addView(t, new LinearLayout.LayoutParams(-1, -2));
      }
      if (d.selectedRow != null) d.firstFocus = d.selectedRow;
      else if (items.length > 0) d.firstFocus = rows[0];
    }

    public OsdDialog show() { OsdDialog d = create(); d.show(); return d; }
  }

  @Override public void show() {
    backDown = false;
    int t = OsdWindow.type(owner);
    if (t == OsdWindow.NONE) { OsdWindow.fail(owner, "no overlay window type for " + owner.getClass().getSimpleName()); return; }
    getWindow().setType(t);
    shownType = t; OPEN.add(this);
    try { super.show(); } catch (RuntimeException e) { OPEN.remove(this); shownType = OsdWindow.NONE; OsdWindow.fail(owner, "dialog add failed: " + e); return; }
    if (panel != null) LauncherProbe.get(getContext()).pulse(LauncherProbe.OSD, panel, 230);
    Window w = getWindow();
    w.setBackgroundDrawableResource(android.R.color.transparent);
    w.setGravity(Gravity.CENTER);
    if (pageWidthDp > 0) {
      // Full-extent window: its own root dims the whole screen and centers a panel bounded by the available width.
      w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
    } else {
      w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.5f);
      w.setLayout(panelWidth(getContext(), 440), WindowManager.LayoutParams.WRAP_CONTENT);
    }
    View f = firstFocus;
    if (f != null && body != null && !containsEdit(body)) {
      f.requestFocus();
      final View sel = selectedRow;
      if (sel != null && scroll != null) scroll.post(new Runnable() { public void run() {
        scroll.scrollTo(0, Math.max(0, sel.getTop() - scroll.getHeight() / 2 + sel.getHeight() / 2));
      }});
    }
  }
}
