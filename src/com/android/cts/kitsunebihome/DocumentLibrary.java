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

/** Documents (internal kind id "books"): PDF and EPUB from auto Documents, legacy Books, and saved SAF sources. */
final class DocumentLibrary {
  static final String KIND = "books";
  static final int MAX_ITEMS = 3000, MAX_DEPTH = 6, MAX_NODES = 6000, MAX_ROWS = 2000;

  /** Shared visited-node budget across all roots, saved entries and directory queries. */
  static final class Budget { int nodes; boolean spent() { return nodes >= MAX_NODES; } }
  static final String AUTO = "Documents", LEGACY = "Books";

  static final class Item {
    final String uri, name, group;
    Item(String uri, String name, String group) { this.uri = uri; this.name = name; this.group = group; }
  }

  static boolean isDoc(String name) {
    String n = name.toLowerCase(Locale.US);
    return n.endsWith(".pdf") || n.endsWith(".epub");
  }

  static File root(String sub) { return new File(Environment.getExternalStorageDirectory(), "Kitsunebi/" + sub); }

  static String groupLabel(String sub) { return sub.equals(LEGACY) ? "Kitsunebi/Books (older folder)" : "Kitsunebi/Documents"; }

  /** Recursive file scan (sorted, capped). */
  static void scanDir(File dir, int depth, String group, List<Item> out, Budget b) {
    if (b.spent() || out.size() >= MAX_ITEMS) return;
    File[] fs = dir.listFiles(); if (fs == null) return;
    if (fs.length > MAX_ROWS) fs = Arrays.copyOf(fs, MAX_ROWS);
    Arrays.sort(fs);
    for (File f : fs) { if (b.spent() || out.size() >= MAX_ITEMS) break; b.nodes++; if (f.isFile() && isDoc(f.getName())) out.add(new Item(Uri.fromFile(f).toString(), f.getName(), group)); }
    if (depth < MAX_DEPTH) for (File f : fs) if (f.isDirectory() && !b.spent() && out.size() < MAX_ITEMS) { b.nodes++; scanDir(f, depth + 1, group, out, b); }
  }

  static void scanTree(ContentResolver cr, Uri tree, String docId, int depth, String group, List<Item> out, Budget b) {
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
        else if (isDoc(nm)) files.add(new String[]{DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), nm});
      }
    } catch (RuntimeException e) {} finally { if (c != null) c.close(); }
    Comparator<String[]> cmp = new Comparator<String[]>() { public int compare(String[] x, String[] y) { return x[1].compareToIgnoreCase(y[1]); } };
    Collections.sort(files, cmp); Collections.sort(dirs, cmp);
    for (String[] f : files) if (out.size() < MAX_ITEMS) out.add(new Item(f[0], f[1], group));
    if (depth < MAX_DEPTH) for (String[] d : dirs) { if (b.spent() || out.size() >= MAX_ITEMS) break; scanTree(cr, tree, d[0], depth + 1, group, out, b); }
  }

  static boolean isTreeUri(String s) { return s.contains("/tree/") && !s.contains("/document/"); }

  /** Everything the Documents tab shows. Default folders obey default_books. Saved entries are never altered. */
  static List<Item> scan(Context ctx, SharedPreferences sp) {
    List<Item> out = new ArrayList<Item>(); Budget b = new Budget();
    if (sp.getBoolean("default_" + KIND, true)) {
      scanDir(root(AUTO), 0, groupLabel(AUTO), out, b);
      scanDir(root(LEGACY), 0, groupLabel(LEGACY), out, b);
    }
    for (String e : sp.getString("lib_" + KIND, "").split("\n")) {
      if (b.spent() || out.size() >= MAX_ITEMS) break; b.nodes++;
      int t = e.indexOf('\t'); if (t <= 0) continue;
      String u = e.substring(0, t), label = e.substring(t + 1);
      try {
        if (u.startsWith("file:")) { File f = new File(Uri.parse(u).getPath()); if (f.isDirectory()) scanDir(f, 0, label, out, b); else if (f.isFile() && isDoc(f.getName())) out.add(new Item(u, label, "Added files")); }
        else if (isTreeUri(u)) { Uri tree = Uri.parse(u); scanTree(ctx.getContentResolver(), tree, DocumentsContract.getTreeDocumentId(tree), 0, label, out, b); }
        else out.add(new Item(u, label, "Added files"));
      } catch (RuntimeException ex) {}
    }
    LinkedHashMap<String, Item> dedupe = new LinkedHashMap<String, Item>();
    for (Item i : out) if (!dedupe.containsKey(i.uri)) dedupe.put(i.uri, i);
    return new ArrayList<Item>(dedupe.values());
  }
}
