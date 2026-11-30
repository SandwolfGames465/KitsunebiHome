package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.Environment;
import android.widget.Toast;
import java.io.File;
import java.util.*;

final class LibrarySettings {
  static final String[] KINDS = {"video", "music", "audiobooks", "books", "documents"};
  static final String[] NAMES = {"Video files", "Music folders", "Audiobooks folders", "Books (EPUB)", "Documents (PDF, office)"};
  static void show(final Context a) {
    new OsdDialog.Builder(a).setTitle("Libraries & Paths").setItems(new String[]{
      NAMES[0], NAMES[1], NAMES[2], NAMES[3], NAMES[4], "Kitsunebi default folders"
    }, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      if (w < KINDS.length) library(a, KINDS[w], NAMES[w]); else defaults(a);
    }}).setNegativeButton("Cancel", null).show();
  }

  private static android.content.SharedPreferences sp(Context a) { android.content.SharedPreferences p = a.getSharedPreferences("k", 0); DocumentLibraries.ensure(p); return p; }
  /** The file/folder picker returns a result to an Activity, so it is an explicit external launch after the user taps Add. */
  static void addMedia(Context a, String kind) {
    if (a instanceof MainActivity) { ((MainActivity) a).addMedia(kind); return; }
    try { a.startActivity(new Intent(a, MainActivity.class).putExtra("addMedia", kind).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); }
    catch (RuntimeException e) { Toast.makeText(a, "Could not open the picker", Toast.LENGTH_LONG).show(); }
  }

  static File defaultFolder(String kind) {
    return new File(Environment.getExternalStorageDirectory(), "Kitsunebi/"
      + (kind.equals("video") ? "Movies" : kind.equals("music") ? "Music" : kind.equals("books") ? "Books" : kind.equals("documents") ? "Documents" : "Audiobooks"));
  }

  private static List<String[]> saved(Context a, String kind) {
    List<String[]> out = new ArrayList<String[]>();
    for (String entry : sp(a).getString("lib_" + kind, "").split("\n")) {
      int t = entry.indexOf('\t');
      if (t > 0) out.add(new String[]{entry.substring(0, t), entry.substring(t + 1)});
    }
    return out;
  }

  private static void library(final Context a, final String kind, final String title) {
    final List<String[]> entries = saved(a, kind);
    List<String> labels = new ArrayList<String>(); labels.add(kind.equals("video") ? "Add video files..." : kind.equals("books") ? "Add EPUB files..." : kind.equals("documents") ? "Add PDF or office files..." : "Add folder...");
    labels.add((sp(a).getBoolean("default_" + kind, true) ? "Disable" : "Enable") + " default folder");
    for (String[] entry : entries) labels.add(entry[1] + "\n" + entry[0]);
    new OsdDialog.Builder(a).setTitle(title).setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) {
        if (w == 0) { addMedia(a, kind); return; }
        if (w == 1) {
          sp(a).edit().putBoolean("default_" + kind, !sp(a).getBoolean("default_" + kind, true)).apply();
          LauncherSync.changed(a); OsdDialog.replaceNext((OsdDialog)d); library(a, kind, title); return;
        }
        final OsdDialog libraryDialog = (OsdDialog)d;
        final String[] entry = entries.get(w - 2);
        new OsdDialog.Builder(a).setTitle(entry[1]).setMessage(entry[0] + "\n\nRemove from library only. Files will not be deleted.")
          .setPositiveButton("Remove", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            StringBuilder sb = new StringBuilder();
            for (String[] item : saved(a, kind)) if (!item[0].equals(entry[0])) {
              if (sb.length() > 0) sb.append('\n'); sb.append(item[0]).append('\t').append(item[1]);
            }
            sp(a).edit().putString("lib_" + kind, sb.toString()).apply(); LauncherSync.changed(a); OsdDialog.replaceNext(libraryDialog); library(a, kind, title);
          }}).setNegativeButton("Cancel", null).show();
      }
    }).setNeutralButton("Default path", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
      new OsdDialog.Builder(a).setTitle(title).setMessage(defaultFolder(kind).getAbsolutePath()
        + (kind.equals("books") ? "\n\nEPUB files in Kitsunebi/Documents are also scanned. Nothing is moved or deleted." : kind.equals("documents") ? "\n\nPDF and office files in Kitsunebi/Books are also scanned. Nothing is moved or deleted." : ""))
        .setPositiveButton("Done", null).show();
    }}).setNegativeButton("Done", null).show();
  }

  private static void defaults(final Context a) {
    StringBuilder paths = new StringBuilder("Auto-detected folders\n\n");
    for (String kind : KINDS) paths.append(defaultFolder(kind).getAbsolutePath()).append("\n");
    paths.append("\nAdditional sources are selected per library. Storage permission is required for default folders. Books and Documents both read the existing Books and Documents folders, filtering their own file formats. Office files open in an installed viewer.");
    new OsdDialog.Builder(a).setTitle("Kitsunebi default folders").setMessage(paths.toString())
      .setPositiveButton("Create folders", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        boolean ok = true; for (String kind : KINDS) { File f = defaultFolder(kind); if (!f.isDirectory() && !f.mkdirs()) ok = false; }
        Toast.makeText(a, ok ? "Default folders ready" : "Storage access needed. Open Permissions.", Toast.LENGTH_LONG).show();
      }}).setNeutralButton("Permissions", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        PermissionMenu.show(a);
      }}).setNegativeButton("Done", null).show();
  }
}
