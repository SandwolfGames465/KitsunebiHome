package com.android.cts.kitsunebihome;

import java.io.*;
import java.util.*;

/** Pure-Java safe file operations for the Files page. No Android dependencies. */
final class FileOps {
  static final class OpException extends IOException { OpException(String m) { super(m); } }
  interface Cancel { boolean cancelled(); }
  static final Cancel NEVER = new Cancel() { public boolean cancelled() { return false; } };

  static final class Entry {
    final File file; final boolean dir; final long size; final long modified; final boolean link;
    Entry(File f, boolean d, long s, long m, boolean l) { file = f; dir = d; size = s; modified = m; link = l; }
  }

  static File canon(File f) throws IOException { return f.getCanonicalFile(); }

  static boolean within(File root, File f) throws IOException {
    String r = canon(root).getPath(), p = canon(f).getPath();
    return p.equals(r) || p.startsWith(r.endsWith(File.separator) ? r : r + File.separator);
  }

  static boolean isRoot(File f, List<File> roots) {
    try { File c = canon(f); for (File r : roots) if (canon(r).equals(c)) return true; } catch (IOException e) { return true; }
    return false;
  }

  /** The root that contains f at this moment, or null. Always revalidate at operation time. */
  static File rootOf(File f, List<File> roots) {
    try { for (File r : roots) if (within(r, f)) return r; } catch (IOException e) {}
    return null;
  }

  static boolean isLink(File f) {
    try {
      File parent = f.getAbsoluteFile().getParentFile();
      if (parent == null) return false;
      return !canon(f).equals(new File(canon(parent), f.getName()));
    } catch (IOException e) { return true; }
  }

  /** Returns an error message, or null when the name is a valid single path component. */
  static String badName(String n) {
    if (n == null) return "Name is empty";
    if (n.length() == 0 || n.trim().length() == 0) return "Name is empty";
    if (!n.equals(n.trim())) return "Name cannot start or end with a space";
    if (n.equals(".") || n.equals("..")) return "Invalid name";
    if (n.length() > 200) return "Name is too long";
    for (int i = 0; i < n.length(); i++) {
      char c = n.charAt(i);
      if (c == '/' || c == '\\' || c == 0 || c < 32 || c == 127) return "Name has an invalid character";
    }
    return null;
  }

  /** Library entries are newline/tab delimited, so strip those from any path or label stored. */
  static boolean safeForLibrary(String s) {
    return s != null && s.indexOf('\n') < 0 && s.indexOf('\t') < 0 && s.indexOf('\r') < 0 && s.indexOf((char) 0) < 0;
  }

  static List<Entry> list(File dir, List<File> roots) throws IOException {
    if (rootOf(dir, roots) == null) throw new OpException("Folder is outside the allowed storage");
    File[] fs = dir.listFiles();
    if (fs == null) throw new OpException("Cannot read this folder");
    List<Entry> out = new ArrayList<Entry>();
    for (File f : fs) {
      boolean link = isLink(f);
      out.add(new Entry(f, f.isDirectory(), f.isDirectory() ? 0 : f.length(), f.lastModified(), link));
    }
    Collections.sort(out, new Comparator<Entry>() { public int compare(Entry a, Entry b) {
      if (a.dir != b.dir) return a.dir ? -1 : 1;
      int c = a.file.getName().compareToIgnoreCase(b.file.getName());
      return c != 0 ? c : a.file.getName().compareTo(b.file.getName());
    }});
    return out;
  }

  private static void checkEditable(File f, List<File> roots) throws IOException {
    if (isRoot(f, roots)) throw new OpException("Storage roots cannot be changed");
    // a symlink itself may be renamed/deleted (not followed) but it must live inside a root
    File parent = f.getAbsoluteFile().getParentFile();
    if (parent == null || rootOf(parent, roots) == null) throw new OpException("Outside the allowed storage");
    if (!f.exists() && !isLink(f)) throw new OpException("File no longer exists");
  }

