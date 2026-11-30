package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import java.io.*;

/** Resolves a document URI to a seekable local file or fd. Local files and SAF only, never network. */
final class DocumentSource {
  static final long MAX_COPY = 300L << 20;

  static final class SourceException extends IOException { SourceException(String m) { super(m); } }

  /** Only content:// (needs a read grant) and file:// under shared storage (not other apps' private dirs). */
  static boolean allowed(Uri u) {
    if (u == null || u.getScheme() == null) return false;
    if (u.getScheme().equals("content")) return true;
    if (!u.getScheme().equals("file") || u.getPath() == null) return false;
    try {
      String p = new File(u.getPath()).getCanonicalPath();
      String root = Environment.getExternalStorageDirectory().getCanonicalPath() + "/";
      return p.startsWith(root) && !p.startsWith(root + "Android/data/") && !p.startsWith(root + "Android/obb/");
    } catch (IOException e) { return false; }
  }

  static boolean isPdf(byte[] head) { return head != null && head.length >= 4 && head[0] == '%' && head[1] == 'P' && head[2] == 'D' && head[3] == 'F'; }
  static boolean isZip(byte[] head) { return head != null && head.length >= 4 && head[0] == 'P' && head[1] == 'K'; }

  static byte[] head(Context c, Uri u) throws IOException {
    InputStream in = open(c, u);
    try { byte[] b = new byte[8]; int n = 0, r; while (n < 8 && (r = in.read(b, n, 8 - n)) > 0) n += r; return java.util.Arrays.copyOf(b, n); } finally { in.close(); }
  }

  static InputStream open(Context c, Uri u) throws IOException {
    if (!allowed(u)) throw new SourceException("This location cannot be opened");
    if (u.getScheme().equals("file")) return new FileInputStream(u.getPath());
    try {
      InputStream in = c.getContentResolver().openInputStream(u);
      if (in == null) throw new SourceException("Could not read this file");
      return in;
    } catch (SecurityException e) { throw new SourceException("Access to this file was not granted or was revoked. Add it again in Libraries & Paths"); }
    catch (FileNotFoundException e) { throw new SourceException("This file is no longer available"); }
  }

  /** Copies to an internal temp file with a hard size cap. */
  static File copy(Context c, Uri u, File dir, String suffix) throws IOException {
    dir.mkdirs();
    File out = File.createTempFile("doc", suffix, dir);
    InputStream in = null; OutputStream os = null; boolean ok = false;
    try {
      in = open(c, u); os = new FileOutputStream(out);
      byte[] b = new byte[65536]; int r; long tot = 0;
      while ((r = in.read(b)) > 0) { tot += r; if (tot > MAX_COPY) throw new SourceException("This file is too large to open"); os.write(b, 0, r); }
      ok = true; return out;
    } finally { try { if (in != null) in.close(); } catch (IOException ignore) {} try { if (os != null) os.close(); } catch (IOException ignore) {} if (!ok) out.delete(); }
  }

  static File cacheDir(Context c) { return new File(c.getCacheDir(), "docs"); }

  static void purge(Context c) { File[] fs = cacheDir(c).listFiles(); if (fs != null) for (File f : fs) f.delete(); }

  /** Seekable fd for PdfRenderer: direct when the provider gives one, bounded temp copy for pipes. */
  static ParcelFileDescriptor pdfFd(Context c, Uri u, File[] tempOut) throws IOException {
    if (!allowed(u)) throw new SourceException("This location cannot be opened");
    if (u.getScheme().equals("file")) return ParcelFileDescriptor.open(new File(u.getPath()), ParcelFileDescriptor.MODE_READ_ONLY);
    try {
      ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(u, "r");
      if (p != null && seekable(p)) return p;
      if (p != null) p.close();
    } catch (SecurityException e) { throw new SourceException("Access to this file was not granted or was revoked. Add it again in Libraries & Paths"); }
    catch (FileNotFoundException e) { throw new SourceException("This file is no longer available"); }
    File t = copy(c, u, cacheDir(c), ".pdf"); tempOut[0] = t;
    return ParcelFileDescriptor.open(t, ParcelFileDescriptor.MODE_READ_ONLY);
  }

  static boolean seekable(ParcelFileDescriptor p) {
    try { android.system.Os.lseek(p.getFileDescriptor(), 0, android.system.OsConstants.SEEK_CUR); return true; } catch (android.system.ErrnoException e) { return false; } catch (RuntimeException e) { return false; }
  }
}
