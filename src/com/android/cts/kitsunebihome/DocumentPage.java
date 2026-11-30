package com.android.cts.kitsunebihome;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.*;
import java.util.*;

/** The Documents tab (internal id "books"): same dark pill list as Music/Video. */
final class DocumentPage {
  private static final java.util.concurrent.ExecutorService POOL = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<Runnable>(1), new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
  private static final java.util.concurrent.atomic.AtomicInteger GEN = new java.util.concurrent.atomic.AtomicInteger();
  static View build(final MainActivity a) {
    ScrollView sc = new ScrollView(a); final LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8)); sc.addView(l);
    final TextView st = MediaPage.row(a, "Scanning...", 0xffffffff, 16, 0);
    st.setFocusable(false); st.setClickable(false); l.addView(st);
    final PageRecord rec = a.owner();
    final int gen = GEN.incrementAndGet();
    POOL.execute(new Runnable() { public void run() {
      if (rec == null ? gen != GEN.get() : !rec.alive()) return;
      final List<DocumentLibrary.Item> items = DocumentLibrary.scan(a, a.sp);
      a.runOnUiThread(new Runnable() { public void run() {
        if ((rec == null ? gen != GEN.get() : !rec.alive()) || a.isFinishing() || a.isDestroyed()) return;
        l.removeView(st);
        if (items.isEmpty()) {
          TextView t = new TextView(a); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); t.setPadding(a.dp(4), a.dp(16), a.dp(4), 0);
          t.setText("No documents yet. Put PDF or EPUB files in Kitsunebi/Documents, or open Libraries & Paths from the menu (or press X) to add files or folders.");
          l.addView(t); return;
        }
        String group = null;
        for (final DocumentLibrary.Item it : items) {
          if (!it.group.equals(group)) {
            group = it.group;
            TextView h = new TextView(a); h.setText(group); h.setTextColor(Accent.get()); h.setTextSize(a.land ? 20 : 17); h.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); h.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(4)); l.addView(h);
          }
          TextView t = MediaPage.row(a, MediaPage.strip(it.name), 0xffffffff, a.land ? 18 : 15, 0x88000000);
          t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(a, it); }});
          LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = a.dp(4); l.addView(t, lp);
        }
      }});
    }});
    return sc;
  }

  static void open(MainActivity a, DocumentLibrary.Item it) {
    Intent in = new Intent(a, DocumentActivity.class);
    in.putExtra(DocumentActivity.EXTRA_URI, it.uri).putExtra(DocumentActivity.EXTRA_TITLE, it.name);
    in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    a.startActivity(in);
  }
}
