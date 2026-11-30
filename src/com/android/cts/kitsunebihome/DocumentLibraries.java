package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;

/** Snapshot old mixed sources before either library can edit them. No storage access or tab changes. */
final class DocumentLibraries {
  static final String MIGRATED = "documentsSplitV1";
  static synchronized void ensure(SharedPreferences sp) {
    if (sp.getBoolean(MIGRATED, false)) return;
    String books = sp.getString("lib_books", "");
    String docs = sp.getString("lib_documents", "");
    // Keep raw URI entries, labels, malformed lines, and unavailable volumes unchanged.
    // The readers filter formats. Never prune a source because storage is not mounted.
    if (!books.isEmpty()) docs = docs.isEmpty() ? books : docs + "\n" + books;
    SharedPreferences.Editor e = sp.edit().putString("lib_documents", docs);
    if (!sp.contains("default_documents")) e.putBoolean("default_documents", sp.getBoolean("default_books", true));
    // A single atomic preference update makes repeated startup and process restarts idempotent.
    e.putBoolean(MIGRATED, true).commit();
  }
}
