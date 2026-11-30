package com.android.cts.kitsunebihome;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import java.io.File;
import java.util.*;

/** EPUB-only Books and PDF/office Documents, with independent saved sources. */
final class DocumentLibrary {
  static final String KIND = "books";
  static final int MAX_ITEMS = 3000, MAX_DEPTH = 6, MAX_NODES = 6000, MAX_ROWS = 2000;

  /** Shared visited-node budget across all roots, saved entries and directory queries. */
  static final class Budget { int nodes; boolean spent() { return nodes >= MAX_NODES; } }
  static final String AUTO = "Documents", LEGACY = "Books";

  static final class Item {
    final String uri, name, group, mime;
    Item(String uri, String name, String group) { this(uri, name, group, DocumentKinds.mime(name)); }
    Item(String uri, String name, String group, String mime) { this.uri = uri; this.name = name; this.group = group; this.mime = mime; }
  }

  static boolean isDoc(String name) { return DocumentKinds.type(name, null) == DocumentKinds.EPUB; }
  static boolean accepts(String kind, String name, String mime) { return DocumentKinds.accepts(kind, DocumentKinds.type(name, mime)); }

  static File root(String sub) { return new File(Environment.getExternalStorageDirectory(), "Kitsunebi/" + sub); }

  static String groupLabel(String sub) { return "Kitsunebi/" + sub; }

  /** Recursive file scan (sorted, capped). */
  static void scanDir(File dir, int depth, String group, List<Item> out, Budget b) { scanDir(dir, depth, group, out, b, KIND); }
  static void scanDir(File dir, int depth, String group, List<Item> out, Budget b, String kind) {
    if (b.spent() || out.size() >= MAX_ITEMS) return;
    File[] fs = dir.listFiles(); if (fs == null) return;
    if (fs.length > MAX_ROWS) fs = Arrays.copyOf(fs, MAX_ROWS);
    Arrays.sort(fs);
    for (File f : fs) { if (b.spent() || out.size() >= MAX_ITEMS) break; b.nodes++; if (f.isFile() && accepts(kind, f.getName(), null)) out.add(new Item(Uri.fromFile(f).toString(), f.getName(), group)); }
    if (depth < MAX_DEPTH) for (File f : fs) if (f.isDirectory() && !b.spent() && out.size() < MAX_ITEMS) { b.nodes++; scanDir(f, depth + 1, group, out, b, kind); }
  }

  static void scanTree(ContentResolver cr, Uri tree, String docId, int depth, String group, List<Item> out, Budget b, String kind) {
    if (b.spent() || out.size() >= MAX_ITEMS) return;
    Uri ch = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
    List<String[]> dirs = new ArrayList<String[]>(), files = new ArrayList<String[]>();
    Cursor c = null;
    try {
      c = cr.query(ch, new String[]{"document_id", "_display_name", "mime_type"}, null, null, null);
      int rows = 0;
      while (c != null && c.moveToNext() && ++rows <= MAX_ROWS && !b.spent()) {
        b.nodes++;
        String id = c.getString(0), nm = c.getString(1), mt = c.getString(2);
        if (nm == null || id == null) continue;
        if ("vnd.android.document/directory".equals(mt)) dirs.add(new String[]{id, nm});
        else if (accepts(kind, nm, mt)) files.add(new String[]{DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), nm, DocumentKinds.mime(nm) == null ? mt : DocumentKinds.mime(nm)});
      }
    } catch (RuntimeException e) {} finally { if (c != null) c.close(); }
    Comparator<String[]> cmp = new Comparator<String[]>() { public int compare(String[] x, String[] y) { return x[1].compareToIgnoreCase(y[1]); } };
    Collections.sort(files, cmp); Collections.sort(dirs, cmp);
    for (String[] f : files) if (out.size() < MAX_ITEMS) out.add(new Item(f[0], f[1], group, f[2]));
    if (depth < MAX_DEPTH) for (String[] d : dirs) { if (b.spent() || out.size() >= MAX_ITEMS) break; scanTree(cr, tree, d[0], depth + 1, group, out, b, kind); }
  }

  static String savedMime(ContentResolver cr, Uri uri, String label) {
    String mime = DocumentKinds.mime(label);
    if (mime == null) mime = DocumentKinds.mime(uri.getLastPathSegment());
    if (mime != null) return mime;
    try {
      mime = cr.getType(uri);
      if (DocumentKinds.type("", mime) != DocumentKinds.UNKNOWN) return mime;
      Cursor c = null;
      try {
        c = cr.query(uri, new String[]{"_display_name"}, null, null, null);
        if (c != null && c.moveToFirst()) return DocumentKinds.mime(c.getString(0));
      } finally { if (c != null) c.close(); }
    } catch (RuntimeException unavailable) {}
    return null;
  }

  static boolean isTreeUri(String s) { return s.contains("/tree/") && !s.contains("/document/"); }

  /** Books keeps its historical id and position. Documents is an independent opt-in tab. */
  static List<Item> scan(Context ctx, SharedPreferences sp) { return scan(ctx, sp, KIND); }
  static List<Item> scan(Context ctx, SharedPreferences sp, String kind) {
    DocumentLibraries.ensure(sp);
    List<Item> out = new ArrayList<Item>(); Budget b = new Budget();
    if (sp.getBoolean("default_" + kind, true)) {
      // Both old folders remain readable in either library; formats, not moves, split them.
      String first = KIND.equals(kind) ? LEGACY : AUTO, second = KIND.equals(kind) ? AUTO : LEGACY;
      scanDir(root(first), 0, groupLabel(first), out, b, kind);
      scanDir(root(second), 0, groupLabel(second), out, b, kind);
    }
    for (String e : sp.getString("lib_" + kind, "").split("\n")) {
      if (b.spent() || out.size() >= MAX_ITEMS) break; b.nodes++;
      int t = e.indexOf('\t'); if (t <= 0) continue;
      String u = e.substring(0, t), label = e.substring(t + 1);
      try {
        if (u.startsWith("file:")) { File f = new File(Uri.parse(u).getPath()); if (f.isDirectory()) scanDir(f, 0, label, out, b, kind); else if (f.isFile() && accepts(kind, f.getName(), null)) out.add(new Item(u, label, "Added files", DocumentKinds.mime(f.getName()))); }
        else if (isTreeUri(u)) { Uri tree = Uri.parse(u); scanTree(ctx.getContentResolver(), tree, DocumentsContract.getTreeDocumentId(tree), 0, label, out, b, kind); }
        else if (u.startsWith("content:")) {
          String mime = savedMime(ctx.getContentResolver(), Uri.parse(u), label);
          if (accepts(kind, "", mime)) out.add(new Item(u, label, "Added files", mime));
        }
      } catch (RuntimeException ex) {}
    }
    LinkedHashMap<String, Item> dedupe = new LinkedHashMap<String, Item>();
    for (Item i : out) if (!dedupe.containsKey(i.uri)) dedupe.put(i.uri, i);
    return new ArrayList<Item>(dedupe.values());
  }
}
