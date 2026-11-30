package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Base64;
import java.io.*;
import java.util.List;

/** Search-only grants revalidate canonical containment, public path and permissions at OPEN time. */
public class SearchFilesProvider extends ContentProvider {
  static final String AUTH = "com.android.cts.kitsunebihome.searchfiles";
  static Uri uriFor(File file) {
    String encoded = Base64.encodeToString(file.getAbsolutePath().getBytes(java.nio.charset.Charset.forName("UTF-8")), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    return new Uri.Builder().scheme("content").authority(AUTH).appendPath(encoded).build();
  }
  private File resolve(Uri uri) throws FileNotFoundException {
    try {
      List<String> segments = uri.getPathSegments();
      if (!AUTH.equals(uri.getAuthority()) || segments.size() != 1 || segments.get(0).length() > 4096 || !SearchIndex.broadAccess(getContext())) throw new FileNotFoundException();
      File f = new File(new String(Base64.decode(segments.get(0), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING), "UTF-8"));
      if (!f.isFile() || !f.canRead()) throw new FileNotFoundException();
      for (File root : FilesPage.roots(getContext())) if (SearchModel.allowedFile(root, f)) return f;
    } catch (Exception ignored) {}
    throw new FileNotFoundException("Search file is no longer accessible");
  }
  @Override public boolean onCreate() { return true; }
  @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new SecurityException("Read only");
    File f = resolve(uri);
    // O_NOFOLLOW closes the last-component race; recheck the opened inode path for parent races.
    try {
      java.io.FileDescriptor fd = android.system.Os.open(f.getPath(), android.system.OsConstants.O_RDONLY | android.system.OsConstants.O_NOFOLLOW | android.system.OsConstants.O_NONBLOCK, 0);
      try {
        if (!android.system.OsConstants.S_ISREG(android.system.Os.fstat(fd).st_mode)) throw new FileNotFoundException();
        ParcelFileDescriptor result = ParcelFileDescriptor.dup(fd);
        try {
          String actual = android.system.Os.readlink("/proc/self/fd/" + result.getFd());
          boolean allowed = false;
          for (File root : FilesPage.roots(getContext())) if (SearchModel.allowedFile(root, new File(actual))) { allowed = true; break; }
          if (!allowed || !new File(actual).getCanonicalPath().equals(f.getCanonicalPath())) throw new FileNotFoundException();
          return result;
        } catch (Exception e) { result.close(); throw e; }
      } finally { android.system.Os.close(fd); }
    } catch (Exception e) { throw new FileNotFoundException("Search file changed while opening"); }
  }
  @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
    try {
      File f = resolve(uri); String[] columns = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
      MatrixCursor c = new MatrixCursor(columns); Object[] row = new Object[columns.length];
      for (int i = 0; i < columns.length; i++) row[i] = OpenableColumns.DISPLAY_NAME.equals(columns[i]) ? f.getName() : OpenableColumns.SIZE.equals(columns[i]) ? Long.valueOf(f.length()) : null;
      c.addRow(row); return c;
    } catch (FileNotFoundException e) { return null; }
  }
  @Override public String getType(Uri uri) { try { return FileOps.mimeFor(resolve(uri).getName()); } catch (Exception e) { return null; } }
  @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
  @Override public int delete(Uri uri, String s, String[] args) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri uri, ContentValues values, String s, String[] args) { throw new UnsupportedOperationException(); }
}
