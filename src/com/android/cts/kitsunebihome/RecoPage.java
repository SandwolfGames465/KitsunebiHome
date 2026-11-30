package com.android.cts.kitsunebihome;
import android.content.*; import android.content.pm.PackageManager; import android.database.Cursor; import android.graphics.drawable.Drawable;
import android.graphics.Typeface; import android.net.Uri; import android.os.Build; import android.view.*; import android.widget.*; import java.util.*;
import java.util.concurrent.*;
/** Recommendations tab: dark translucent pill cards, 2 columns landscape / 1 portrait. */
final class RecoPage {
  private RecoPage() {}
  static final ExecutorService IO = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(4), new ThreadPoolExecutor.DiscardOldestPolicy());
  static class Card { String title, text, pkg; List<String> art = new ArrayList<String>(); Runnable click; }

  static View build(final MainActivity a) {
    final LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
    if (!a.sp.getBoolean("recoEnabled", false)) { l.addView(msg(a, "Recommendations are disabled. Add the tab from + to enable.", false)); return scroll(a, l); }
    final int cols = RecoPolicy.columns(a.land);
    if (!RecoListener.enabled(a)) {
      l.addView(link(a, "Grant notification access to show legacy recommendations (tap here).", new View.OnClickListener() { public void onClick(View v) {
        try { a.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); } catch (Exception e) { Toast.makeText(a, "Unavailable on this device", Toast.LENGTH_SHORT).show(); } }}));
    }
    final LinearLayout grid = new LinearLayout(a); grid.setOrientation(LinearLayout.VERTICAL);
    final List<Card> legacy = new ArrayList<Card>();
    List<RecoListener.Item> snap; synchronized (RecoListener.items) { snap = new ArrayList<RecoListener.Item>(RecoListener.items); }
    for (final RecoListener.Item it : snap) {
      Card c = new Card(); c.title = it.title; c.text = it.text; c.pkg = it.packageName;
      c.click = new Runnable() { public void run() { try { if (it.pi != null) it.pi.send(); } catch (Exception e) {} }};
      legacy.add(c);
    }
    addCards(a, grid, legacy, cols);
    l.addView(grid);
    final TextView empty = msg(a, "No recommendations available on this device.", false);
    if (legacy.isEmpty()) l.addView(empty);
    if (Build.VERSION.SDK_INT >= 26) {
      if (a.checkSelfPermission("android.permission.READ_TV_LISTINGS") != PackageManager.PERMISSION_GRANTED) {
        l.addView(link(a, "Allow TV listings access in Permissions (tap here).", new View.OnClickListener() { public void onClick(View v) { a.startActivity(new Intent(a, PermActivity.class)); }}), 0);
      } else {
        final ContentResolver cr = a.getContentResolver();
        try { IO.execute(new Runnable() { public void run() {
          final List<Card> tv = readTv(a, cr);
          if (tv.isEmpty()) return;
          a.runOnUiThread(new Runnable() { public void run() {
            if (a.isFinishing() || a.isDestroyed() || !grid.isAttachedToWindow()) return;
            l.removeView(empty); addCards(a, grid, tv, cols);
          }});
        }}); } catch (RuntimeException ignored) {}
      }
    }
    return scroll(a, l);
  }

  static List<Card> readTv(MainActivity a, ContentResolver cr) {
    List<Card> out = new ArrayList<Card>();
    Uri[] us = {android.media.tv.TvContract.WatchNextPrograms.CONTENT_URI, android.media.tv.TvContract.PreviewPrograms.CONTENT_URI};
    String[] lab = {"Watch Next: ", "Preview: "};
    String[][] projs = {
      {"_id", "title", "intent_uri", "poster_art_uri", "thumbnail_uri", "package_name"},
      {"_id", "title", "intent_uri"}};
    for (int k = 0; k < us.length; k++) {
      Cursor c = null;
      try {
        try { c = cr.query(us[k], projs[0], null, null, null); } catch (Throwable x) { c = null; }
        boolean rich = c != null;
        if (c == null) c = cr.query(us[k], projs[1], null, null, null);
        int n = 0;
        while (c != null && c.moveToNext() && n++ < 40) {
          final Card d = new Card(); String ti = c.getString(1); final String iu = c.getString(2);
          d.title = lab[k] + (ti == null ? "(untitled)" : ti); d.text = "";
          if (rich) { d.art.addAll(RecoPolicy.candidates(c.getString(3), c.getString(4))); d.pkg = c.getString(5); }
          if (d.pkg == null && iu != null) { try { Intent in = Intent.parseUri(iu, Intent.URI_INTENT_SCHEME); if (in.getComponent() != null) d.pkg = in.getComponent().getPackageName(); else d.pkg = in.getPackage(); } catch (Exception ignored) {} }
          final MainActivity act = a;
          d.click = new Runnable() { public void run() { try { if (iu != null) act.startActivity(Intent.parseUri(iu, Intent.URI_INTENT_SCHEME)); } catch (Exception x) {} }};
          out.add(d);
        }
      } catch (Throwable x) { /* provider or permission missing: skip */ }
      finally { if (c != null) c.close(); }
    }
    return out;
  }

  static void addCards(MainActivity a, LinearLayout grid, List<Card> cards, int cols) {
    LinearLayout row = null;
    for (int i = 0; i < cards.size(); i++) {
      if (i % cols == 0) { row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); grid.addView(row, new LinearLayout.LayoutParams(-1, -2)); }
      View v = card(a, cards.get(i));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.setMargins(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
      row.addView(v, lp);
    }
    if (row != null) for (int pad = cards.size() % cols; pad != 0 && pad < cols; pad++) { View s = new View(a); row.addView(s, new LinearLayout.LayoutParams(0, 0, 1f)); }
  }

  static View card(final MainActivity a, final Card c) {
    LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
    r.setPadding(a.dp(10), a.dp(10), a.dp(12), a.dp(10)); r.setFocusable(true); r.setClickable(true);
    r.setBackground(a.focusBg(0x99000000));
    ImageView iv = new ImageView(a); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
    int w = a.dp(a.land ? 96 : 80), h = a.dp(a.land ? 54 : 45);
    LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(w, h); ip.rightMargin = a.dp(12); r.addView(iv, ip);
    Drawable fb = null;
    if (c.pkg != null) { try { fb = a.getPackageManager().getApplicationIcon(c.pkg); } catch (Throwable ignored) {} }
    LiveGuide.loadLogoCandidates(a, c.art, fb, iv);
    LinearLayout tx = new LinearLayout(a); tx.setOrientation(LinearLayout.VERTICAL);
    TextView t = new TextView(a); t.setText(c.title); t.setTextColor(0xffffffff); t.setTextSize(a.land ? 17 : 15); t.setTypeface(Typeface.DEFAULT_BOLD); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END); a.shadow(t); tx.addView(t);
    if (c.text != null && c.text.length() > 0) { TextView s = new TextView(a); s.setText(c.text); s.setTextColor(0xffe0e0e0); s.setTextSize(a.land ? 14 : 12); s.setMaxLines(2); s.setEllipsize(android.text.TextUtils.TruncateAt.END); a.shadow(s); tx.addView(s); }
    r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
    r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (c.click != null) c.click.run(); }});
    return r;
  }

  static TextView msg(MainActivity a, String s, boolean orange) { TextView t = new TextView(a); t.setTextColor(orange ? MainActivity.ORANGE : 0xffffffff); a.shadow(t); t.setText(s); return t; }
  static TextView link(MainActivity a, String s, View.OnClickListener c) { TextView t = msg(a, s, true); t.setFocusable(true); t.setBackground(a.focusBg(0x99000000)); t.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); t.setOnClickListener(c); return t; }
  static View scroll(MainActivity a, View v) { ScrollView s = new ScrollView(a); s.addView(v); return s; }
}
