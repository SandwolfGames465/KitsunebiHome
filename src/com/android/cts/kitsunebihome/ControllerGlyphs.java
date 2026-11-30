package com.android.cts.kitsunebihome;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

/** Original monochrome geometry; semantic source text remains accessible as button names. */
final class ControllerGlyphs {
  private ControllerGlyphs() {}
  static CharSequence decorate(String text) {
    SpannableString out = null;
    String[] words = {"Cross", "Circle", "Square", "Triangle"};
    for (int shape=0; shape<words.length; shape++) {
      String token = "(" + words[shape] + ")";
      int at = text.indexOf(token);
      while (at >= 0) {
        if (out == null) out = new SpannableString(text);
        out.setSpan(new Shape(shape), at+1, at+token.length()-1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        at = text.indexOf(token, at+token.length());
      }
    }
    return out == null ? text : out;
  }
  static final class Shape extends ReplacementSpan {
    final int shape;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    Shape(int shape) { this.shape=shape; }
    @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
      if (fm != null) paint.getFontMetricsInt(fm);
      return (int)Math.ceil(paint.getTextSize()*1.05f);
    }
    @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
        float x, int top, int y, int bottom, Paint paint) {
      stroke.set(paint); stroke.setAntiAlias(true); stroke.setStyle(Paint.Style.STROKE);
      stroke.setStrokeWidth(Math.max(1f,paint.getTextSize()*.075f));
      stroke.setStrokeCap(Paint.Cap.ROUND);
      float size=paint.getTextSize(), cx=x+size*.525f;
      float cy=y+(paint.ascent()+paint.descent())*.5f, r=size*.34f;
      switch(shape) {
        case 0:
          canvas.drawLine(cx-r,cy-r,cx+r,cy+r,stroke);
          canvas.drawLine(cx+r,cy-r,cx-r,cy+r,stroke); break;
        case 1: canvas.drawCircle(cx,cy,r,stroke); break;
        case 2: canvas.drawRect(cx-r,cy-r,cx+r,cy+r,stroke); break;
        case 3:
          canvas.drawLine(cx,cy-r,cx+r,cy+r,stroke);
          canvas.drawLine(cx+r,cy+r,cx-r,cy+r,stroke);
          canvas.drawLine(cx-r,cy+r,cx,cy-r,stroke); break;
        default: break;
      }
    }
  }
}
