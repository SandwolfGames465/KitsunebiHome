package com.android.cts.kitsunebihome;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Upstream Fenix medium search root is a fixed 192dp x 50dp RelativeLayout with layout_gravity=center, so inside a wider host it sits centered. This forces only the direct RemoteViews root child to fill the host. Root padding and inner views (50dp icon, text, mic) are untouched. */
final class SearchWidgetFill {
  private SearchWidgetFill() {}
  /** Returns true if any root child layout params were changed. Idempotent, so layout callbacks never loop. */
  static boolean fill(ViewGroup host) {
    boolean any = false;
    for (int i = 0; i < host.getChildCount(); i++) {
      View c = host.getChildAt(i);
      ViewGroup.LayoutParams p = c.getLayoutParams();
      if (p == null) continue;
      boolean fix = false;
      if (p.width != ViewGroup.LayoutParams.MATCH_PARENT || p.height != ViewGroup.LayoutParams.MATCH_PARENT) {
        p.width = ViewGroup.LayoutParams.MATCH_PARENT; p.height = ViewGroup.LayoutParams.MATCH_PARENT; fix = true; }
      if (p instanceof ViewGroup.MarginLayoutParams) {
        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) p;
        if (m.leftMargin != 0 || m.topMargin != 0 || m.rightMargin != 0 || m.bottomMargin != 0) { m.setMargins(0, 0, 0, 0); fix = true; }
      }
      if (p instanceof FrameLayout.LayoutParams) {
        FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) p;
        if (f.gravity != -1 && f.gravity != 0) { f.gravity = -1; fix = true; }
      }
      if (fix) { c.setLayoutParams(p); any = true; }
    }
    return any;
  }
}