  static File rename(File f, String newName, List<File> roots) throws IOException {
    String bad = badName(newName); if (bad != null) throw new OpException(bad);
    checkEditable(f, roots);
    File parent = canon(f.getAbsoluteFile().getParentFile());
    File dst = new File(parent, newName);
    if (exists(dst)) throw new OpException("\"" + newName + "\" already exists");
    if (!new File(f.getAbsoluteFile().getParentFile(), f.getName()).renameTo(dst)) throw new OpException("Rename failed");
    return dst;
  }

  static boolean exists(File f) { return f.exists() || isLink(f); }

  /** Deletes a file or folder tree. Symlinks are removed, never followed. */
  static void delete(File f, List<File> roots, Cancel c) throws IOException {
    checkEditable(f, roots);
    deleteTree(f, c);
  }
  private static void deleteTree(File f, Cancel c) throws IOException {
    if (c.cancelled()) throw new OpException("Cancelled");
    if (!isLink(f) && f.isDirectory()) {
      File[] kids = f.listFiles();
      if (kids == null) throw new OpException("Cannot read " + f.getName());
      for (File k : kids) deleteTree(k, c);
    }
    if (!f.delete() && exists(f)) throw new OpException("Could not delete " + f.getName());
  }

  static File mkdir(File parent, String name, List<File> roots) throws IOException {
    String bad = badName(name); if (bad != null) throw new OpException(bad);
    if (rootOf(parent, roots) == null) throw new OpException("Outside the allowed storage");
    File d = new File(canon(parent), name);
    if (exists(d)) throw new OpException("\"" + name + "\" already exists");
    if (!d.mkdir()) throw new OpException("Could not create folder");
    return d;
  }

  /** Validates copy/move before touching anything. Returns the final destination (not yet existing). */
  private static File plan(File src, File destDir, List<File> roots, boolean move) throws IOException {
    if (!exists(src)) throw new OpException("Source no longer exists");
    if (rootOf(src.getAbsoluteFile().getParentFile(), roots) == null) throw new OpException("Source is outside the allowed storage");
    if (isRoot(src, roots)) throw new OpException("Storage roots cannot be copied or moved");
    if (rootOf(destDir, roots) == null || !destDir.isDirectory()) throw new OpException("Destination is not allowed");
    File cd = canon(destDir);
    boolean link = isLink(src);
    if (!link && src.isDirectory()) {
      File cs = canon(src);
      if (within(cs, cd)) throw new OpException("Cannot put a folder inside itself");
    }
    File dst = new File(cd, src.getName());
    if (exists(dst)) throw new OpException("\"" + src.getName() + "\" already exists there");
    return dst;
  }

  static File copy(File src, File destDir, List<File> roots, Cancel c) throws IOException {
    File dst = plan(src, destDir, roots, false);
    File tmp = new File(dst.getParentFile(), "." + dst.getName() + ".kbtmp" + System.nanoTime());
    try {
      if (!isLink(src) && src.isDirectory() && hasLink(src)) throw new OpException("Folder contains symlinks, not copied");
      if (isLink(src)) throw new OpException("Symlinks cannot be copied");
      copyTree(src, tmp, c);
      if (c.cancelled()) throw new OpException("Cancelled");
      if (exists(dst)) throw new OpException("\"" + dst.getName() + "\" already exists there");
      if (!tmp.renameTo(dst)) throw new OpException("Could not finish the copy");
      return dst;
    } catch (IOException e) { try { if (exists(tmp)) deleteTree(tmp, NEVER); } catch (IOException x) {} throw e;
    } catch (RuntimeException e) { try { if (exists(tmp)) deleteTree(tmp, NEVER); } catch (IOException x) {} throw e; }
  }

