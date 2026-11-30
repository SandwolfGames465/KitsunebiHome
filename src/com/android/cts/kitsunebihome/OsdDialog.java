package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shared orange framed OSD dialog. Drop-in replacement for AlertDialog.Builder. */
public class OsdDialog extends Dialog {
  static final int ORANGE = 0xffff8a1f;
  private final float density;
  private LinearLayout body;
  private ScrollView scroll;
  private LinearLayout buttons;
  private TextView btnPos, btnNeg, btnNeu;
  private ListSel list;
  private interface ListSel { }

  OsdDialog(Context c) {
    super(c);
    density = c.getResources().getDisplayMetrics().density;
    requestWindowFeature(Window.FEATURE_NO_TITLE);
  }

  int dp(int v) { return (int) (v * density + 0.5f); }

  public TextView getButton(int which) {
    return which == DialogInterface.BUTTON_POSITIVE ? btnPos : which == DialogInterface.BUTTON_NEGATIVE ? btnNeg : btnNeu;
  }
  public LinearLayout getListView() { return body; }

  static TextView styledRow(Context c, CharSequence label) {
    float d = c.getResources().getDisplayMetrics().density;
    TextView t = new TextView(c); t.setText(label); t.setTextColor(0xffffffff); t.setTextSize(16);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setPadding((int)(16*d), (int)(12*d), (int)(16*d), (int)(12*d));
    t.setMinHeight((int)(52*d)); t.setFocusable(true); t.setClickable(true);
    android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
    GradientDrawable f = new GradientDrawable(); f.setColor(0x33ff8a1f); f.setStroke((int)(2*d), ORANGE); f.setCornerRadius(8*d);
    s.addState(new int[]{android.R.attr.state_focused}, f);
    s.addState(new int[]{android.R.attr.state_pressed}, f);
    t.setBackground(s);
    return t;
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

    public Builder(Context c) { ctx = c; }
    public Builder setTitle(CharSequence t) { title = t; return this; }
    public Builder setTitle(int r) { title = ctx.getString(r); return this; }
    public Builder setMessage(CharSequence m) { message = m; return this; }
    public Builder setView(View v) { view = v; return this; }
    public Builder setItems(CharSequence[] i, DialogInterface.OnClickListener l) { items = i; itemL = l; return this; }
    public Builder setSingleChoiceItems(CharSequence[] i, int sel, DialogInterface.OnClickListener l) { items = i; single = sel; itemL = l; return this; }
    public Builder setMultiChoiceItems(CharSequence[] i, boolean[] c, DialogInterface.OnMultiChoiceClickListener l) { items = i; checked = c; multiL = l; return this; }
    public Builder setPositiveButton(CharSequence t, DialogInterface.OnClickListener l) { posT = t; posL = l; return this; }
    public Builder setNegativeButton(CharSequence t, DialogInterface.OnClickListener l) { negT = t; negL = l; return this; }
    public Builder setNeutralButton(CharSequence t, DialogInterface.OnClickListener l) { neuT = t; neuL = l; return this; }
    public Builder setOnDismissListener(DialogInterface.OnDismissListener l) { dismissL = l; return this; }
    public Builder setOnCancelListener(DialogInterface.OnCancelListener l) { cancelL = l; return this; }
    public Builder setCancelable(boolean b) { cancelable = b; return this; }

    public OsdDialog create() {
      final OsdDialog d = new OsdDialog(ctx);
      LinearLayout panel = new LinearLayout(ctx); panel.setOrientation(LinearLayout.VERTICAL);
      panel.setPadding(d.dp(12), d.dp(12), d.dp(12), d.dp(12));
      GradientDrawable pg = new GradientDrawable(); pg.setColor(0xe6172332); pg.setCornerRadius(d.dp(18)); pg.setStroke(d.dp(2), ORANGE);
      panel.setBackground(pg);
      if (title != null) {
        TextView t = new TextView(ctx); t.setText(title); t.setTextSize(22); t.setTextColor(ORANGE);
        t.setPadding(d.dp(16), d.dp(16), d.dp(16), d.dp(16)); panel.addView(t);
      }
      d.scroll = new ScrollView(ctx); d.scroll.setFillViewport(false);
      d.body = new LinearLayout(ctx); d.body.setOrientation(LinearLayout.VERTICAL);
      d.scroll.addView(d.body);
      panel.addView(d.scroll, new LinearLayout.LayoutParams(-1, 0, 1));
      if (message != null) {
        TextView m = new TextView(ctx); m.setText(message); m.setTextSize(16); m.setTextColor(0xffffffff);
        m.setPadding(d.dp(16), d.dp(8), d.dp(16), d.dp(8)); m.setFocusable(true);
        d.body.addView(m);
      }
      if (view != null) {
        if (view.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) view.getParent()).removeView(view);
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

    private TextView btn(final OsdDialog d, CharSequence text, final int which, final DialogInterface.OnClickListener l) {
      TextView t = styledRow(ctx, text); t.setTextColor(ORANGE);
      t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        if (l != null) l.onClick(d, which);
        d.dismiss();
      }});
      d.buttons.addView(t, new LinearLayout.LayoutParams(-1, -2));
      return t;
    }

    private void addItems(final OsdDialog d) {
      for (int i = 0; i < items.length; i++) {
        final int idx = i;
        final TextView t = styledRow(ctx, items[i]);
        if (multiL != null) {
          t.setText((checked[i] ? "\u2611 " : "\u2610 ") + items[i]);
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            checked[idx] = !checked[idx];
            t.setText((checked[idx] ? "\u2611 " : "\u2610 ") + items[idx]);
            multiL.onClick(d, idx, checked[idx]);
          }});
        } else if (single != -2) {
          t.setText((i == single ? "\u25c9 " : "\u25cb ") + items[i]);
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (itemL != null) itemL.onClick(d, idx);
            d.dismiss();
          }});
        } else {
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            d.dismiss();
            if (itemL != null) itemL.onClick(d, idx);
          }});
        }
        d.body.addView(t, new LinearLayout.LayoutParams(-1, -2));
      }
    }

    public OsdDialog show() { OsdDialog d = create(); d.show(); return d; }
  }

  @Override public void show() {
    super.show();
    Window w = getWindow();
    w.setBackgroundDrawableResource(android.R.color.transparent);
    w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.5f);
    w.setGravity(Gravity.CENTER);
    DisplayMetrics m = getContext().getResources().getDisplayMetrics();
    w.setLayout(Math.min(dp(440), (int)(m.widthPixels * 0.92f)), WindowManager.LayoutParams.WRAP_CONTENT);
    // bound height: cap the panel via max height on the scroll container
    final int maxH = Math.min(dp(560), (int)(m.heightPixels * 0.85f));
    final View content = findViewById(android.R.id.content);
    if (content != null) content.post(new Runnable() { public void run() {
      if (content.getHeight() > maxH) getWindow().setLayout(getWindow().getAttributes().width, maxH);
    }});
    if (body != null && body.getChildCount() > 0) {
      View f = null;
      for (int i = 0; i < body.getChildCount() && f == null; i++) if (body.getChildAt(i).isFocusable()) f = body.getChildAt(i);
      if (f != null && !(f instanceof android.widget.EditText)) f.requestFocus();
    }
  }
}
