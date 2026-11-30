package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Base64;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

/** Read-only provider for handing single files to other apps. Paths are revalidated against storage roots on every open. */
public class FilesProvider extends ContentProvider {
  static final String AUTH = "com.android.cts.kitsunebihome.files";

  static Uri uriFor(File f) {
    String enc = Base64.encodeToString(f.getAbsolutePath().getBytes(java.nio.charset.Charset.forName("UTF-8")), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    return new Uri.Builder().scheme("content").authority(AUTH).appendPath("f").appendPath(enc).appendPath(f.getName()).build();
  }

  private File resolve(Uri u) throws FileNotFoundException {
    List<String> seg = u.getPathSegments();
    if (seg.size() != 3 || !"f".equals(seg.get(0))) throw new FileNotFoundException("bad uri");
    try {
      File f = new File(new String(Base64.decode(seg.get(1), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING), "UTF-8"));
      File c = f.getCanonicalFile();
      if (!c.isFile() || FileOps.rootOf(c, FilesPage.roots(getContext())) == null || FileOps.isRoot(c, FilesPage.roots(getContext()))) throw new FileNotFoundException("not allowed");
      return c;
    } catch (FileNotFoundException e) { throw e; } catch (Exception e) { throw new FileNotFoundException("bad uri"); }
  }

  @Override public boolean onCreate() { return true; }
  @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new SecurityException("read only");
    return ParcelFileDescriptor.open(resolve(u), ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
    File f; try { f = resolve(u); } catch (FileNotFoundException e) { return null; }
    String[] cols = proj != null ? proj : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor c = new MatrixCursor(cols); Object[] row = new Object[cols.length];
    for (int i = 0; i < cols.length; i++) row[i] = OpenableColumns.DISPLAY_NAME.equals(cols[i]) ? f.getName() : OpenableColumns.SIZE.equals(cols[i]) ? (Object) Long.valueOf(f.length()) : null;
    c.addRow(row); return c;
  }
  @Override public String getType(Uri u) { List<String> s = u.getPathSegments(); return s.size() == 3 ? FileOps.mimeFor(s.get(2)) : null; }
  @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
  @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