  private static void copyTree(File s, File d, Cancel c) throws IOException {
    if (c.cancelled()) throw new OpException("Cancelled");
    if (isLink(s)) throw new OpException("Unexpected symlink " + s.getName());  // never followed
    if (s.isDirectory()) {
      if (!d.mkdir()) throw new OpException("Could not create " + d.getName());
      File[] kids = s.listFiles();
      if (kids == null) throw new OpException("Cannot read " + s.getName());
      for (File k : kids) copyTree(k, new File(d, k.getName()), c);
      return;
    }
    InputStream in = null; OutputStream out = null; byte[] buf = new byte[64 * 1024];
    try {
      in = new FileInputStream(s); out = new FileOutputStream(d);
      int n; while ((n = in.read(buf)) > 0) { if (c.cancelled()) throw new OpException("Cancelled"); out.write(buf, 0, n); }
      out.flush(); ((FileOutputStream) out).getFD().sync();
    } finally { try { if (in != null) in.close(); } catch (IOException e) {} if (out != null) out.close(); }
    if (d.length() != s.length()) throw new OpException("Copy of " + s.getName() + " is incomplete");
  }

  /** Same-volume rename when possible, otherwise full verified copy and only then delete the source. */
  static File move(File src, File destDir, List<File> roots, Cancel c) throws IOException {
    File dst = plan(src, destDir, roots, true);
    if (!isLink(src) && src.isDirectory() && hasLink(src)) throw new OpException("Folder contains symlinks, not moved");
    if (isLink(src)) throw new OpException("Symlinks cannot be moved");
    if (src.getAbsoluteFile().renameTo(dst)) return dst;
    File done = copy(src, destDir, roots, c);
    try { deleteTree(src, NEVER); }
    catch (IOException e) { throw new OpException("Copied, but the original could not be fully removed: " + e.getMessage()); }
    return done;
  }

  private static boolean hasLink(File d) {
    File[] kids = d.listFiles(); if (kids == null) return false;
    for (File k : kids) { if (isLink(k)) return true; if (k.isDirectory() && hasLink(k)) return true; }
    return false;
  }

  /** Bounded recursive list of video files (no symlinks), for adding a folder to the video library. */
  static List<File> videosIn(File dir, int maxFiles, int maxDepth, Cancel c) {
    List<File> out = new ArrayList<File>(); walkVideos(dir, 0, maxDepth, maxFiles, out, c); return out;
  }
  private static void walkVideos(File d, int depth, int maxDepth, int max, List<File> out, Cancel c) {
    if (depth > maxDepth || out.size() >= max || c.cancelled() || isLink(d)) return;
    File[] fs = d.listFiles(); if (fs == null) return; Arrays.sort(fs);
    for (File f : fs) {
      if (out.size() >= max || c.cancelled()) return;
      if (isLink(f)) continue;
      if (f.isDirectory()) walkVideos(f, depth + 1, maxDepth, max, out, c);
      else if (mimeFor(f.getName()).equals("video/*") && safeForLibrary(f.getAbsolutePath())) out.add(f);
    }
  }

  static String mimeFor(String name) {
    String n = name.toLowerCase(Locale.US);
    if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
    for (String x : new String[]{".mp4", ".mkv", ".avi", ".mov", ".webm", ".ts", ".m4v", ".mpg", ".mpeg", ".wmv", ".flv", ".3gp"}) if (n.endsWith(x)) return "video/*";
    for (String x : new String[]{".mp3", ".flac", ".ogg", ".opus", ".m4a", ".m4b", ".aac", ".wav", ".wma"}) if (n.endsWith(x)) return "audio/*";
    if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
    if (n.endsWith(".png")) return "image/png";
    if (n.endsWith(".gif")) return "image/gif";
    if (n.endsWith(".webp")) return "image/webp";
    if (n.endsWith(".pdf")) return "application/pdf";
    if (n.endsWith(".epub")) return "application/epub+zip";
    if (n.endsWith(".txt") || n.endsWith(".log") || n.endsWith(".m3u") || n.endsWith(".m3u8")) return "text/plain";
    return "application/octet-stream";
  }
}
