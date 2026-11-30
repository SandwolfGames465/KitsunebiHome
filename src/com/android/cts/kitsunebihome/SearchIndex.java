package com.android.cts.kitsunebihome;

import android.Manifest;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.database.sqlite.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Private metadata-only index. No file contents, private app data, network providers or NAS. */
final class SearchIndex extends SQLiteOpenHelper {
  static final long FIVE_DAYS = 5L * 24 * 60 * 60 * 1000;
  static final int MAX_FILES = 25000, MAX_DIRS = 2500, MAX_WATCHES = 128;
  static final String LOCAL_DOCUMENTS = "com.android.externalstorage.documents";
  private static SearchIndex shared;
  static synchronized SearchIndex get(Context c) { if (shared == null) shared = new SearchIndex(c.getApplicationContext()); return shared; }
  private final Context context;
  interface ScanWork { void run(ScanCancellation cancellation); }
  interface ScanHandle { void cancel(); }
  static final class ScanCancellation {
    private volatile boolean cancelled;
    private CancellationSignal provider;
    boolean cancelled() { return cancelled || Thread.currentThread().isInterrupted(); }
    void check() { if (cancelled()) throw new OperationCanceledException(); }
    void attach(CancellationSignal signal) {
      synchronized (this) { if (!cancelled) { provider = signal; return; } }
      signal.cancel(); throw new OperationCanceledException();
    }
    synchronized void detach(CancellationSignal signal) { if (provider == signal) provider = null; }
    void cancel() {
      CancellationSignal signal;
      synchronized (this) { cancelled = true; signal = provider; provider = null; }
      if (signal != null) signal.cancel();
    }
  }
  private final ExecutorService scan;
  private final ScanWork work;
  private final Object passes = new Object();
  private Pass pending;
  private static final class Pass {
    final ScanCancellation cancellation = new ScanCancellation();
    final List<Completion> listeners = new ArrayList<Completion>();
    boolean independent;
  }
  private final class Completion implements ScanHandle {
    final Pass pass;
    Runnable callback;
    boolean cancelled, delivered;
    Completion(Pass pass, Runnable callback) { this.pass = pass; this.callback = callback; }
    public void cancel() {
      boolean stop;
      synchronized (passes) {
        if (cancelled || delivered) return;
        cancelled = true; callback = null; pass.listeners.remove(this);
        stop = !pass.independent && pass.listeners.isEmpty();
        // Mark cancellation before releasing the coordinator lock, so a new independent
        // caller cannot accidentally join the stopped pass instead of getting a fresh one.
        if (stop) pass.cancellation.cancel();
      }
    }
    void dispatch() {
      main.post(new Runnable() { public void run() {
        Runnable action;
        synchronized (passes) {
          if (cancelled || delivered) return;
          delivered = true; action = callback; callback = null;
        }
        if (action != null) action.run();
      }});
    }
  }
  private final Handler main = new Handler(Looper.getMainLooper());
  private static final ScheduledExecutorService timeouts = Executors.newSingleThreadScheduledExecutor();
  private final List<FileObserver> watches = new ArrayList<FileObserver>();
  private final Runnable changed = new Runnable() { public void run() { refresh(false, null); }};
  private boolean observing;
  volatile String status = "Index not yet built";
  SearchIndex(Context c) { this(c, Executors.newSingleThreadExecutor(), null); }
  SearchIndex(Context c, ExecutorService executor, ScanWork work) {
    super(c, "universal-search.db", null, 1); context = c; scan = executor; this.work = work; setWriteAheadLoggingEnabled(true);
  }
  @Override public void onCreate(SQLiteDatabase db) {
    db.execSQL("CREATE TABLE entries (id TEXT PRIMARY KEY, label TEXT NOT NULL, target TEXT NOT NULL, source TEXT NOT NULL, parent TEXT NOT NULL, seen INTEGER NOT NULL)");
    db.execSQL("CREATE INDEX search_parent ON entries(parent)");
    db.execSQL("CREATE TABLE app_cache (id TEXT PRIMARY KEY, kind INTEGER, label TEXT, target TEXT, pkg TEXT)");
  }
  @Override public void onUpgrade(SQLiteDatabase db, int old, int next) {}
  void start() {
    SearchIndexJob.schedule(context);
    // Receiver and observers live only in the launcher process, never the player process.
    synchronized (this) { if (observing) return; observing = true; }
    IntentFilter packages = new IntentFilter(); packages.addAction(Intent.ACTION_PACKAGE_ADDED); packages.addAction(Intent.ACTION_PACKAGE_REMOVED); packages.addAction(Intent.ACTION_PACKAGE_CHANGED); packages.addDataScheme("package");
    register(packages);
    IntentFilter mounts = new IntentFilter(); mounts.addAction(Intent.ACTION_MEDIA_MOUNTED); mounts.addAction(Intent.ACTION_MEDIA_UNMOUNTED); mounts.addAction(Intent.ACTION_MEDIA_REMOVED); mounts.addDataScheme("file"); register(mounts);
    try { context.getContentResolver().registerContentObserver(android.provider.MediaStore.Files.getContentUri("external"), true, new ContentObserver(main) {
      @Override public void onChange(boolean self) { signal(); }
    }); } catch (RuntimeException ignored) {}
    scan.execute(new Runnable() { public void run() {
      long last = context.getSharedPreferences("search", 0).getLong("last", 0), now = System.currentTimeMillis();
      if (last == 0 || now < last || now - last >= FIVE_DAYS) refresh(false, null);
      else installWatches();
    }});
  }
  private void register(IntentFilter f) {
    BroadcastReceiver receiver = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { signal(); }};
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED); else context.registerReceiver(receiver, f);
  }
  private void signal() { main.removeCallbacks(changed); main.postDelayed(changed, 1400); }
  static boolean broadAccess(Context c) {
    if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
    return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
  }
  static boolean treeAllowed(Uri tree) {
    if (tree == null || !"content".equals(tree.getScheme()) || !LOCAL_DOCUMENTS.equals(tree.getAuthority()) || !DocumentsContract.isTreeUri(tree)) return false;
    try { String id = DocumentsContract.getTreeDocumentId(tree); int sep = id.indexOf(':');
      return sep > 0 && id.length() <= 2048 && SearchModel.publicRelative(id.substring(sep + 1)) && id.substring(0, sep).matches("[A-Za-z0-9_-]+");
    } catch (RuntimeException e) { return false; }
  }
  List<Uri> trees() {
    List<Uri> out = new ArrayList<Uri>();
    for (UriPermission permission : context.getContentResolver().getPersistedUriPermissions()) if (out.size() < 8 && permission.isReadPermission() && treeAllowed(permission.getUri())) out.add(permission.getUri());
    return out;
  }
  void refresh(final boolean manual, final Runnable done) { request(true, done); }
  ScanHandle refreshForJob(Runnable done) { return request(false, done); }
  private ScanHandle request(boolean independent, Runnable done) {
    final Pass pass;
    final Completion completion;
    boolean launch = false;
    synchronized (passes) {
      if (pending == null || pending.cancellation.cancelled()) { pending = new Pass(); launch = true; }
      pass = pending; pass.independent |= independent;
      completion = new Completion(pass, done);
      if (!independent || done != null) pass.listeners.add(completion);
    }
    if (launch) scan.execute(new Runnable() { public void run() {
      try {
        pass.cancellation.check(); status = "Indexing local storage...";
        if (work != null) work.run(pass.cancellation); else crawl(pass.cancellation);
      } catch (OperationCanceledException e) { status = "Indexing stopped. Previous results retained."; }
      catch (RuntimeException e) { status = "Index incomplete. Previous results retained."; }
      finally {
        List<Completion> finished;
        synchronized (passes) {
          if (pending == pass) pending = null;
          finished = new ArrayList<Completion>(pass.listeners); pass.listeners.clear();
        }
        for (Completion c : finished) c.dispatch();
      }
    }});
    return completion;
  }
  private static final class Budget {
    final ScanCancellation cancellation;
    Budget() { this(new ScanCancellation()); }
    Budget(ScanCancellation cancellation) { this.cancellation = cancellation; }
    int files, dirs; final long deadline = SystemClock.elapsedRealtime() + 30000;
    boolean available() { return !cancellation.cancelled() && files < MAX_FILES && dirs < MAX_DIRS && SystemClock.elapsedRealtime() < deadline && !Thread.currentThread().isInterrupted(); }
  }
  private void crawl(ScanCancellation cancellation) {
    cancellation.check();
    SQLiteDatabase db = getWritableDatabase(); Budget budget = new Budget(cancellation);
    long now = System.currentTimeMillis();
    SharedPreferences prefs = context.getSharedPreferences("search", 0);
    long mark = Math.max(now, prefs.getLong("scanMark", 0) + 1);
    prefs.edit().putLong("scanMark", mark).apply();
    boolean complete = true;
    List<File> roots = broadAccess(context) ? FilesPage.roots(context) : Collections.<File>emptyList();
    cancellation.check();
    synchronized (watches) { for (FileObserver w : watches) w.stopWatching(); watches.clear(); }
    for (File root : roots) { if (!budget.available()) { complete = false; break; } complete &= walkFiles(db, root, budget, mark); }
    cancellation.check();
    for (Uri tree : trees()) { if (!budget.available()) { complete = false; break; } complete &= walkTree(db, tree, budget, mark); }
    cancellation.check();
    // Hard cap persistent rows too, including orphaned entries from removed subfolders.
    db.execSQL("DELETE FROM entries WHERE rowid IN (SELECT rowid FROM entries ORDER BY seen DESC, id LIMIT -1 OFFSET " + MAX_FILES + ")");
    cancellation.check();
    if (complete) prefs.edit().putLong("last", now).apply();
    status = (complete ? "Index ready" : "Index paused at its safety limit") + ". " + budget.files + " files checked."
      + (!broadAccess(context) && trees().isEmpty() ? " Choose a local folder to include files." : "");
  }
  private void put(SQLiteDatabase db, String label, String target, String source, String parent, long mark) {
    ContentValues v = new ContentValues(); v.put("id", target); v.put("label", SearchModel.clean(label)); v.put("target", target); v.put("source", source); v.put("parent", parent); v.put("seen", mark);
    db.insertWithOnConflict("entries", null, v, SQLiteDatabase.CONFLICT_REPLACE);
  }
  private void watch(final File dir) {
    synchronized (watches) {
      if (watches.size() >= MAX_WATCHES) return;
      FileObserver w = new FileObserver(dir.getPath(), FileObserver.CREATE | FileObserver.DELETE | FileObserver.MOVED_FROM | FileObserver.MOVED_TO | FileObserver.CLOSE_WRITE | FileObserver.DELETE_SELF | FileObserver.MOVE_SELF) {
        @Override public void onEvent(int event, String path) { signal(); }
      }; w.startWatching(); watches.add(w);
    }
  }
  private void installWatches() {
    // A bounded metadata reconciliation discovers changed and newly mounted directories.
    // No scan is queued per file event; events coalesce through the same single scan gate.
    refresh(false, null);
  }
  private boolean walkFiles(SQLiteDatabase db, File root, Budget b, long mark) {
    ArrayDeque<File> todo = new ArrayDeque<File>(); Set<String> seen = new HashSet<String>(); todo.add(root); boolean complete = true;
    while (!todo.isEmpty() && b.available()) {
      File dir = todo.removeFirst(); if (!seen.add(dir.getAbsolutePath())) continue; b.dirs++;
      if (!dir.equals(root) && !SearchModel.allowedFile(root, dir)) continue;
      b.cancellation.check();
      File[] children = dir.listFiles(); b.cancellation.check(); if (children == null) { complete = false; continue; }
      watch(dir); String parent = dir.getAbsolutePath(); boolean listed = true;
      db.beginTransaction(); try {
        for (File file : children) {
          if (!b.available()) { listed = false; complete = false; break; }
          if (!SearchModel.allowedFile(root, file) || !file.canRead()) continue;
          if (file.isDirectory()) { if (todo.size() < MAX_DIRS) todo.addLast(file); else complete = false; }
          else if (file.isFile()) { b.files++; put(db, file.getName(), file.getAbsolutePath(), root.getAbsolutePath(), parent, mark); }
        }
        // Only retire immediate children of a directory actually listed successfully.
        b.cancellation.check();
        if (listed) db.delete("entries", "parent=? AND seen<>?", new String[]{parent, String.valueOf(mark)});
        b.cancellation.check();
        db.setTransactionSuccessful();
      } finally { db.endTransaction(); }
    }
    b.cancellation.check();
    return complete && todo.isEmpty();
  }
  private Cursor queryBounded(Uri uri, String[] columns, CancellationSignal cancellation) {
    return queryBounded(uri, columns, cancellation, null);
  }
  private Cursor queryBounded(Uri uri, String[] columns, final CancellationSignal cancellation, final ScanCancellation owner) {
    if (owner != null) { owner.check(); owner.attach(cancellation); }
    Runnable timeout = new Runnable() { public void run() { cancellation.cancel(); }};
    final ScheduledFuture<?> alarm = timeouts.schedule(timeout, 2500, TimeUnit.MILLISECONDS);
    try {
      Cursor cursor = context.getContentResolver().query(uri, columns, null, null, null, cancellation);
      if (cursor == null) { alarm.cancel(false); if (owner != null) owner.detach(cancellation); return null; }
      return new CursorWrapper(cursor) { @Override public void close() {
        try { super.close(); } finally { alarm.cancel(false); if (owner != null) owner.detach(cancellation); }
      }};
    } catch (RuntimeException e) { alarm.cancel(false); if (owner != null) owner.detach(cancellation); throw e; }
  }
  private boolean walkTree(SQLiteDatabase db, Uri tree, Budget b, long mark) {
    String rootId = DocumentsContract.getTreeDocumentId(tree); ArrayDeque<String> todo = new ArrayDeque<String>(); todo.add(rootId); Set<String> visited = new HashSet<String>(); boolean complete = true;
    while (!todo.isEmpty() && b.available()) {
      String id = todo.removeFirst(); if (!visited.add(id)) continue; b.dirs++;
      Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
      String parent = children.toString(); boolean listed = true;
      try (Cursor c = queryBounded(children, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_FLAGS}, new CancellationSignal(), b.cancellation)) {
        if (c == null) { complete = false; continue; }
        db.beginTransaction(); try {
          while (c.moveToNext()) {
            if (!b.available()) { listed = false; complete = false; break; }
            String child = c.getString(0), label = c.getString(1), mime = c.getString(2); int flags = c.getInt(3);
            if (!descendant(rootId, child) || !SearchModel.publicRelative(child.substring(child.indexOf(':') + 1)) || !SearchModel.publicRelative(label)) continue;
            // Virtual documents may require a network fetch or special conversion.
            if ((flags & 512) != 0) continue;
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) { if (todo.size() < MAX_DIRS) todo.addLast(child); else complete = false; }
            else { b.files++; put(db, label, DocumentsContract.buildDocumentUriUsingTree(tree, child).toString(), tree.toString(), parent, mark); }
          }
          b.cancellation.check();
          if (listed) db.delete("entries", "parent=? AND seen<>?", new String[]{parent, String.valueOf(mark)});
          b.cancellation.check();
          db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
      } catch (OperationCanceledException e) { throw e; }
      catch (RuntimeException e) { complete = false; }
    }
    b.cancellation.check();
    return complete && todo.isEmpty();
  }
  static boolean descendant(String root, String child) { return child != null && (root.endsWith(":") ? child.startsWith(root) && child.length() > root.length() : child.startsWith(root + "/")); }
  /** Called on a worker for every cache hit and again immediately before opening. */
  boolean available(SearchModel.Entry e) {
    if (e.kind != SearchModel.FILE) return true;
    if (!e.target.startsWith("content:")) {
      if (!broadAccess(context)) return false;
      File file = new File(e.target);
      if (!file.isFile() || !file.canRead()) return false;
      for (File root : FilesPage.roots(context)) if (SearchModel.allowedFile(root, file)) return true;
      return false;
    }
    Uri doc = Uri.parse(e.target);
    if (!LOCAL_DOCUMENTS.equals(doc.getAuthority())) return false;
    try {
      String child = DocumentsContract.getDocumentId(doc);
      for (Uri tree : trees()) if (descendant(DocumentsContract.getTreeDocumentId(tree), child) && SearchModel.publicRelative(child.substring(child.indexOf(':') + 1))) {
        try (Cursor c = queryBounded(doc, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID}, new CancellationSignal())) { return c != null && c.moveToFirst(); }
      }
    } catch (RuntimeException ignored) {}
    return false;
  }
  List<SearchModel.Entry> files(String query) {
    List<SearchModel.Entry> out = new ArrayList<SearchModel.Entry>(); String q = SearchModel.clean(query);
    if (q.length() == 0) return out;
    // Parameterized LIKE with escaped metacharacters. Never interpolate user SQL.
    String escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    try (Cursor c = getReadableDatabase().query("entries", new String[]{"id", "label", "target", "source"}, "label LIKE ? ESCAPE '\\'", new String[]{"%" + escaped + "%"}, null, null, "label COLLATE NOCASE, id", "160")) {
      long deadline = SystemClock.elapsedRealtime() + 1800;
      while (c.moveToNext() && out.size() < 40 && !Thread.currentThread().isInterrupted() && SystemClock.elapsedRealtime() < deadline) {
        SearchModel.Entry e = new SearchModel.Entry(SearchModel.FILE, "file:" + c.getString(0), c.getString(1), "File", c.getString(2), "");
        if (available(e)) out.add(e);
      }
    } catch (RuntimeException ignored) { status = "Index unavailable. Reindex to retry."; }
    return out;
  }
  /** Only launcher-visible apps supplied by MainActivity; hidden/uninstalled rechecked here. */
  List<SearchModel.Entry> apps(List<ApplicationInfo> apps, Set<String> storedHidden) {
    List<SearchModel.Entry> out = new ArrayList<SearchModel.Entry>(); PackageManager pm = context.getPackageManager();
    // Stored hidden packages are inventory, never a permanent cache exclusion or old query policy.
    Map<String, ApplicationInfo> inventory = new LinkedHashMap<String, ApplicationInfo>();
    for (ApplicationInfo app : apps) inventory.put(app.packageName, app);
    Set<String> hidden = HiddenApps.get(context.getSharedPreferences("k", 0));
    Set<String> missing = new HashSet<String>(storedHidden); missing.addAll(hidden);
    for (String pkg : missing) if (!inventory.containsKey(pkg)) try { inventory.put(pkg, pm.getApplicationInfo(pkg, 0)); } catch (PackageManager.NameNotFoundException ignored) {}
    Set<String> visible = new HashSet<String>();
    for (ApplicationInfo app : inventory.values()) {
      if (out.size() >= 1500 || Thread.currentThread().isInterrupted()) break;
      try { ApplicationInfo installed = pm.getApplicationInfo(app.packageName, 0); if (!installed.enabled) continue;
        visible.add(app.packageName); out.add(new SearchModel.Entry(SearchModel.APP, "app:" + app.packageName, installed.loadLabel(pm).toString(), "App", app.packageName, app.packageName));
      } catch (PackageManager.NameNotFoundException ignored) {}
    }
    if (Build.VERSION.SDK_INT >= 25) SearchShortcuts.add(context, visible, out);
    // Persist all queried public entries, including hidden packages. Never trust this cache for launch.
    SQLiteDatabase db = getWritableDatabase();
    db.beginTransaction(); try {
      db.delete("app_cache", null, null);
      for (SearchModel.Entry e : out) { ContentValues v = new ContentValues(); v.put("id", e.id); v.put("kind", e.kind); v.put("label", e.label); v.put("target", e.target); v.put("pkg", e.pkg); db.insert("app_cache", null, v); }
      db.setTransactionSuccessful();
    } finally { db.endTransaction(); }
    return SearchModel.visible(out, HiddenApps.get(context.getSharedPreferences("k", 0)));
  }
}
