package com.android.cts.kitsunebihome;

import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Optional Files tab. MainActivity: new FilesPage(a) on select, call back() from onBackPressed, detach() when leaving. */
class FilesPage extends LinearLayout {
  private static final ExecutorService IO = Executors.newSingleThreadExecutor();
  private final MainActivity a;
  private final LinearLayout list;
  private final TextView status;
  private File dir;  // null = root list
  int generation;
  boolean detached;
  private AtomicBoolean cancel = new AtomicBoolean();
  private String focusName;
  private boolean pendingFocus;  // set only by explicit content navigation

  boolean dirtyHidden;
  /** Storage or visibility changed. Visible pages refresh now; a hidden retained page remembers and refreshes once when shown. */
  void changed() { if (isAttachedToWindow()) refresh(false); else dirtyHidden = true; }
  private boolean observing;
  private final android.content.SharedPreferences.OnSharedPreferenceChangeListener preferences =
      new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
    public void onSharedPreferenceChanged(android.content.SharedPreferences sp, String key) {
      if (FileVisibility.KEY.equals(key)) changed();
    }
  };
  private final BroadcastReceiver media = new BroadcastReceiver() {
    public void onReceive(Context c, Intent i) { changed(); }
  };
  private void observe(boolean on) {
    if (on == observing) return;
    if (on) {
      IntentFilter filter = new IntentFilter();
      filter.addAction(Intent.ACTION_MEDIA_MOUNTED); filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
      filter.addAction(Intent.ACTION_MEDIA_REMOVED); filter.addAction(Intent.ACTION_MEDIA_EJECT);
      filter.addDataScheme("file");
      // These are protected system broadcasts. No exported app command surface is added.
      try { a.registerReceiver(media, filter); } catch (RuntimeException ignored) {}
      a.sp.registerOnSharedPreferenceChangeListener(preferences);
    } else {
      try { a.unregisterReceiver(media); } catch (RuntimeException ignored) {}
      a.sp.unregisterOnSharedPreferenceChangeListener(preferences);
    }
    observing = on;
  }

  FilesPage(MainActivity a) {
    super(a); this.a = a; setOrientation(VERTICAL); setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
    status = new TextView(a); status.setTextColor(0xffffffff); status.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); status.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
    addView(status);
    ScrollView sc = new ScrollView(a); list = new LinearLayout(a); list.setOrientation(VERTICAL); sc.addView(list); sc.setFillViewport(true);
    addView(sc, new LayoutParams(-1, 0, 1f));
    observe(true);
    refresh(false);
  }
  static FilesPage build(MainActivity a) { return new FilesPage(a); }

  /** Consumes a folder-up. Returns false at the root list so MainActivity handles Back. */
  boolean back() {
    if (dir == null) return false;
    File up = null;
    try { File p = dir.getParentFile(); if (p != null && !FileOps.isRoot(dir, roots(a)) && FileOps.rootOf(p, roots(a)) != null) up = p; } catch (Throwable e) {}
    focusName = dir.getName(); dir = up; refresh(true); return true;
  }
  void detach() { observe(false); detached = true; generation++; cancel.set(true); }
  /** Hiding a retained page only pauses observation; in-flight listing and generation survive. Final teardown is detach() from PageRecord.destroy. */
  @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); }
  @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); observe(true); if (detached) { detached = false; cancel = new AtomicBoolean(); dirtyHidden = false; refresh(false); } else if (dirtyHidden) { dirtyHidden = false; refresh(false); } }

  static List<File> roots(Context c) {
    List<File> out = new ArrayList<File>(); Set<String> seen = new HashSet<String>();
    add(out, seen, Environment.getExternalStorageDirectory());
    File[] st = new File("/storage").listFiles();
    if (st != null) for (File f : st) { String n = f.getName(); if (n.equals("self") || n.equals("emulated") || !f.isDirectory()) continue; add(out, seen, f); }
    if (Build.VERSION.SDK_INT >= 19) {
      File[] ex = c.getExternalFilesDirs(null);
      if (ex != null) for (File f : ex) { if (f == null) continue; String p = f.getAbsolutePath(); int i = p.indexOf("/Android/data/"); if (i > 0) { File r = new File(p.substring(0, i)); add(out, seen, r); } }
    }
    return out;
  }
  private static void add(List<File> out, Set<String> seen, File f) { try { File c = f.getCanonicalFile(); if (c.isDirectory() && seen.add(c.getPath())) out.add(c); } catch (Exception e) {} }

  private TextView row(String text, int color, int bg) { return MediaPage.row(a, text, color, a.land ? 20 : 16, bg); }
  private void put(View v) { LayoutParams lp = new LayoutParams(-1, -2); lp.bottomMargin = a.dp(4); list.addView(v, lp); }
  private void say(String s) { status.setText(s); }

  /** Call from MainActivity.onResume when this page is current, e.g. after returning from a permission screen. */
  void refresh() { refresh(false); }
  private int lastAccess = -1;
  private static boolean hasAccess() { return Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager(); }
  /** MainActivity.onResume: refreshes only if the all-files permission state changed since last build. */
  void onHostResume() { refresh(false); }
  private boolean hasFocusInside() { View fv = findFocus(); return fv != null; }
  void refresh(boolean explicit) {
    final boolean wantFocus = explicit || hasFocusInside();
    lastAccess = hasAccess() ? 1 : 0;
    final boolean hidden = a.sp.getBoolean(FileVisibility.KEY, false);
    final int gen = ++generation; final File d = dir; final String want = focusName; focusName = null;
    say(d == null ? "Storage" : d.getAbsolutePath()); list.removeAllViews();
    if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
      TextView t = row("All files access is off. Tap to allow it.", Accent.get(), 0x88000000);
      t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { try { a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + a.getPackageName()))); } catch (Exception e) { say("Cannot open the permission screen"); } }});
      put(t); return;
    }
    IO.execute(new Runnable() { public void run() {
      final List<File> rs = roots(a);
      final List<File> visibleRoots = d == null ? FileVisibility.roots(rs, hidden) : rs;
      List<FileOps.Entry> es = null; String err = null;
      if (d != null) { try { es = FileVisibility.entries(FileOps.list(d, rs), hidden); } catch (Exception e) { err = String.valueOf(e.getMessage()); } }
      final List<FileOps.Entry> fes = es; final String ferr = err;
      a.runOnUiThread(new Runnable() { public void run() {
        if (gen != generation || detached) return;
        list.removeAllViews(); View focus = null;
        if (d == null) {
          for (final File r : visibleRoots) { TextView t = row("\uD83D\uDCBE " + label(r), 0xffffffff, 0x88000000); t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dir = r; refresh(true); }}); put(t); if (focus == null) focus = t; }
          if (visibleRoots.isEmpty()) say("No storage found");
        } else if (ferr != null) {
          say(ferr); TextView t = row("\u2B06 Up", Accent.get(), 0x88000000); t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { back(); }}); put(t); focus = t;
        } else {
          TextView up = row("\u2B06 ..", Accent.get(), 0x88000000); up.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { back(); }}); put(up);
          if (fes.isEmpty()) say(d.getAbsolutePath() + "  (empty)");
          for (final FileOps.Entry e : fes) {
            TextView t = row((e.dir ? "\uD83D\uDCC1 " : "") + e.file.getName() + (e.link ? "  (link)" : "") + (e.dir ? "" : "   " + size(e.size)), e.dir ? Accent.get() : 0xffffffff, 0x88000000);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(e); }});
            t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { menu(e); return true; }});
            put(t); if (want != null && want.equals(e.file.getName())) focus = t;
          }
          if (focus == null) focus = list.getChildAt(fes.isEmpty() ? 0 : 1);
          TextView nf = row("+ New folder", 0xffffffff, 0x55000000); nf.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { newFolder(); }}); put(nf);
        }
        if (focus != null && (wantFocus || hasFocusInside()) && a.hasWindowFocus() && isAttachedToWindow()) focus.requestFocus();
      }});
    }});
  }

  private String label(File r) { return r.equals(Environment.getExternalStorageDirectory()) ? "Internal storage" : r.getName() + "  (" + r.getPath() + ")"; }
  static String size(long b) { if (b < 1024) return b + " B"; double v = b / 1024.0; String[] u = {"KB", "MB", "GB", "TB"}; int i = 0; while (v >= 1024 && i < 3) { v /= 1024; i++; } return String.format(Locale.US, "%.1f %s", v, u[i]); }

  private void open(FileOps.Entry e) {
    if (e.dir) { dir = e.file; refresh(true); return; }
    File f = e.file; String mime = FileOps.mimeFor(f.getName());
    try {
      File c = f.getCanonicalFile();
      if (FileOps.rootOf(c, roots(a)) == null) { say("Outside the allowed storage"); return; }
      if (mime.startsWith("image/")) {
        a.startActivity(new Intent(a, PhotoActivity.class).setData(Uri.fromFile(c))); return;
      }
      if (mime.equals("video/*") || mime.equals("audio/*")) {
        MediaPage.play(a, Collections.singletonList(Uri.fromFile(c).toString()), Collections.singletonList(MediaPage.strip(f.getName())), 0, mime.equals("audio/*")); return;
      }
      if (mime.equals("application/vnd.android.package-archive") && Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
        new OsdDialog.Builder(a).setTitle("Install unknown apps").setMessage("Allow Kitsunebi Home to ask the installer to open APK files? Nothing installs without your confirmation.")
          .setPositiveButton("Settings", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) { try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); } catch (Exception ex) { say("Cannot open settings"); } }})
          .setNegativeButton("Cancel", null).show(); return;
      }
      Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(FilesProvider.uriFor(c), mime.equals("application/octet-stream") ? "*/*" : mime);
      v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
      v.setClipData(ClipData.newRawUri(f.getName(), v.getData()));
      a.startActivity(v);
    } catch (ActivityNotFoundException x) { say("No app can open this file");
    } catch (Exception x) { say("Cannot open: " + x.getMessage()); }
  }

  private void menu(final FileOps.Entry e) {
    final List<String> items = new ArrayList<String>(Arrays.asList("Rename", "Copy to...", "Move to...", "Delete"));
    final boolean lib = canLibrary(e); if (lib) items.add("Add to Libraries");
    new OsdDialog.Builder(a).setTitle(e.file.getName()).setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
      switch (w) { case 0: rename(e); break; case 1: pickDest(e, false); break; case 2: pickDest(e, true); break; case 3: delete(e); break; default: addLibrary(e); }
    }}).setNegativeButton("Cancel", null).show();
  }

  private interface Work { String run(List<File> roots, FileOps.Cancel c) throws Exception; }
  private void work(final String busy, final Work w) {
    say(busy); final int gen = generation; final AtomicBoolean c = cancel;
    IO.execute(new Runnable() { public void run() {
      String r; try { r = w.run(roots(a), new FileOps.Cancel() { public boolean cancelled() { return c.get(); } }); } catch (Exception e) { r = "Failed: " + e.getMessage(); }
      final String fr = r;
      a.runOnUiThread(new Runnable() { public void run() { if (gen != generation || detached) return; refresh(true); say(fr); }});
    }});
  }

  private void rename(final FileOps.Entry e) {
    final EditText in = new EditText(a); in.setSingleLine(true); in.setText(e.file.getName());
    new OsdDialog.Builder(a).setTitle("Rename").setView(in).setPositiveButton("Rename", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
      final String n = in.getText().toString(); focusName = n;
      work("Renaming...", new Work() { public String run(List<File> rs, FileOps.Cancel c) throws Exception { FileOps.rename(e.file, n, rs); return "Renamed to " + n; }});
    }}).setNegativeButton("Cancel", null).show();
  }
  private void newFolder() {
    final EditText in = new EditText(a); in.setSingleLine(true); final File d = dir;
    new OsdDialog.Builder(a).setTitle("New folder").setView(in).setPositiveButton("Create", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
      final String n = in.getText().toString(); focusName = n;
      work("Creating...", new Work() { public String run(List<File> rs, FileOps.Cancel c) throws Exception { FileOps.mkdir(d, n, rs); return "Created " + n; }});
    }}).setNegativeButton("Cancel", null).show();
  }
  private void delete(final FileOps.Entry e) {
    String kind = e.dir && !e.link ? "folder and everything inside it" : "file";
    new OsdDialog.Builder(a).setTitle("Delete permanently?").setMessage(e.file.getAbsolutePath() + "\n\nThis " + kind + " will be deleted and cannot be recovered.")
      .setNegativeButton("Cancel", null).setPositiveButton("Delete", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
        work("Deleting...", new Work() { public String run(List<File> rs, FileOps.Cancel c) throws Exception { FileOps.delete(e.file, rs, c); return "Deleted " + e.file.getName(); }});
      }}).show();
  }

  /** D-pad friendly destination browser. */
  private void pickDest(final FileOps.Entry e, final boolean move) {
    final File start = dir; destDialog(e, move, start);
  }
  private void destDialog(final FileOps.Entry e, final boolean move, final File at) {
    final int gen = generation;
    final Runnable returnTo = OsdDialog.captureParent();
    final long navigation = OsdDialog.navigationToken();
    IO.execute(new Runnable() { public void run() {
      final List<File> rs = roots(a); final List<File> opts = new ArrayList<File>(); final List<String> labels = new ArrayList<String>();
      if (at == null) { for (File r : rs) { opts.add(r); labels.add("\uD83D\uDCBE " + label(r)); } }
      else {
        opts.add(at); labels.add("\u2714 " + (move ? "Move" : "Copy") + " here");
        File p = at.getParentFile(); boolean root = FileOps.isRoot(at, rs);
        opts.add(root || p == null ? null : p); labels.add("\u2B06 ..");
        File[] fs = at.listFiles(); if (fs != null) { Arrays.sort(fs); for (File f : fs) if (f.isDirectory() && !FileOps.isLink(f)) { opts.add(f); labels.add("\uD83D\uDCC1 " + f.getName()); } }
      }
      final boolean atRoot = at != null && FileOps.isRoot(at, rs);
      a.runOnUiThread(new Runnable() { public void run() {
        if (gen != generation || detached || !OsdDialog.currentToken(navigation)) return;
        new OsdDialog.Builder(a).parent(returnTo).setTitle((move ? "Move to: " : "Copy to: ") + (at == null ? "choose storage" : at.getAbsolutePath()))
          .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
            if (at != null && w == 0) { confirmDest(e, move, at); return; }
            if (at != null && w == 1) { destDialog(e, move, atRoot ? null : opts.get(1)); return; }
            destDialog(e, move, opts.get(w));
          }}).setNegativeButton("Cancel", null).show();
      }});
    }});
  }
  private void confirmDest(final FileOps.Entry e, final boolean move, final File to) {
    new OsdDialog.Builder(a).setTitle(move ? "Move?" : "Copy?").setMessage(e.file.getAbsolutePath() + "\n\nto\n" + to.getAbsolutePath() + "\n\nExisting files are never overwritten.")
      .setNegativeButton("Cancel", null).setPositiveButton(move ? "Move" : "Copy", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
        work(move ? "Moving..." : "Copying...", new Work() { public String run(List<File> rs, FileOps.Cancel c) throws Exception {
          if (move) FileOps.move(e.file, to, rs, c); else FileOps.copy(e.file, to, rs, c); return (move ? "Moved " : "Copied ") + e.file.getName(); }});
      }}).show();
  }

  private boolean canLibrary(FileOps.Entry e) {
    if (e.link || !FileOps.safeForLibrary(e.file.getAbsolutePath()) || !FileOps.safeForLibrary(e.file.getName())) return false;
    return e.dir || FileOps.mimeFor(e.file.getName()).equals("video/*");  // folders: music/audiobooks/books, or video via file enumeration
  }
  private void addLibrary(final FileOps.Entry e) {
    DocumentLibraries.ensure(a.sp);
    final List<String> kinds = new ArrayList<String>(), names = new ArrayList<String>();
    if (e.dir) { kinds.add("music"); names.add("Music"); kinds.add("audiobooks"); names.add("Audiobooks"); kinds.add("books"); names.add("Books"); kinds.add("documents"); names.add("Documents"); kinds.add("video"); names.add("Video (videos in this folder, up to 500)"); }
    else { kinds.add("video"); names.add("Video"); }
    new OsdDialog.Builder(a).setTitle("Add to Libraries").setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
      if (e.dir && kinds.get(w).equals("video")) { addVideos(e.file); return; }
      String kind = kinds.get(w), key = "lib_" + kind, value = e.dir ? "file:" + e.file.getAbsolutePath() : Uri.fromFile(e.file).toString();
      String cur = a.sp.getString(key, "");
      for (String line : cur.split("\n")) { int t = line.indexOf('\t'); if (t > 0 && line.substring(0, t).equals(value)) { say("Already in Libraries"); return; } }
      a.sp.edit().putString(key, (cur.length() > 0 ? cur + "\n" : "") + value + "\t" + (e.dir ? e.file.getName() : MediaPage.strip(e.file.getName()))).apply();
      say("Added to " + names.get(w) + " library");
    }}).setNegativeButton("Cancel", null).show();
  }

  private void addVideos(final File folder) {
    say("Scanning for videos...");
    final int gen = generation; final AtomicBoolean c = cancel;
    IO.execute(new Runnable() { public void run() {
      final List<File> vs = FileOps.videosIn(folder, 500, 6, new FileOps.Cancel() { public boolean cancelled() { return c.get(); } });
      a.runOnUiThread(new Runnable() { public void run() {
        if (gen != generation || detached) return;
        String cur = a.sp.getString("lib_video", ""); Set<String> have = new HashSet<String>();
        for (String line : cur.split("\n")) { int t = line.indexOf('\t'); if (t > 0) have.add(line.substring(0, t)); }
        StringBuilder sb = new StringBuilder(cur); int added = 0;
        for (File v : vs) { String u = Uri.fromFile(v).toString(); if (!have.add(u)) continue; if (sb.length() > 0) sb.append('\n'); sb.append(u).append('\t').append(MediaPage.strip(v.getName())); added++; }
        a.sp.edit().putString("lib_video", sb.toString()).apply();
        say("Added " + added + " video" + (added == 1 ? "" : "s") + (vs.size() >= 500 ? " (limit reached)" : ""));
      }});
    }});
  }
}
