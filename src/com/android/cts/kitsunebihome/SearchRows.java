package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Append-only production row renderer, intentionally keeps original focused Views alive. */
final class SearchRows extends LinearLayout {
  interface Open { void open(SearchModel.Entry entry); }
  private final Open opener;
  SearchRows(Context c, Open open) { super(c); opener = open; setOrientation(VERTICAL); }
  private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
  void append(List<SearchModel.Entry> entries) {
    for (final SearchModel.Entry e : entries) {
      TextView row = new TextView(getContext()); row.setText(e.label + "\n" + e.detail); row.setTextColor(0xffffffff); row.setTextSize(16);
      row.setPadding(dp(12), dp(10), dp(12), dp(10)); row.setMinHeight(dp(48)); row.setFocusable(true); row.setClickable(true); row.setBackground(OsdDialog.focusBg(getContext()));
      row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { opener.open(e); }});
      row.setTag(e); row.setId(View.generateViewId()); addView(row, new LinearLayout.LayoutParams(-1, -2));
    }
  }
  void hide(Set<String> hidden) {
    for (int i = getChildCount() - 1; i >= 0; i--) {
      SearchModel.Entry e = (SearchModel.Entry) getChildAt(i).getTag();
      if (!e.pkg.isEmpty() && hidden.contains(e.pkg)) removeViewAt(i);
    }
  }
}
