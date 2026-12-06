package com.android.cts.kitsunebihome;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.util.TypedValue;

/** Portrait phone grid only. Measure the real padded cell, never infer fit from a width class. */
final class PhonePortraitCell extends LinearLayout {
  final int requested;
  static boolean enabled(MainActivity a) {
    return !a.land && !a.compact() && a.tablet == null && !DevicePresentation.television(a);
  }
  PhonePortraitCell(MainActivity a) { super(a); requested = a.dp(60); }

  @Override protected void onMeasure(int widthSpec, int heightSpec) {
    if (getChildCount() == 2 && getChildAt(1) instanceof TextView) {
      View icon = getChildAt(0);
      TextView label = (TextView) getChildAt(1);
      int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
          ? requested : Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
      // TextView supplies its actual font-scaled, includeFontPadding label height.
      label.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
          MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
      int size = Math.min(requested, width);
      if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
        size = Math.min(size, Math.max(0, MeasureSpec.getSize(heightSpec)
            - getPaddingTop() - getPaddingBottom() - label.getMeasuredHeight()));
      ViewGroup.LayoutParams lp = icon.getLayoutParams();
      if (lp.width != size || lp.height != size) { lp.width = size; lp.height = size; }
      // Folder glyphs share the app icon slot and retain the original 32/48 proportion.
      if (icon instanceof TextView)
        ((TextView) icon).setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 2f / 3f);
    }
    super.onMeasure(widthSpec, heightSpec);
  }
}
