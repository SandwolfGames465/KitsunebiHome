package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

public final class PerformanceReportFile extends ContentProvider {
  static final Uri URI = Uri.parse("content://com.android.cts.kitsunebihome.performance/performance-report.txt");
  @Override public boolean onCreate() { return true; }
  private File file() { return new File(getContext().getFilesDir(), "performance-report.txt"); }
  @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    if (!URI.equals(u) || !"r".equals(mode)) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
    if (!URI.equals(u) || !file().isFile()) return null;
    String[] cols = proj == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : proj;
    MatrixCursor cursor = new MatrixCursor(cols, 1);
    Object[] row = new Object[cols.length];
    for (int i=0; i<cols.length; i++) {
      if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = file().getName();
      if (OpenableColumns.SIZE.equals(cols[i])) row[i] = file().length();
    }
    cursor.addRow(row);
    return cursor;
  }
  @Override public String getType(Uri u) { return URI.equals(u) ? "text/plain" : null; }
  @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
  @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
}
