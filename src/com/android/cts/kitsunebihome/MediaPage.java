package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.File;

/** Video (/Movies/), Music and Audiobooks lists backed by MediaStore, played by PlayerActivity (libVLC). */
class MediaPage {
  static View build(final MainActivity a, final String kind) {
    ScrollView sc = new ScrollView(a); LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8)); sc.addView(l);
    final List<String> uris = new ArrayList<String>(), titles = new ArrayList<String>();
    if (!kind.equals("video")) return folders(a, kind, l, sc);
    for (String e : a.sp.getString("lib_" + kind, "").split("\n")) { int t = e.indexOf('\t'); if (t > 0) { uris.add(e.substring(0, t)); titles.add(e.substring(t + 1)); } }
    final int nd = a.sp.getBoolean("default_" + kind, true) ? defaults(kind, uris, titles) : 0;
    if (uris.isEmpty()) { TextView t = new TextView(a); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); t.setText("Your library is empty. Open Libraries & Paths from the menu (or press X) to add videos."); t.setPadding(a.dp(4), a.dp(16), a.dp(4), 0); l.addView(t); }
    for (int i = 0; i < uris.size(); i++) {
      final int ix = i; TextView t = new TextView(a); t.setText(titles.get(i)); t.setTextSize(a.land ? 20 : 16); t.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
      t.setFocusable(true); t.setClickable(true); t.setBackground(a.focusBg(0x88000000)); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000);
      t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { if (ix >= nd) a.removeMedia(kind, ix - nd); return true; }});
      t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        play(a, uris, titles, ix, false); }});
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = a.dp(4); l.addView(t, lp);
    }
    return sc;
  }

  static TextView row(MainActivity a, String text, int color, int sizeSp, int bg) {
    TextView t = new TextView(a); t.setText(text); t.setTextSize(sizeSp); t.setTextColor(color); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000);
    t.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); t.setFocusable(true); t.setClickable(true); t.setBackground(a.focusBg(bg)); return t;
  }
  static boolean isAudio(String mime, String name) {
    if (mime != null && mime.startsWith("audio/")) return true;
    String n = name.toLowerCase(Locale.US);
    for (String x : new String[]{".mp3", ".flac", ".ogg", ".opus", ".m4a", ".m4b", ".aac", ".wav", ".wma"}) if (n.endsWith(x)) return true;
    return false;
  }
  static void walk(MainActivity a, Uri tree, String docId, String path, int depth, Map<String, List<String[]>> out) {
    Uri ch = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
    Cursor c = null; List<String[]> files = new ArrayList<String[]>(); List<String[]> dirs = new ArrayList<String[]>();
    try {
      c = a.getContentResolver().query(ch, new String[]{"document_id", "_display_name", "mime_type"}, null, null, null);
      while (c != null && c.moveToNext()) {
        String id = c.getString(0), nm = c.getString(1), mt = c.getString(2);
        if (nm == null) continue;
        if ("vnd.android.document/directory".equals(mt)) dirs.add(new String[]{id, nm});
        else if (isAudio(mt, nm)) files.add(new String[]{android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), nm});
      }
    } catch (Throwable e) {} finally { if (c != null) c.close(); }
    Comparator<String[]> cmp = new Comparator<String[]>() { public int compare(String[] x, String[] y) { return x[1].compareToIgnoreCase(y[1]); } };
    Collections.sort(files, cmp); Collections.sort(dirs, cmp);
    if (!files.isEmpty()) out.put(path, files);
    if (depth < 8) for (String[] dd : dirs) walk(a, tree, dd[0], path.length() == 0 ? dd[1] : path + " / " + dd[1], depth + 1, out);
  }
  static String strip(String n) { int d = n.lastIndexOf('.'); return d > 0 ? n.substring(0, d) : n; }
  static View folders(final MainActivity a, final String kind, final LinearLayout l, ScrollView sc) {
    final List<String[]> entries = new ArrayList<String[]>();
    final boolean ab = kind.equals("audiobooks");
    final File defDir = new File(ROOT + (ab ? "Audiobooks" : "Music"));
    final List<String[]> defs = new ArrayList<String[]>();
    File[] dfs = a.sp.getBoolean("default_" + kind, true) ? defDir.listFiles() : null;
    if (dfs != null) {
      Arrays.sort(dfs); boolean loose = false;
      for (File f : dfs) { if (f.isDirectory() && ab) defs.add(new String[]{"file:" + f.getAbsolutePath(), f.getName()}); else if (f.isFile() && isAudio(null, f.getName())) loose = true; }
      if (!ab) { if (loose || dfs.length > 0) defs.add(0, new String[]{"file:" + defDir.getAbsolutePath(), "Kitsunebi/Music"}); }
      else if (loose) defs.add(0, new String[]{"file:" + defDir.getAbsolutePath() + "#loose", "Audiobooks"});
    }
    final int nd = defs.size();
    entries.addAll(defs);
    for (String e : a.sp.getString("lib_" + kind, "").split("\n")) { int t = e.indexOf('\t'); if (t > 0) entries.add(new String[]{e.substring(0, t), e.substring(t + 1)}); }
    if (entries.isEmpty()) { TextView t = new TextView(a); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000);
      t.setText(kind.equals("music") ? "Your library is empty. Open Libraries & Paths from the menu (or press X) to add music folders." : "Your library is empty. Open Libraries & Paths from the menu (or press X), one folder per book.");
      t.setPadding(a.dp(4), a.dp(16), a.dp(4), 0); l.addView(t); return sc; }
    final TextView st = new TextView(a); st.setText("Scanning..."); st.setTextColor(0xffffffff); st.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); st.setPadding(a.dp(4), a.dp(8), a.dp(4), 0); l.addView(st);
    final PageRecord rec = a.owner();
    new Thread(new Runnable() { public void run() {
      final List<Map<String, List<String[]>>> res = new ArrayList<Map<String, List<String[]>>>();
      for (String[] en : entries) {
        Map<String, List<String[]>> m = new LinkedHashMap<String, List<String[]>>();
        if (en[0].startsWith("file:")) { String pth = en[0].substring(5); boolean lo = pth.endsWith("#loose"); if (lo) pth = pth.substring(0, pth.length() - 6); File fd = new File(pth);
          if (lo) { File[] ff = fd.listFiles(); if (ff == null) ff = new File[0]; Arrays.sort(ff); List<String[]> fl = new ArrayList<String[]>(); for (File f : ff) if (f.isFile() && isAudio(null, f.getName())) fl.add(new String[]{Uri.fromFile(f).toString(), f.getName()}); m.put("", fl); }
          else walkFile(fd, "", 0, m); res.add(m); continue; }
        try { Uri tree = Uri.parse(en[0]); walk(a, tree, android.provider.DocumentsContract.getTreeDocumentId(tree), "", 0, m); } catch (Throwable e) {}
        res.add(m);
      }
      a.runOnUiThread(new Runnable() { public void run() {
        if ((rec != null && !rec.alive()) || a.isFinishing() || a.isDestroyed()) return;
        l.removeView(st);
        for (int ei = 0; ei < entries.size(); ei++) {
          final int ex = ei; final Map<String, List<String[]>> m = res.get(ei);
          int count = 0; for (List<String[]> f : m.values()) count += f.size();
          if (kind.equals("audiobooks")) {
            TextView t = row(a, entries.get(ei)[1] + "  (" + count + " files)", 0xffffffff, a.land ? 20 : 16, 0x88000000);
            final List<String> us = new ArrayList<String>(), ts = new ArrayList<String>();
            for (List<String[]> f : m.values()) for (String[] x : f) { us.add(x[0]); ts.add(strip(x[1])); }
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { play(a, us, ts, 0); }});
            t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { if (ex >= nd) a.removeMedia(kind, ex - nd); return true; }});
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = a.dp(4); l.addView(t, lp);
          } else {
            TextView h = row(a, "\uD83D\uDCC1 " + entries.get(ei)[1] + "  (" + count + ")", Accent.get(), a.land ? 20 : 17, 0x88000000);
            h.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { if (ex >= nd) a.removeMedia(kind, ex - nd); return true; }});
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2); hp.topMargin = a.dp(8); hp.bottomMargin = a.dp(4); l.addView(h, hp);
            for (Map.Entry<String, List<String[]>> g : m.entrySet()) {
              if (g.getKey().length() > 0) { TextView sh = new TextView(a); sh.setText(g.getKey()); sh.setTextColor(0xffffffff); sh.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); sh.setPadding(a.dp(16), a.dp(8), a.dp(8), a.dp(2)); l.addView(sh); }
              final List<String> us = new ArrayList<String>(), ts = new ArrayList<String>();
              for (String[] x : g.getValue()) { us.add(x[0]); ts.add(strip(x[1])); }
              for (int i = 0; i < us.size(); i++) {
                final int ix = i; TextView t = row(a, ts.get(i), 0xffffffff, a.land ? 18 : 15, 0x88000000);
                t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { play(a, us, ts, ix, true); }});
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = a.dp(4); lp.leftMargin = a.dp(8); l.addView(t, lp);
              }
            }
          }
        }
      }});
    }}).start();
    return sc;
  }
  static void play(MainActivity a, List<String> us, List<String> ts, int ix) { play(a, us, ts, ix, false); }
  static void play(MainActivity a, List<String> us, List<String> ts, int ix, boolean music) {
    if (us.isEmpty()) return;
    final PageRecord owner = a.owner();
    new Thread(() -> {
      Intent intent = null;
      try {
        intent = playbackIntent(a,us,ts,ix,music);
        final Intent ready = intent;
        a.runOnUiThread(() -> {
          if (a.isFinishing() || a.isDestroyed() || (owner != null && !owner.alive())) { PlayerPlaylist.cancel(a,ready); return; }
          try { a.startActivity(ready); }
          catch (RuntimeException e) { PlayerPlaylist.cancel(a,ready); Toast.makeText(a,"Cannot open playback",Toast.LENGTH_LONG).show(); }
        });
      } catch (java.io.IOException | RuntimeException e) {
        PlayerPlaylist.cancel(a,intent);
        a.runOnUiThread(() -> { if (!a.isFinishing() && !a.isDestroyed()) Toast.makeText(a,"Cannot prepare playback. " + e.getMessage(),Toast.LENGTH_LONG).show(); });
      }
    },"media-player-handoff").start();
  }
  static Intent playbackIntent(Context context, List<String> uris, List<String> titles, int index, boolean music) throws java.io.IOException {
    return PlayerPlaylist.write(context,PlayerPlaylist.media(uris,titles,index,music));
  }

  static final String ROOT = "/sdcard/Kitsunebi/";
  static int defaults(String kind, List<String> uris, List<String> titles) {
    File[] fs = new File(ROOT + "Movies").listFiles(); int n = 0;
    if (fs == null) return 0;
    Arrays.sort(fs);
    List<String> u2 = new ArrayList<String>(uris), t2 = new ArrayList<String>(titles); uris.clear(); titles.clear();
    for (File f : fs) if (f.isFile()) { uris.add(Uri.fromFile(f).toString()); titles.add(f.getName()); n++; }
    uris.addAll(u2); titles.addAll(t2); return n;
  }
  static void walkFile(File dir, String path, int depth, Map<String, List<String[]>> out) {
    File[] fs = dir.listFiles(); if (fs == null) return;
    Arrays.sort(fs); List<String[]> files = new ArrayList<String[]>();
    for (File f : fs) if (f.isFile() && isAudio(null, f.getName())) files.add(new String[]{Uri.fromFile(f).toString(), f.getName()});
    if (!files.isEmpty()) out.put(path, files);
    if (depth < 8) for (File f : fs) if (f.isDirectory()) walkFile(f, path.length() == 0 ? f.getName() : path + " / " + f.getName(), depth + 1, out);
  }
}
