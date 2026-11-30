package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/** Thin current time line drawn inside the program grid scroll content. Draw only, never focusable. */
class GuideNowLine extends View {
  private final Paint paint = new Paint();
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final long t0;
  private final float ppm;
  private final int hours;
  private final Runnable onMinute;
  private int generation;
  private boolean running;
  private final Runnable tick = new Runnable() { public void run() {
    if (!running) return;
    update();
    if (onMinute != null) onMinute.run();
    schedule(generation);
  }};

  GuideNowLine(Context c, long t0, float ppm, int hours, Runnable onMinute) {
    super(c);
    this.t0 = t0; this.ppm = ppm; this.hours = hours; this.onMinute = onMinute;
    paint.setColor(Accent.get()); paint.setStyle(Paint.Style.FILL);
    setFocusable(false); setClickable(false); setFocusableInTouchMode(false);
    setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    setWillNotDraw(false);
    update();
  }

  void update() {
    float x = GuideTimeline.lineX(System.currentTimeMillis(), t0, ppm, hours);
    if (x < 0) setVisibility(View.INVISIBLE);
    else { setTranslationX(x); setVisibility(View.VISIBLE); }
  }

  private void schedule(final int gen) {
    handler.postDelayed(new Runnable() { public void run() { if (gen == generation) tick.run(); } },
        GuideTimeline.untilNextMinute(System.currentTimeMillis()) + 50);
  }

  @Override protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    generation++; running = true; update(); schedule(generation);
  }

  @Override protected void onDetachedFromWindow() {
    running = false; generation++; handler.removeCallbacksAndMessages(null);
    super.onDetachedFromWindow();
  }

  @Override protected void onDraw(Canvas canvas) { paint.setColor(Accent.get()); canvas.drawRect(0, 0, getWidth(), getHeight(), paint); }
}
