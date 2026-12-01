package com.android.cts.kitsunebihome;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;

/** SpectrumU-style guide grid for Live TV. */
class LiveGuide {
  static final int HOURS = 6, PPM_DP_X10 = 35; // 3.5dp per minute
  // A thread per station can exhaust native memory when sort reveals many logos.
  static final java.util.concurrent.ThreadPoolExecutor logoWorker = new java.util.concurrent.ThreadPoolExecutor(
      4, 4, 30, java.util.concurrent.TimeUnit.SECONDS,
      new java.util.concurrent.ArrayBlockingQueue<Runnable>(256),
      new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());
  static final android.util.LruCache<String, Bitmap> logos = new android.util.LruCache<String, Bitmap>(4 * 1024 * 1024) {
    @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
  };
  static final int MAX_LOGO_BYTES = 2 * 1024 * 1024;
  static final java.util.concurrent.ExecutorService SORTER = java.util.concurrent.Executors.newSingleThreadExecutor();
  static String filter = "all"; // all, favs, slot0.., g:<group>

  static View build(final MainActivity a) {
    ChannelHealthJob.kick(a); // every path that shows Live TV (select, pager promotion, restore) builds it
    final PageRecord rec = a.owner();
    setPager(a, rec, null);
    if (filter.startsWith("g:")) filter = "all";
    final LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL);
    final LinearLayout bar = new LinearLayout(a); bar.setGravity(Gravity.CENTER_VERTICAL);
    final HorizontalScrollView bs = new HorizontalScrollView(a); bs.setHorizontalScrollBarEnabled(false); bs.addView(bar);
    root.addView(bs, new LinearLayout.LayoutParams(-1, -2));
    final TextView status = new TextView(a); status.setTextColor(0xffffffff); status.setPadding(a.dp(14), a.dp(2), a.dp(14), a.dp(2)); status.setTextSize(12); root.addView(status);
    final FrameLayout body = new FrameLayout(a); root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    final Runnable[] redraw = new Runnable[1];
    final int[] renderGeneration = {0};
    final TextView loading = new TextView(a); loading.setTextColor(0xffffffff); loading.setTextSize(18);
    loading.setGravity(Gravity.CENTER); loading.setPadding(a.dp(24), a.dp(24), a.dp(24), a.dp(24));
    final android.widget.ProgressBar loadBar = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal); loadBar.setMax(100); loadBar.setIndeterminate(true);
    loadBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Accent.get())); loadBar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Accent.get()));
    final LinearLayout loadingBox = new LinearLayout(a); loadingBox.setOrientation(LinearLayout.VERTICAL); loadingBox.setGravity(Gravity.CENTER);
    loadingBox.addView(loading, new LinearLayout.LayoutParams(-2, -2)); loadingBox.addView(loadBar, new LinearLayout.LayoutParams(a.dp(360), a.dp(10)));
    final Runnable showLoading = new Runnable() { public void run() {
      captureFocus(a, rec, body); ++renderGeneration[0]; setPager(a, rec, null);
      if (rec.pendingSort != null) rec.pendingSort.cancel(true);
      bar.setVisibility(View.GONE); status.setVisibility(View.GONE);
      body.removeAllViews(); loading.setText(DebugOverlay.guideLoading(DebugOverlay.enabled(a), LiveData.loadingStage));
      applyLoadBar(loadBar); if (loadingBox.getParent() != null) ((ViewGroup) loadingBox.getParent()).removeView(loadingBox); body.addView(loadingBox, new FrameLayout.LayoutParams(-1, -1));
    }};
    final Runnable[] startLoad = new Runnable[1];
    startLoad[0] = new Runnable() { public void run() {
      showLoading.run();
      LiveData.load(a, new LiveData.Progress() {
        public void progress(final String stage) {
          a.runOnUiThread(new Runnable() { public void run() {
            if (rec.alive() && !a.isFinishing() && !a.isDestroyed()) { loading.setText(DebugOverlay.guideLoading(DebugOverlay.enabled(a), stage)); applyLoadBar(loadBar); }
          }});
        }
        public void done() {
          a.runOnUiThread(new Runnable() { public void run() {
            if (rec.alive() && !a.isFinishing() && !a.isDestroyed()) redraw[0].run();
          }});
          // Publishing is an active-page side effect: decide on the UI thread, work off-thread, re-check before the follow-up.
          a.runOnUiThread(new Runnable() { public void run() {
            if (!rec.alive() || a.isFinishing() || a.isDestroyed()) return;
            rec.whenActiveLatest(-1000, new Runnable() { public void run() {
              if (!rec.active || !rec.alive()) return;
              new Thread(new Runnable() { public void run() {
                if (!rec.alive() || !rec.active) return;
                final long made = TvPublish.publish(a);
                if (made >= 0) a.runOnUiThread(new Runnable() { public void run() {
                  if (rec.alive() && rec.active && !a.isFinishing() && !a.isDestroyed()) TvPublish.requestBrowsable(a, made);
                }});
              }}).start();
            }});
          }});
        }
      });
    }};
    redraw[0] = new Runnable() { public void run() {
      if (!LiveData.ready || LiveData.loading) { startLoad[0].run(); return; }
      bar.removeAllViews();
      bar.addView(chip(a, "All", "all", redraw));
      for (int i = 0; i < LiveData.SLOTS; i++) bar.addView(chip(a, "Slot " + (i + 1), "slot" + i, redraw));
      bar.addView(chip(a, "Favorites", "favs", redraw));
      final int generation = ++renderGeneration[0];
      captureFocus(a, rec, body);
      setPager(a, rec, null);
      body.removeAllViews();
      bar.setVisibility(View.GONE); status.setVisibility(View.GONE);
      loading.setText(DebugOverlay.guideLoading(DebugOverlay.enabled(a), "Sorting channels..."));
      applyLoadBar(loadBar); if (loadingBox.getParent() != null) ((ViewGroup) loadingBox.getParent()).removeView(loadingBox); body.addView(loadingBox, new FrameLayout.LayoutParams(-1, -1));
      final List<LiveData.Channel> playlist = visible(a);
      final int mode = ChannelOrder.mode(a);
      final Context app = a.getApplicationContext();
      if (rec.pendingSort != null) rec.pendingSort.cancel(true);
      rec.pendingSort = SORTER.submit(new Runnable() { public void run() {
        ChannelOrder.Result result;
        try {
          result = ChannelOrder.attempt(mode == 0 ? null : ChannelOrder.bundled(app), playlist, mode);
        } catch (RuntimeException | LinkageError failure) {
          result = new ChannelOrder.Result(playlist, failure.getClass().getSimpleName());
        }
        final ChannelOrder.Result sorted = result;
        if (Thread.currentThread().isInterrupted()) return;
        // Read/parse channel health once on the existing sort worker, not twice
        // on the UI thread just as the incoming page starts animating.
        final HealthView health = healthView(app, sorted.channels);
        if (Thread.currentThread().isInterrupted()) return;
        a.runOnUiThread(new Runnable() { public void run() {
          if (!rec.alive() || a.isFinishing() || a.isDestroyed() || generation != renderGeneration[0]) return;
          if (!sorted.failure.isEmpty()) {
            android.util.Log.e("KitsunebiGuide", "Guide sort failed: " + sorted.failure);
            // A persisted bad mode must not crash every subsequent opening.
            rec.whenActiveLatest(-2000, new Runnable() { public void run() {
              a.getSharedPreferences("k", 0).edit().putInt("liveGuideOrder", 0).apply();
              Toast.makeText(a, "Channel order unavailable. Using default channel order.", Toast.LENGTH_LONG).show();
            }});
          }
          List<LiveData.Channel> channels = health.shown;

          // Do not reveal even cached/unsorted rows before the full load and sort.
          if (LiveData.loading || !LiveData.ready) { showLoading.run(); return; }
          captureFocus(a, rec, body);
          body.removeAllViews(); body.addView(grid(a, rec, redraw, channels, sorted.channels));
          watchHealth(a, rec, redraw, sorted.channels, generation, renderGeneration, health.signature);
          final List<LiveData.Channel> rendered = channels;
          rec.guideReturn = new Runnable() { public void run() {
            restoreFocus(a, rec, root, body, bar, generation, renderGeneration, rendered);
          }};
          restoreFocus(a, rec, root, body, bar, generation, renderGeneration, channels);
          bar.setVisibility(View.VISIBLE);
          status.setVisibility(DebugOverlay.enabled(a) || channels.isEmpty() ? View.VISIBLE : View.GONE);
        }});
      }});
      status.setText(LiveData.channels.isEmpty() ? "No channels available. Check Live TV Settings." : LiveData.channels.size() + " channels. " + LiveData.status);
    }};
    if (!LiveData.ready || LiveData.loading) startLoad[0].run();
    else redraw[0].run();
    return root;
  }

  static void noteFocus(GuidePager vs, String[] ids, int ix, boolean program, long anchor) {
    int sx = vs.timeX;
    GuideFocus.noteFocus(ids, ix, program, anchor, sx, vs.verticalOffset());
  }

  /** Records whether the live guide body held focus just before it is torn down. Placeholders never overwrite. */
  static void setPager(MainActivity a, PageRecord rec, GuidePager vs) {
    rec.guidePager = vs; if (rec.active) a.guidePager = vs;
  }

  static void captureFocus(MainActivity a, PageRecord rec, FrameLayout body) {
    GuidePager vs = rec.guidePager;
    if (!rec.active || vs == null || !vs.isAttachedToWindow()) return;
    int sx = vs.timeX;
    boolean had = body.hasFocus();
    GuideFocus.markBeforeRemoval(had, sx, vs.verticalOffset());
    if (had) armWatch(a, body);
  }

  /** Separates Android's automatic fallback focus after body removal from a real user move to a header. */
  static void armWatch(final MainActivity a, final FrameLayout body) {
    GuideFocus.Watch cur = GuideFocus.watch();
    if (cur != null && cur.body == body) return; // already armed for this body
    final View decor = a.getWindow().getDecorView();
    final android.view.ViewTreeObserver.OnGlobalFocusChangeListener[] fl = new android.view.ViewTreeObserver.OnGlobalFocusChangeListener[1];
    final View.OnAttachStateChangeListener[] al = new View.OnAttachStateChangeListener[1];
    Runnable cleanup = new Runnable() { public void run() {
      try { decor.getViewTreeObserver().removeOnGlobalFocusChangeListener(fl[0]); } catch (RuntimeException ignored) {}
      body.removeOnAttachStateChangeListener(al[0]);
    }};
    GuideFocus.arm(body, cleanup);
    final GuideFocus.Watch w = GuideFocus.watch();
    fl[0] = new android.view.ViewTreeObserver.OnGlobalFocusChangeListener() { public void onGlobalFocusChanged(View oldF, View newF) {
      if (newF == null) return;
      w.onChange(isDescendant(body, newF), oldF == null || !oldF.isAttachedToWindow() || isDescendant(body, oldF));
    }};
    al[0] = new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { GuideFocus.disarm(body); }
    };
    decor.getViewTreeObserver().addOnGlobalFocusChangeListener(fl[0]);
    body.addOnAttachStateChangeListener(al[0]);
  }

  static void restoreFocus(final MainActivity a, final PageRecord rec, final View root, final FrameLayout body, final View bar, final int generation, final int[] renderGeneration, final List<LiveData.Channel> channels) {
    final GuidePager vs = rec.guidePager;
    if (vs == null || vs.content == null) return;
    if (!rec.active) { rec.whenActiveLatest(-3000, new Runnable() { public void run() { restoreFocus(a, rec, root, body, bar, generation, renderGeneration, channels); }}); return; }
    vs.post(new Runnable() { public void run() {
      final boolean current = rec.active && rec.alive() && generation == renderGeneration[0] && rec.guidePager == vs && !a.isFinishing() && !a.isDestroyed();
      if (!current) return;
      String[] now = vs.content.ids;
      final String tuned = LiveData.lastTuned(a);
      int tunedRow = vs.content.uniqueIds.contains(tuned) ? GuideFocus.indexOf(now, tuned) : -1;
      final boolean returning = tunedRow >= 0 && !tuned.equals(rec.guideLastTuned);
      GuideFocus.Snapshot remembered = GuideFocus.get();
      final GuideFocus.Snapshot snapshot = returning
          ? new GuideFocus.Snapshot(now, tunedRow, false, 0, 0, vs.headerHeight + tunedRow * vs.rowHeight, true)
          : remembered;
      if (snapshot == null) return;
      View focus = a.getCurrentFocus();
      boolean inGrid = focus != null && isDescendant(vs, focus);
      boolean outside = focus != null && !inGrid;
      boolean auto = outside && snapshot.hadFocus && GuideFocus.autoFallback(body);
      if (!GuideFocus.mayRestore(snapshot, current, a.hasWindowFocus(), outside, inGrid, auto)) return;
      GuideFocus.disarm(body);
      final int row = GuideFocus.rowFor(snapshot, now);
      if (row < 0 || row >= now.length) return;
      int y = row == snapshot.index ? snapshot.scrollY : vs.headerHeight + row * vs.rowHeight - (vs.headerHeight + snapshot.index * vs.rowHeight - snapshot.scrollY);
      final int offset = GuideFocus.clamp(y, vs.headerHeight + now.length * vs.rowHeight, vs.getHeight());
      vs.content.setTimeX(snapshot.scrollX);
      vs.scrollOffset(offset);
      vs.requestRow(row, snapshot.program, snapshot.progAnchor, new GuidePager.Check() { public boolean valid() {
        return rec.active && rec.alive() && generation == renderGeneration[0] && rec.guidePager == vs;
      }}, new Runnable() { public void run() {
        if (returning) rec.guideLastTuned = tuned;
        vs.scrollOffset(offset);
      }}, false);
    }});
  }

  static boolean isDescendant(View parent, View v) {
    android.view.ViewParent p = v.getParent();
    while (p != null) { if (p == parent) return true; p = p.getParent(); }
    return v == parent;
  }

  static TextView chip(MainActivity a, String label, final String f, final Runnable[] redraw) {
    TextView t = new TextView(a); t.setText(label); t.setTextSize(a.land ? 16 : 14); t.setPadding(a.dp(12), a.dp(6), a.dp(12), a.dp(6));
    boolean on = f.equals(filter); t.setTextColor(on ? 0xffffffff : 0xff333333); t.setBackground(a.focusBg(on ? 0xff232f3e : 0xffdddddd)); t.setFocusable(true); t.setClickable(true);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMargins(a.dp(4), a.dp(4), a.dp(4), a.dp(4)); t.setLayoutParams(lp);
    if (f.length() > 0) t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { filter = f; redraw[0].run(); }});
    return t;
  }

  static void slotsDialog(final Context a, final Runnable[] redraw) {
    final EditText[] m = new EditText[LiveData.SLOTS], e = new EditText[LiveData.SLOTS];
    LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 8), OsdDialog.dpx(a, 16), OsdDialog.dpx(a, 8));
    for (int i = 0; i < LiveData.SLOTS; i++) {
      TextView h = new TextView(a); h.setText("Slot " + (i + 1)); l.addView(h);
      m[i] = new EditText(a); m[i].setHint("M3U / M3U8 URL"); m[i].setSingleLine(); m[i].setText(LiveData.m3u(a, i)); l.addView(m[i]);
      e[i] = new EditText(a); e[i].setHint("XMLTV URL (optional, else url-tvg from M3U)"); e[i].setSingleLine(); e[i].setText(LiveData.epg(a, i)); l.addView(e[i]);
    }
    ScrollView s = new ScrollView(a); s.addView(l);
    new OsdDialog.Builder(a).setTitle("Live TV playlists").setView(s).setPositiveButton("Save", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      for (int i = 0; i < LiveData.SLOTS; i++) LiveData.setSlot(a, i, m[i].getText().toString(), e[i].getText().toString());
      LauncherSync.changed(a); }}).setNegativeButton("Cancel", null).show();
  }

  /** Real stage percent while the guide loads; unknown (sorting or not started) stays indeterminate. */
  static void applyLoadBar(android.widget.ProgressBar bar) {
    int p = LiveData.loadPercent;
    if (p < 0) { bar.setIndeterminate(true); } else { bar.setIndeterminate(false); bar.setProgress(p); }
  }

  /** Default ON. Only confirmed off-air channels are hidden; they come back when probes or tunes see them live. */
  /** Re-evaluate the filter when health/expiry/toggle changes while the guide is open (checked off the UI thread). */
  static void watchHealth(final MainActivity a, final PageRecord rec, final Runnable[] redraw, final List<LiveData.Channel> all, final int generation, final int[] renderGeneration, final String sig) {
    final Context app = a.getApplicationContext();
    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { public void run() {
      if (!rec.alive() || a.isFinishing() || a.isDestroyed() || generation != renderGeneration[0]) return;
      final Runnable self = this;
      if (!rec.active) { new Handler(Looper.getMainLooper()).postDelayed(self, HEALTH_POLL_MS); return; } // offscreen: no work, no redraw
      new Thread(new Runnable() { public void run() {
        final boolean changed = !sig.equals(hideSig(app, all));
        a.runOnUiThread(new Runnable() { public void run() {
          if (!rec.alive() || a.isFinishing() || a.isDestroyed() || generation != renderGeneration[0]) return;
          if (changed) { if (rec.active) redraw[0].run(); else rec.whenActiveLatest(-3100, new Runnable() { public void run() { redraw[0].run(); }}); } else new Handler(Looper.getMainLooper()).postDelayed(self, HEALTH_POLL_MS);
        }});
      }}, "KitsunebiGuideHealthWatch").start();
    }}, HEALTH_POLL_MS);
  }
  static final long HEALTH_POLL_MS = 60 * 1000L;

  static boolean hideOffAir(Context c) { return c.getSharedPreferences("k", 0).getBoolean("hideOffAir", true); }

  static List<LiveData.Channel> visible(Context c) {
    List<LiveData.Channel> o = new ArrayList<LiveData.Channel>(); Set<String> fav = LiveData.favs(c);
    synchronized (LiveData.channels) { for (LiveData.Channel ch : LiveData.channels) {
      if (ch == null) continue;
      boolean ok = filter.equals("all") || (filter.equals("favs") && fav.contains(ch.id)) || (filter.startsWith("slot") && filter.equals("slot" + ch.slot)) || (filter.startsWith("g:") && filter.substring(2).equals(ch.group));
      if (ok) o.add(ch); } }
    return o;
  }

  static View grid(final MainActivity a, final PageRecord rec, final Runnable[] redraw, final List<LiveData.Channel> chs) { return grid(a, rec, redraw, chs, chs); }

  /** One consistent worker-owned snapshot for filtering and the initial health watch. */
  static final class HealthView {
    final List<LiveData.Channel> shown;
    final String signature;
    HealthView(List<LiveData.Channel> shown, String signature) { this.shown = shown; this.signature = signature; }
  }
  static HealthView healthView(Context app, List<LiveData.Channel> all) {
    if (!hideOffAir(app)) return new HealthView(all, "");
    List<LiveData.Channel> shown = new ArrayList<LiveData.Channel>(all.size());
    StringBuilder signature = new StringBuilder();
    for (int i = 0; i < all.size(); i++) {
      if (Thread.currentThread().isInterrupted()) return new HealthView(Collections.<LiveData.Channel>emptyList(), "");
      LiveData.Channel channel = all.get(i);
      if (OnAirPolicy.hidden(ChannelHealth.onAir(app, channel))) signature.append(i).append(',');
      else shown.add(channel);
    }
    return new HealthView(shown, signature.toString());
  }

  /** Signature of which channels Hide Off-Air currently hides; read fresh from the health store (any process). */
  static String hideSig(Context app, List<LiveData.Channel> all) {
    if (!hideOffAir(app)) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < all.size(); i++) if (OnAirPolicy.hidden(ChannelHealth.onAir(app, all.get(i)))) sb.append(i).append(',');
    return sb.toString();
  }

  static View grid(final MainActivity a, final PageRecord rec, final Runnable[] redraw, final List<LiveData.Channel> chs, final List<LiveData.Channel> full) {
    GuidePager vs = new GuidePager(a, a.dp(64) + 2); vs.owner = rec; setPager(a, rec, vs);
    GuideRows model = new GuideRows(a, rec, vs, chs, full, redraw); vs.content = model; vs.setAdapter(model);
    return model.root;
  }

  static View cell(MainActivity a, String title, float w, int h, View.OnClickListener c, View.OnLongClickListener l, boolean now) {
    TextView t = new TextView(a); t.setText(title); t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.END); t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(a.dp(8), 0, a.dp(8), 0); t.setTextSize(a.land ? 15 : 13);
    t.setTextColor(0xff222222); t.setBackground(a.focusBg(title.length() == 0 ? 0xfff0f0f0 : now ? 0xffffe0b0 : 0xffffffff));
    if (c != null) { t.setFocusable(true); t.setClickable(true); t.setOnClickListener(c); t.setOnLongClickListener(l); }
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(2, Math.round(w) - 2), h); lp.setMargins(1, 1, 1, 1); t.setLayoutParams(lp); return t;
  }

  static void loadLogo(final android.app.Activity a, final String url, final ImageView iv) {
    iv.setTag(url); iv.setImageDrawable(null);
    if (url == null || !url.startsWith("http")) return;
    Bitmap b = logos.get(url); if (b != null) { iv.setImageBitmap(b); return; }
    logoWorker.execute(new Runnable() { public void run() {
      HttpURLConnection cn = null;
      try {
        if (a.isFinishing() || a.isDestroyed()) return;
        cn = (HttpURLConnection) new URL(url).openConnection();
        cn.setConnectTimeout(8000); cn.setReadTimeout(8000);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (InputStream in = cn.getInputStream()) {
          byte[] chunk = new byte[8192]; int read;
          while ((read = in.read(chunk)) != -1) {
            if (bytes.size() + read > MAX_LOGO_BYTES) return;
            bytes.write(chunk, 0, read);
          }
        }
        byte[] encoded = bytes.toByteArray();
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(encoded, 0, encoded.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return;
        o.inSampleSize = 1;
        while (o.outWidth / o.inSampleSize > 128 || o.outHeight / o.inSampleSize > 128) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        final Bitmap bm = BitmapFactory.decodeByteArray(encoded, 0, encoded.length, o);
        if (bm != null) {
          logos.put(url, bm);
          a.runOnUiThread(new Runnable() { public void run() {
            if (url.equals(iv.getTag()) && iv.isAttachedToWindow() && !a.isFinishing() && !a.isDestroyed()) iv.setImageBitmap(bm);
          }});
        }
      } catch (Exception | LinkageError unavailable) {
        // Missing logos never block guide preparation or playback.
      } finally { if (cn != null) cn.disconnect(); }
    }});
  }

  /** Tries each candidate (http/https/content/android.resource) in order; shows fallback if none decode. */
  static void loadLogoCandidates(final android.app.Activity a, final java.util.List<String> urls, final android.graphics.drawable.Drawable fallback, final ImageView iv) {
    final String tag = (urls == null || urls.isEmpty() ? "fb" : urls.get(0)) + "#" + System.identityHashCode(iv);
    iv.setTag(tag); iv.setImageDrawable(fallback);
    if (urls == null || urls.isEmpty()) return;
    final java.util.List<String> list = new java.util.ArrayList<String>(urls);
    for (String u : list) { Bitmap hit = logos.get(u); if (hit != null) { iv.setImageBitmap(hit); return; } }
    logoWorker.execute(new Runnable() { public void run() {
      for (final String u : list) {
        if (a.isFinishing() || a.isDestroyed()) return;
        final Bitmap bm = fetchBounded(a, u);
        if (bm == null) continue;
        logos.put(u, bm);
        a.runOnUiThread(new Runnable() { public void run() {
          if (tag.equals(iv.getTag()) && iv.isAttachedToWindow() && !a.isFinishing() && !a.isDestroyed()) iv.setImageBitmap(bm);
        }});
        return;
      }
    }});
  }

  static Bitmap fetchBounded(android.content.Context c, String u) {
    String low = u.toLowerCase(java.util.Locale.US);
    if (!(low.startsWith("http://") || low.startsWith("https://") || low.startsWith("content://") || low.startsWith("android.resource://"))) return null;
    HttpURLConnection cn = null;
    try {
      InputStream raw;
      if (low.startsWith("http")) { cn = (HttpURLConnection) new URL(u).openConnection(); cn.setConnectTimeout(8000); cn.setReadTimeout(8000); raw = cn.getInputStream(); }
      else raw = c.getContentResolver().openInputStream(android.net.Uri.parse(u));
      if (raw == null) return null;
      java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
      try (InputStream in = raw) {
        byte[] chunk = new byte[8192]; int read;
        while ((read = in.read(chunk)) != -1) { if (bytes.size() + read > MAX_LOGO_BYTES) return null; bytes.write(chunk, 0, read); }
      }
      byte[] enc = bytes.toByteArray();
      BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(enc, 0, enc.length, o);
      if (o.outWidth <= 0 || o.outHeight <= 0) return null;
      o.inSampleSize = 1;
      while (o.outWidth / o.inSampleSize > 128 || o.outHeight / o.inSampleSize > 128) o.inSampleSize *= 2;
      o.inJustDecodeBounds = false;
      return BitmapFactory.decodeByteArray(enc, 0, enc.length, o);
    } catch (Exception | LinkageError e) { return null; }
    finally { if (cn != null) cn.disconnect(); }
  }
}
