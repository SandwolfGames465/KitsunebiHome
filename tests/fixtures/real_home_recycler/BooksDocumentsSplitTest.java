package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

/** Split policy, durable source snapshot, actual library scans and actual reader intents. No hardware claims. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome")
public class BooksDocumentsSplitTest {
  Application app;
  SharedPreferences sp;
  @Before public void before() {
    app = RuntimeEnvironment.getApplication();
    sp = app.getSharedPreferences("k", 0);
    sp.edit().clear().putBoolean("default_books", false).putBoolean("default_documents", false)
      .putBoolean("permOnboarded", true).putBoolean("dataHidden", true)
      .putBoolean("hideDock", true).putString("tabs", "home,books,apps")
      .putBoolean("tabsCustomized", true).commit();
  }
  Set<String> names(String kind) {
    Set<String> out = new HashSet<String>();
    for (DocumentLibrary.Item i : DocumentLibrary.scan(app, sp, kind)) out.add(i.name);
    return out;
  }
  File folder(String name) {
    File f = new File(Environment.getExternalStorageDirectory(), "Kitsunebi/" + name);
    f.mkdirs(); return f;
  }
  void touch(File dir, String name) throws IOException { assertTrue(new File(dir, name).createNewFile()); }
  String source(File f, String label) { return Uri.fromFile(f).toString() + "\t" + label; }

  @Test public void formatsAreDisjointAndCaseInsensitive() {
    for (String n : new String[]{"a.epub", "A.EPUB"}) {
      assertTrue(DocumentLibrary.accepts("books", n, null));
      assertFalse(DocumentLibrary.accepts("documents", n, null));
    }
    for (String n : new String[]{"a.pdf", "a.DOCX", "a.doc", "a.xls", "a.xlsx", "a.ppt", "a.pptx", "a.odt", "a.ods", "a.odp", "a.rtf", "a.csv"}) {
      assertTrue(n, DocumentLibrary.accepts("documents", n, null));
      assertFalse(n, DocumentLibrary.accepts("books", n, null));
    }
    for (String n : new String[]{"a.apk", "a.zip", "a.mp4", "a.jpg", "a.exe"}) {
      assertFalse(DocumentLibrary.accepts("books", n, null));
      assertFalse(DocumentLibrary.accepts("documents", n, null));
    }
  }
  @Test public void mimeFallbackCannotPutEpubInDocuments() {
    assertTrue(DocumentLibrary.accepts("books", "untitled", "application/epub+zip"));
    assertFalse(DocumentLibrary.accepts("documents", "untitled", "application/epub+zip"));
    assertFalse(DocumentLibrary.accepts("documents", "book.epub", "application/pdf"));
    assertTrue(DocumentLibrary.accepts("documents", "untitled", "application/pdf"));
    assertTrue(DocumentLibrary.accepts("documents", "untitled", "application/vnd.oasis.opendocument.text"));
  }
  @Test public void pickerFiltersMatchTheSplit() {
    assertArrayEquals(new String[]{"application/epub+zip"}, DocumentKinds.pickerMimes("books"));
    List<String> d = Arrays.asList(DocumentKinds.pickerMimes("documents"));
    assertTrue(d.contains("application/pdf")); assertTrue(d.contains("application/msword"));
    assertFalse(d.contains("application/epub+zip")); assertFalse(d.contains("*/*"));
  }
  @Test public void bothOldDefaultFoldersStillWorkWithoutMovingFiles() throws Exception {
    File b = folder("Books"), d = folder("Documents");
    touch(b, "split-old.epub"); touch(b, "split-old.pdf"); touch(b, "split-old.docx");
    touch(d, "split-new.epub"); touch(d, "split-new.pdf"); touch(d, "split-new.ods");
    sp.edit().putBoolean("default_books", true).putBoolean("default_documents", true).commit();
    Set<String> bn = names("books"), dn = names("documents");
    assertTrue(bn.containsAll(Arrays.asList("split-old.epub", "split-new.epub")));
    assertFalse(bn.contains("split-old.pdf")); assertFalse(bn.contains("split-new.ods"));
    assertTrue(dn.containsAll(Arrays.asList("split-old.pdf", "split-old.docx", "split-new.pdf", "split-new.ods")));
    assertFalse(dn.contains("split-old.epub")); assertFalse(dn.contains("split-new.epub"));
    assertTrue(new File(b, "split-old.pdf").isFile()); assertTrue(new File(d, "split-new.epub").isFile());
  }
  @Test public void explicitBooksFolderIsReusedAndNotRemoved() throws Exception {
    File f = folder("split-explicit"); touch(f, "a.epub"); touch(f, "b.pdf"); touch(f, "c.docx");
    String raw = source(f, "My old folder");
    sp.edit().putString("lib_books", raw).commit();
    assertEquals(Collections.singleton("a.epub"), names("books"));
    assertEquals(new HashSet<String>(Arrays.asList("b.pdf", "c.docx")), names("documents"));
    assertEquals(raw, sp.getString("lib_books", "")); assertEquals(raw, sp.getString("lib_documents", ""));
  }
  @Test public void explicitFileWithStrippedLabelRetainsCorrectReaderType() throws Exception {
    File f = folder("split-files"); touch(f, "Novel.epub"); touch(f, "Letter.pdf");
    String raw = source(new File(f, "Novel.epub"), "Novel") + "\n" + source(new File(f, "Letter.pdf"), "Letter");
    sp.edit().putString("lib_books", raw).commit();
    List<DocumentLibrary.Item> b = DocumentLibrary.scan(app, sp, "books"), d = DocumentLibrary.scan(app, sp, "documents");
    assertEquals(1, b.size()); assertEquals(DocumentKinds.EPUB, DocumentKinds.type(b.get(0).name, b.get(0).mime));
    assertEquals(1, d.size()); assertEquals(DocumentKinds.PDF, DocumentKinds.type(d.get(0).name, d.get(0).mime));
  }
  @Test public void rawUrisIncludingMissingAndMalformedEntriesSurviveRepeatedMigration() {
    String raw = "file:///storage/GONE/Books\tUnmounted\ncontent://gone/tree/root\tSD card\ncontent://gone/document/1\tOld.epub\ncontent://gone/document/2\tPaper.pdf\nbroken\n";
    sp.edit().putString("lib_books", raw).putString("lib_music", "keep music")
      .putString("lib_video", "keep video").putString("lib_audiobooks", "keep audio").commit();
    DocumentLibraries.ensure(sp);
    Map<String, ?> once = new HashMap<String, Object>(sp.getAll());
    for (int i = 0; i < 3; i++) {
      names("books"); names("documents");
      DocumentLibraries.ensure(app.getSharedPreferences("k", Context.MODE_MULTI_PROCESS));
    }
    assertEquals(raw, sp.getString("lib_books", "")); assertEquals(raw, sp.getString("lib_documents", ""));
    assertEquals(once, sp.getAll());
  }
  @Test public void offlineKnownTypesRemainInTheirOwnLibraries() {
    sp.edit().putString("lib_books", "content://gone/document/1\tNovel.epub\ncontent://gone/document/2\tPaper.pdf\ncontent://gone/document/3\tLetter.docx").commit();
    assertEquals(Collections.singleton("Novel.epub"), names("books"));
    assertEquals(new HashSet<String>(Arrays.asList("Paper.pdf", "Letter.docx")), names("documents"));
  }
  @Test public void explicitDocumentsSourcesAreKeptAndBooksAreOnlyCopiedOnce() {
    sp.edit().putString("lib_books", "content://gone/1\tBook.epub")
      .putString("lib_documents", "content://gone/2\tLetter.docx").commit();
    DocumentLibraries.ensure(sp);
    assertEquals("content://gone/2\tLetter.docx\ncontent://gone/1\tBook.epub", sp.getString("lib_documents", ""));
    sp.edit().putString("lib_documents", "chosen replacement").putString("lib_books", "new books choice").commit();
    DocumentLibraries.ensure(sp); assertEquals("chosen replacement", sp.getString("lib_documents", ""));
  }
  @Test public void documentsDefaultInheritsOldDisabledFlagUnlessAlreadyExplicit() {
    sp.edit().remove("default_documents").putBoolean("default_books", false).commit();
    DocumentLibraries.ensure(sp); assertFalse(sp.getBoolean("default_documents", true));
    sp.edit().remove(DocumentLibraries.MIGRATED).putBoolean("default_books", true).putBoolean("default_documents", false).commit();
    DocumentLibraries.ensure(sp); assertFalse(sp.getBoolean("default_documents", true));
  }
  @Test public void documentsIsOffFreshAndUpgradedButAddable() {
    for (String saved : new String[]{null, TabOrder.LEGACY, TabOrder.LEGACY_NO_WIDGETS, TabOrder.DEFAULT, "home,books,apps,music"}) {
      List<String> tabs = TabOrder.resolve(saved, false, false, true);
      assertFalse(tabs.contains("documents")); assertTrue(TabOrder.available(tabs, true).contains("documents"));
    }
    assertEquals("Books", TabState.name("books")); assertEquals("Documents", TabState.name("documents"));
    assertTrue(Arrays.asList(LibrarySettings.KINDS).contains("documents"));
  }
  @Test public void customBooksPositionAndOptInDocumentsSurviveSaveAndReload() {
    String saved = "music,books,home,apps";
    sp.edit().putString("tabs", saved).commit(); DocumentLibraries.ensure(sp);
    TabState s = TabState.load(app); assertEquals(Arrays.asList(saved.split(",")), s.tabs);
    s.tabs.add(2, "documents"); s.save();
    assertEquals("music,books,documents,home,apps", sp.getString("tabs", ""));
    DocumentLibraries.ensure(sp); assertEquals(s.tabs, TabState.load(app).tabs);
    assertFalse(TabOrder.available(s.tabs, true).contains("documents"));
    assertEquals("books", s.tabs.get(1));
  }

  public static class Sources extends ContentProvider {
    public boolean onCreate() { return true; }
    public Cursor query(Uri u, String[] p, String s, String[] a, String sort) {
      if (u.toString().contains("/children")) {
        MatrixCursor c = new MatrixCursor(new String[]{"document_id", "_display_name", "mime_type"});
        c.addRow(new Object[]{"root:1", "Tree.epub", "application/epub+zip"});
        c.addRow(new Object[]{"root:2", "Tree.pdf", "application/pdf"});
        c.addRow(new Object[]{"root:3", "Tree.odt", "application/vnd.oasis.opendocument.text"});
        return c;
      }
      MatrixCursor c = new MatrixCursor(new String[]{"_display_name"}); c.addRow(new Object[]{"queried.pdf"}); return c;
    }
    public String getType(Uri u) { return u.getLastPathSegment().equals("mime-only") ? "application/epub+zip" : null; }
    public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
    public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
  }
  @Test public void safTreesKeepSameUriAndFilterFormats() {
    Robolectric.buildContentProvider(Sources.class).create("split.sources");
    String raw = "content://split.sources/tree/root\tMy SAF tree";
    sp.edit().putString("lib_books", raw).commit();
    assertEquals(Collections.singleton("Tree.epub"), names("books"));
    assertEquals(new HashSet<String>(Arrays.asList("Tree.pdf", "Tree.odt")), names("documents"));
    assertEquals(raw, sp.getString("lib_books", "")); assertEquals(raw, sp.getString("lib_documents", ""));
  }
  @Test public void extensionlessSafUsesMetadataWithoutMixingTypes() {
    Robolectric.buildContentProvider(Sources.class).create("split.sources");
    sp.edit().putString("lib_books", "content://split.sources/document/mime-only\tUntitled\ncontent://split.sources/document/query-only\tPaper").commit();
    assertEquals(Collections.singleton("Untitled"), names("books"));
    assertEquals(Collections.singleton("Paper"), names("documents"));
  }
  @Test public void actualReaderIntentsKeepPdfAndEpubInternalAndOfficeExternal() throws Exception {
    ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
    try {
      MainActivity a = c.get();
      for (String n : new String[]{"Book.epub", "Paper.pdf"}) {
        Intent i = DocumentPage.openIntent(a, new DocumentLibrary.Item("content://split.docs/" + n, n, "test"));
        assertEquals(DocumentActivity.class.getName(), i.getComponent().getClassName());
        assertEquals(n, i.getStringExtra(DocumentActivity.EXTRA_TITLE));
        assertEquals("content://split.docs/" + n, i.getStringExtra(DocumentActivity.EXTRA_URI));
      }
      Intent office = DocumentPage.openIntent(a, new DocumentLibrary.Item("content://split.docs/Letter.docx", "Letter.docx", "test"));
      assertEquals(Intent.ACTION_VIEW, office.getAction()); assertNull(office.getComponent());
      assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document", office.getType());
      assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, office.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
      assertNotNull(office.getClipData());
    } finally { c.pause().stop().destroy(); }
  }
  @Test public void localOfficeUsesExistingReadOnlyProviderAndRejectsPrivateFiles() throws Exception {
    ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
    try {
      MainActivity a = c.get(); File dir = folder("split-share"); touch(dir, "Letter.docx");
      Intent i = DocumentPage.openIntent(a, new DocumentLibrary.Item(Uri.fromFile(new File(dir, "Letter.docx")).toString(), "Letter.docx", "test"));
      assertEquals("content", i.getData().getScheme()); assertEquals(FilesProvider.AUTH, i.getData().getAuthority());
      assertEquals(Intent.ACTION_VIEW, i.getAction()); assertNotNull(i.getClipData());
      try {
        DocumentPage.openIntent(a, new DocumentLibrary.Item("file:///data/data/another.app/private.docx", "private.docx", "test"));
        fail("private file exposed");
      } catch (IOException expected) {}
    } finally { c.pause().stop().destroy(); }
  }
}
