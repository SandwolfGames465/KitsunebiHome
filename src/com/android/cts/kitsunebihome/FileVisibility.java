package com.android.cts.kitsunebihome;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Display policy only, never an authorization boundary. Probe one level on FilesPage.IO. */
final class FileVisibility {
  static final String KEY = "filesShowHidden";
  enum RootState { CONTENT, EMPTY, INACCESSIBLE }
  static boolean named(File f, boolean hidden) {
    String n = f.getName();
    return !n.equals(".") && !n.equals("..") && (hidden || !n.startsWith("."));
  }
  static RootState probe(File root) {
    try {
      if (!root.canRead()) return RootState.INACCESSIBLE;
      File[] entries = root.listFiles();
      if (entries == null) return RootState.INACCESSIBLE;
      for (File f : entries) {
        // Dotfiles count as real readable content even while hidden from folder listings.
        if (!named(f, true)) continue;
        try { if (f.canRead() && (f.isFile() || f.isDirectory())) return RootState.CONTENT; }
        catch (SecurityException ignored) {}
      }
      return RootState.EMPTY;
    } catch (SecurityException e) { return RootState.INACCESSIBLE; }
  }
  static List<File> roots(List<File> candidates, boolean hidden) {
    List<File> out = new ArrayList<File>();
    for (File f : candidates) if (named(f, hidden) && (hidden || probe(f) == RootState.CONTENT)) out.add(f);
    return out;
  }
  static List<FileOps.Entry> entries(List<FileOps.Entry> entries, boolean hidden) {
    List<FileOps.Entry> out = new ArrayList<FileOps.Entry>();
    for (FileOps.Entry e : entries) if (named(e.file, hidden)) out.add(e);
    return out;
  }
  private FileVisibility() {}
}
