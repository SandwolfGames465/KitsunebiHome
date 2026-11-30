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
  static final int MAX_ROWS = 150, HOURS = 6, PPM_DP_X10 = 35; // 3.5dp per minute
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
    final Runnable showLoading = new Runnable() { public void run() {
      captureFocus(a, rec, body); ++renderGeneration[0]; setPager(a, rec, null);
      if (rec.pendingSort != null) rec.pendingSort.cancel(true);
      bar.setVisibility(View.GONE); status.setVisibility(View.GONE);
      body.removeAllViews(); loading.setText(DebugOverlay.guideLoading(DebugOverlay.enabled(a), LiveData.loadingStage));
      body.addView(loading, new FrameLayout.LayoutParams(-1, -1));
    }};
    final Runnable[] startLoad = new Runnable[1];
    startLoad[0] = new Runnable() { public void run() {
      showLoading.run();
      LiveData.load(a, new LiveData.Progress() {
        public void progress(final String stage) {
          a.runOnUiThread(new Runnable() { public void run() {
            if (rec.alive() && !a.isFinishing() && !a.isDestroyed()) loading.setText(DebugOverlay.guideLoading(DebugOverlay.enabled(a), stage));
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
      body.addView(loading, new FrameLayout.LayoutParams(-1, -1));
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
          List<LiveData.Channel> channels = sorted.channels;
          if (channels.size() > MAX_ROWS) channels = new ArrayList<LiveData.Channel>(channels.subList(0, MAX_ROWS));
          // Do not reveal even cached/unsorted rows before the full load and sort.
          if (LiveData.loading || !LiveData.ready) { showLoading.run(); return; }
          captureFocus(a, rec, body);
          body.removeAllViews(); body.addView(grid(a, rec, redraw, channels));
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
    int sx = vs.getTag() instanceof HorizontalScrollView ? ((HorizontalScrollView) vs.getTag()).getScrollX() : 0;
    GuideFocus.noteFocus(ids, ix, program, anchor, sx, vs.getScrollY());
  }

  /** Records whether the live guide body held focus just before it is torn down. Placeholders never overwrite. */
  static void setPager(MainActivity a, PageRecord rec, GuidePager vs) {
    rec.guidePager = vs; if (rec.active) a.guidePager = vs;
  }

  static void captureFocus(MainActivity a, PageRecord rec, FrameLayout body) {
    GuidePager vs = rec.guidePager;
    if (!rec.active || vs == null || !vs.isAttachedToWindow()) return;
    int sx = vs.getTag() instanceof HorizontalScrollView ? ((HorizontalScrollView) vs.getTag()).getScrollX() : 0;
    boolean had = body.hasFocus();
    GuideFocus.markBeforeRemoval(had, sx, vs.getScrollY());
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
    final GuideFocus.Snapshot s = GuideFocus.get();
    if (s == null) return;
    final String[] now = new String[channels.size()];
    for (int i = 0; i < now.length; i++) now[i] = channels.get(i).id;
    final GuidePager vs = rec.guidePager;
    if (!rec.active) { rec.whenActive(new Runnable() { public void run() { restoreFocus(a, rec, root, body, bar, generation, renderGeneration, channels); }}); return; }
    if (vs == null) return;
    vs.post(new Runnable() { public void run() {
      boolean current = rec.active && rec.alive() && generation == renderGeneration[0] && rec.guidePager == vs && !a.isFinishing() && !a.isDestroyed();
      // Activity-wide focus: the guide root does not contain the ribbon, search or tab buttons.
      View f = a.getCurrentFocus();
      boolean inGrid = f != null && isDescendant(vs, f);
      boolean outside = f != null && !inGrid;
      boolean auto = outside && s.hadFocus && GuideFocus.autoFallback(body);
      boolean allow = GuideFocus.mayRestore(s, current, a.hasWindowFocus(), outside, inGrid, auto);
      if (current) GuideFocus.disarm(body);
      if (!allow) return;
      int row = GuideFocus.rowFor(s, now);
      if (row < 0 || row >= vs.channelCells.size()) return;
      int content = vs.getChildCount() > 0 ? vs.getChildAt(0).getHeight() : 0;
      // keep the channel at the same on-screen offset when it moved to a different index
      int y = row == s.index ? s.scrollY : row * vs.rowHeight - (s.index * vs.rowHeight - s.scrollY);
      y = GuideFocus.clamp(y, content, vs.getHeight());
      vs.scrollTo(vs.getScrollX(), y);
      HorizontalScrollView hs = vs.getTag() instanceof HorizontalScrollView ? (HorizontalScrollView) vs.getTag() : null;
      if (hs != null) hs.scrollTo(s.scrollX, hs.getScrollY());
      View target = vs.channelCells.get(row);
      if (s.program) {
        View pr = vs.programmeRows.get(row);
        if (pr instanceof ViewGroup) {
          ViewGroup g = (ViewGroup) pr; int n = g.getChildCount(); long[] st = new long[n], en = new long[n]; View[] cells = new View[n]; int k = 0;
          for (int i = 0; i < n; i++) { Object t = g.getChildAt(i).getTag(); if (t instanceof long[] && g.getChildAt(i).isFocusable()) { st[k] = ((long[]) t)[0]; en[k] = ((long[]) t)[1]; cells[k++] = g.getChildAt(i); } }
          if (k > 0) { int pi = GuideFocus.programIndex(java.util.Arrays.copyOf(st, k), java.util.Arrays.copyOf(en, k), s.progAnchor); if (pi >= 0) target = cells[pi]; }
        }
      }
      target.requestFocus();
      vs.scrollTo(vs.getScrollX(), y);
      if (hs != null) hs.scrollTo(s.scrollX, hs.getScrollY());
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

  static List<LiveData.Channel> visible(Context c) {
    List<LiveData.Channel> o = new ArrayList<LiveData.Channel>(); Set<String> fav = LiveData.favs(c);
    synchronized (LiveData.channels) { for (LiveData.Channel ch : LiveData.channels) {
      if (ch == null) continue;
      boolean ok = filter.equals("all") || (filter.equals("favs") && fav.contains(ch.id)) || (filter.startsWith("slot") && filter.equals("slot" + ch.slot)) || (filter.startsWith("g:") && filter.substring(2).equals(ch.group));
      if (ok) o.add(ch); } }
    return o;
  }

  static View grid(final MainActivity a, final PageRecord rec, final Runnable[] redraw, final List<LiveData.Channel> chs) {
    final Set<String> fav = LiveData.favs(a);
    final float ppm = a.dp(PPM_DP_X10) / 10f; final int rowH = a.dp(64), chW = a.dp(a.land ? 170 : 130);
    long now = System.currentTimeMillis(); final long t0 = GuideTimeline.floorSlot(now);
    final GuidePager vs = new GuidePager(a, rowH + 2); setPager(a, rec, vs); LinearLayout both = new LinearLayout(a); vs.addView(both);
    LinearLayout names = new LinearLayout(a); names.setOrientation(LinearLayout.VERTICAL); both.addView(names, new LinearLayout.LayoutParams(chW, -2));
    final HorizontalScrollView hs = new HorizontalScrollView(a) { @Override public boolean onTouchEvent(android.view.MotionEvent e) { return false; } @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) { return false; } }; vs.setTag(hs); both.addView(hs, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout rows = new LinearLayout(a); rows.setOrientation(LinearLayout.VERTICAL);
    final FrameLayout gridFrame = new FrameLayout(a); gridFrame.addView(rows, new FrameLayout.LayoutParams(-2, -2)); hs.addView(gridFrame, new FrameLayout.LayoutParams(-2, -2));
    final List<LinearLayout> chCells = new ArrayList<LinearLayout>();
    final int[] lastColors = new int[chs.size()];
    // header
    TextView corner = new TextView(a); corner.setTextColor(0xffffffff); corner.setText("Channels"); corner.setGravity(Gravity.CENTER_VERTICAL); corner.setPadding(a.dp(8), 0, 0, 0); names.addView(corner, new LinearLayout.LayoutParams(-1, a.dp(32)));
    LinearLayout th = new LinearLayout(a); SimpleDateFormat f = ClockFormat.timeFormatter(a);
    for (int i = 0; i < HOURS * 2; i++) { TextView t = new TextView(a); t.setTextColor(0xff222222); t.setText(f.format(new Date(t0 + i * 30 * 60000L))); t.setPadding(a.dp(6), 0, 0, 0); t.setGravity(Gravity.CENTER_VERTICAL); t.setBackgroundColor(i % 2 == 0 ? 0xffeeeeee : 0xffe2e2e2); th.addView(t, new LinearLayout.LayoutParams(GuideTimeline.slotWidth(ppm), a.dp(32))); }
    rows.addView(th);
    final String[] uris = new String[chs.size()], titles = new String[chs.size()], subs = new String[chs.size()], ids = new String[chs.size()];
    for (int i = 0; i < chs.size(); i++) { ids[i] = chs.get(i).id; uris[i] = chs.get(i).url; titles[i] = chs.get(i).name; subs[i] = LiveData.nowNextText(a,chs.get(i).id); }
    // Reformat mounted slot labels and captured Next subtitles without rebuilding rows,
    // changing scroll offsets, or asking Android to select a different focused view.
    final ClockEvents clockEvents = new ClockEvents(a, new Runnable() { public void run() {
      SimpleDateFormat format = ClockFormat.timeFormatter(a);
      for (int i=0;i<th.getChildCount();i++)
        ((TextView)th.getChildAt(i)).setText(format.format(new Date(t0+i*30*60000L)));
      for (int i=0;i<chs.size();i++) subs[i]=LiveData.nowNextText(a,chs.get(i).id);
    }});
    vs.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) { clockEvents.start(); }
      public void onViewDetachedFromWindow(View v) { clockEvents.stop(); }
    });
    for (int i = 0; i < chs.size(); i++) {
      final int ix = i; final LiveData.Channel ch = chs.get(i);
      LinearLayout cc = new LinearLayout(a); cc.setGravity(Gravity.CENTER_VERTICAL); cc.setPadding(a.dp(4), 0, a.dp(4), 0); cc.setFocusable(true); cc.setClickable(true); lastColors[i] = ChannelHealth.color(a, ch); cc.setBackground(a.focusBg(lastColors[i])); chCells.add(cc);
      ImageView iv = new ImageView(a); cc.addView(iv, new LinearLayout.LayoutParams(a.dp(36), a.dp(36))); loadLogo(a, ch.logo, iv);
      LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(a.dp(4), 0, 0, 0);
      TextView num = new TextView(a); num.setText(ch.number.isEmpty() ? "" : ch.number); num.setTag("channelNumber"); num.setTextColor(0xffffb54a); num.setTypeface(Typeface.DEFAULT_BOLD); num.setSingleLine(); num.setTextSize(a.land ? 17 : 14); col.addView(num);
      TextView nm = new TextView(a); nm.setText((fav.contains(ch.id) ? "\u2605 " : "") + ch.name); nm.setTextColor(0xffffffff); nm.setMaxLines(1); nm.setEllipsize(TextUtils.TruncateAt.END); nm.setTextSize(a.land ? 15 : 12); col.addView(nm);
      cc.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
      View.OnClickListener play = new View.OnClickListener() { public void onClick(View v) { Intent in = new Intent(a, PlayerActivity.class); in.putExtra("uris", uris); in.putExtra("channel_ids", ids); in.putExtra("titles", titles); in.putExtra("subs", subs); in.putExtra("index", ix); in.putExtra("live", true); a.startActivity(in); }};
      View.OnLongClickListener favl = new View.OnLongClickListener() { public boolean onLongClick(View v) {
        boolean on = LiveData.toggleFav(a, ch.id); Toast.makeText(a, on ? "Added to favorites" : "Removed from favorites", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() { public void run() { final long made = TvPublish.publish(a); if (made >= 0) a.runOnUiThread(new Runnable() { public void run() { TvPublish.requestBrowsable(a, made); }}); }}).start();
        redraw[0].run(); return true; }};
      cc.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean has) { if (has) noteFocus(vs, ids, ix, false, 0); }});
      vs.channelCells.add(cc);
      cc.setOnClickListener(play); cc.setOnLongClickListener(favl); LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, rowH); clp.setMargins(0, 1, 0, 1); names.addView(cc, clp);
      LinearLayout row = new LinearLayout(a); long end = t0 + HOURS * 3600000L, cur = t0;
      List<LiveData.Prog> pl = LiveData.progs.get(ch.id);
      if (pl != null) synchronized (LiveData.progs) { for (LiveData.Prog p : pl) {
        if (p.stop <= cur || p.start >= end) continue;
        if (p.start > cur) { row.addView(cell(a, "", (p.start - cur) / 60000f * ppm, rowH, null, null, false)); cur = p.start; }
        long e2 = Math.min(p.stop, end); View pc = cell(a, p.title, (e2 - cur) / 60000f * ppm, rowH, play, favl, p.start <= System.currentTimeMillis() && p.stop > System.currentTimeMillis());
        final long ps = cur, pe = e2; pc.setTag(new long[] {ps, pe});
        pc.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean has) { if (has) noteFocus(vs, ids, ix, true, ps); }});
        row.addView(pc); cur = e2; } }
      if (cur < end) row.addView(cell(a, pl == null ? "No guide data" : "", (end - cur) / 60000f * ppm, rowH, play, favl, false));
      vs.programmeRows.add(row);
      row.setGravity(Gravity.CENTER_VERTICAL); rows.addView(row, new LinearLayout.LayoutParams(-2, rowH + 2));
    }
    final int hdr = a.dp(32), lineW = Math.max(2, a.dp(2));
    final Runnable minute = new Runnable() { public void run() {
      for (int i = 0; i < chCells.size(); i++) {
        int c = ChannelHealth.color(a, chs.get(i));
        if (c != lastColors[i]) { lastColors[i] = c; chCells.get(i).setBackground(a.focusBg(c)); }
      }
    }};
    GuideNowLine line = new GuideNowLine(a, t0, ppm, HOURS, minute);
    FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(lineW, -1); llp.topMargin = hdr;
    gridFrame.addView(line, llp);
    return vs;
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
