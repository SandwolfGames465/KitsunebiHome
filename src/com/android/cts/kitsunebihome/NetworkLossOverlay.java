package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Black Dish-style "Checking Switch..." screen. Programmatic, no focus theft until the retry button shows. */
public final class NetworkLossOverlay {
    private final FrameLayout root;
    private final TextView title, pct, msg;
    private final ProgressBar bar;
    private final Button retry;
    private Runnable onRetry;

    public NetworkLossOverlay(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        root = new FrameLayout(c);
        root.setBackgroundColor(Color.BLACK);
        root.setClickable(true);
        root.setFocusable(false);
        root.setVisibility(View.GONE);
        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (24 * d), (int) (24 * d), (int) (24 * d), (int) (24 * d));
        panel.setBackgroundColor(Color.rgb(11, 42, 91));
        int p = (int) (24 * d);
        panel.setPadding(p, p, p, p);
        title = new TextView(c);
        title.setText("Checking Switch...");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);
        bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        panel.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pct = new TextView(c);
        pct.setTextColor(Color.WHITE);
        pct.setTextSize(16);
        pct.setGravity(Gravity.CENTER);
        panel.addView(pct);
        msg = new TextView(c);
        msg.setTextColor(Color.WHITE);
        msg.setTextSize(18);
        msg.setGravity(Gravity.CENTER);
        msg.setVisibility(View.GONE);
        panel.addView(msg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        retry = new Button(c);
        retry.setText("Play");
        retry.setFocusable(false);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (onRetry != null) onRetry.run(); }
        });
        panel.addView(retry);
        int w = Math.max(0, Math.min(c.getResources().getDisplayMetrics().widthPixels - (int) (48 * d), (int) (480 * d)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(panel, lp);
        root.setContentDescription("Checking Switch");
    }

    public View getView() { return root; }
    public void setOnRetry(Runnable r) { onRetry = r; }
    public void show() { root.setVisibility(View.VISIBLE); root.bringToFront(); }
    public void hide() { root.setVisibility(View.GONE); retry.setFocusable(false); }
    public boolean isShowing() { return root.getVisibility() == View.VISIBLE; }

    public void render(NetworkLossPolicy.Action a) {
        if (a.state == NetworkLossPolicy.ONLINE) { hide(); return; }
        boolean timedOut = a.state == NetworkLossPolicy.TIMED_OUT;
        title.setText(timedOut ? "" : "Checking Switch...");
        title.setVisibility(timedOut ? View.GONE : View.VISIBLE);
        bar.setVisibility(timedOut ? View.GONE : View.VISIBLE);
        pct.setVisibility(timedOut ? View.GONE : View.VISIBLE);
        bar.setProgress(a.percent);
        pct.setText(a.percent + "%");
        msg.setText(NetworkLossPolicy.TIMEOUT_MSG);
        msg.setVisibility(timedOut ? View.VISIBLE : View.GONE);
        retry.setVisibility(timedOut ? View.VISIBLE : View.GONE);
        retry.setFocusable(timedOut);
        root.setContentDescription(timedOut ? NetworkLossPolicy.TIMEOUT_MSG : "Checking Switch " + a.percent + " percent");
        if (!isShowing()) show();
    }
}
