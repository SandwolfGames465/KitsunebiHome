package com.android.cts.kitsunebihome;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Books and Documents share the existing dark pill list and bounded background scan. */
final class DocumentPage {
  private static final java.util.concurrent.ExecutorService POOL = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<Runnable>(1), new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
  private static final java.util.concurrent.atomic.AtomicInteger GEN = new java.util.concurrent.atomic.AtomicInteger();
  static View build(final MainActivity a) { return build(a, "books"); }
  static View build(final MainActivity a, final String kind) {
    ScrollView sc = new ScrollView(a); final LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8)); sc.addView(l);
    final TextView st = MediaPage.row(a, "Scanning...", 0xffffffff, 16, 0);
    st.setFocusable(false); st.setClickable(false); l.addView(st);
    final PageRecord rec = a.owner();
    final int gen = GEN.incrementAndGet();
    POOL.execute(new Runnable() { public void run() {
      if (rec == null ? gen != GEN.get() : !rec.alive()) return;
      final List<DocumentLibrary.Item> items = DocumentLibrary.scan(a, a.sp, kind);
      a.runOnUiThread(new Runnable() { public void run() {
        if ((rec == null ? gen != GEN.get() : !rec.alive()) || a.isFinishing() || a.isDestroyed()) return;
        l.removeView(st);
        if (items.isEmpty()) {
          TextView t = new TextView(a); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); t.setPadding(a.dp(4), a.dp(16), a.dp(4), 0);
          t.setText(kind.equals("books")
            ? "No books yet. Put EPUB files in Kitsunebi/Books, or open Libraries & Paths from the menu (or press X) to add files or folders."
            : "No documents yet. Put PDF or office files in Kitsunebi/Documents, or open Libraries & Paths from the menu (or press X) to add files or folders. Office files need an installed viewer.");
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

  static Intent openIntent(MainActivity a, DocumentLibrary.Item it) throws java.io.IOException {
    int type = DocumentKinds.type(it.name, it.mime);
    if (type == DocumentKinds.EPUB || type == DocumentKinds.PDF) {
      return new Intent(a, DocumentActivity.class)
        .putExtra(DocumentActivity.EXTRA_URI, it.uri).putExtra(DocumentActivity.EXTRA_TITLE, it.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    if (type != DocumentKinds.OFFICE) throw new java.io.IOException("Unsupported document");
    Uri uri = Uri.parse(it.uri);
    if ("file".equals(uri.getScheme())) {
      java.io.File f = new java.io.File(uri.getPath()).getCanonicalFile();
      if (!f.isFile() || FileOps.rootOf(f, FilesPage.roots(a)) == null)
        throw new java.io.IOException("This file is no longer available");
      uri = FilesProvider.uriFor(f);
    } else if (!"content".equals(uri.getScheme())) {
      throw new java.io.IOException("This location cannot be opened");
    }
    Intent in = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, it.mime);
    in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    in.setClipData(android.content.ClipData.newRawUri(it.name, uri));
    return in;
  }

  static void open(MainActivity a, DocumentLibrary.Item it) {
    try { a.startActivity(openIntent(a, it)); }
    catch (android.content.ActivityNotFoundException e) { Toast.makeText(a, "No app can open this document. Install an office viewer.", Toast.LENGTH_LONG).show(); }
    catch (java.io.IOException e) { Toast.makeText(a, e.getMessage(), Toast.LENGTH_LONG).show(); }
    catch (RuntimeException e) { Toast.makeText(a, "Could not open this document", Toast.LENGTH_LONG).show(); }
  }
}
