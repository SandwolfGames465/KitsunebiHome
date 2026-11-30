package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** Finder-like local search in the launcher's existing framed TV OSD. External widgets are untouched. */
final class SearchPanel {
  private final MainActivity a;
  private final SearchIndex index;
  private final Handler ui = new Handler(Looper.getMainLooper());
  // Each queue retains at most the newest query. Slow obsolete work cannot grow a queue.
  private final ThreadPoolExecutor local = worker();
  private final SearchAutocomplete autocomplete;
  private final SearchModel.Session session = new SearchModel.Session();
  private final List<ApplicationInfo> apps;
  private final Set<String> storedHidden;
  private final SearchRows list;
  private final EditText input;
  private final TextView status, engine;
  private final SharedPreferences prefs;
  private OsdDialog dialog;
  private final SharedPreferences.OnSharedPreferenceChangeListener visibility = new SharedPreferences.OnSharedPreferenceChangeListener() {
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
      if (!"hiddenApps".equals(key)) return;
      ui.post(new Runnable() { public void run() {
        if (closed) return;
        list.hide(HiddenApps.get(a.sp));
      }});
    }
  };
  private final SharedPreferences.OnSharedPreferenceChangeListener searchPreferences = new SharedPreferences.OnSharedPreferenceChangeListener() {
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
      if (!"suggestions".equals(key) && !"google".equals(key)) return;
      autocomplete.reset();
      ui.post(new Runnable() { public void run() {
        if (closed) return;
        suggestions = prefs.getBoolean("suggestions", false); google = prefs.getBoolean("google", false);
        engineLabel(); changed();
      }});
    }
  };
  private boolean closed, google, initialPublished, suggestions;
  private List<SearchModel.Entry> initial;
  private Runnable debounce;
  private long queryToken;
  private String query = "";
  private static ThreadPoolExecutor worker() {
    return new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
  }
  static void show(MainActivity a) { new SearchPanel(a).show(); }
  private SearchPanel(MainActivity owner) {
    a = owner; index = SearchIndex.get(a); index.start();
    // MainActivity's actual list is already Hide-filtered. Keep the stored set as a second boundary.
    apps = new ArrayList<ApplicationInfo>(a.allApps); storedHidden = HiddenApps.get(a.sp);
    prefs = a.getSharedPreferences("search", 0);
    autocomplete = new SearchAutocomplete(worker(), new Executor() { public void execute(Runnable r) { ui.post(r); }},
      new SearchAutocomplete.Consent() { public boolean allowed() { return prefs.getBoolean("suggestions", false); }},
      new SearchAutocomplete.Transport() { public List<SearchModel.Entry> fetch(String q, boolean google, SearchWeb.Request request) throws Exception { return SearchWeb.fetch(q, google, request); }});
    google = prefs.getBoolean("google", false); suggestions = prefs.getBoolean("suggestions", false);
    LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
    input = new EditText(a); input.setSingleLine(); input.setTextColor(0xffffffff); input.setHintTextColor(0xffb6bec8); input.setHint("Apps, shortcuts, music, documents..."); input.setImeOptions(EditorInfo.IME_ACTION_SEARCH); input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(160)}); body.addView(input, new LinearLayout.LayoutParams(-1, -2));
    engine = action("", new Runnable() { public void run() { google = !google; prefs.edit().putBoolean("google", google).apply(); engineLabel(); changed(); }}); body.addView(engine);
    final TextView suggest = action("", null); suggest.setText(suggestions ? "Web suggestions on (typed text is sent to the search engine)" : "Enable web suggestions (sends typed text to the search engine)");
    suggest.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      suggestions = !suggestions; prefs.edit().putBoolean("suggestions", suggestions).apply();
      suggest.setText(suggestions ? "Web suggestions on (typed text is sent to the search engine)" : "Enable web suggestions (sends typed text to the search engine)"); changed();
    }}); body.addView(suggest);
    status = new TextView(a); status.setTextColor(0xffb6bec8); status.setTextSize(14); status.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4)); status.setText("Local files only. No NAS. Shortcuts require the default launcher on Android 7.1 or newer."); body.addView(status);
    list = new SearchRows(a, new SearchRows.Open() { public void open(SearchModel.Entry entry) { SearchPanel.this.open(entry); }}); body.addView(list);
    body.addView(action("Not found? Reindex now.", new Runnable() { public void run() {
      status.setText("Indexing local storage..."); index.refresh(true, new Runnable() { public void run() { if (!closed) { status.setText(index.status); changed(); } }});
    }}));
    body.addView(action("Choose local, SD or USB folder", new Runnable() { public void run() {
      a.startActivity(new Intent(a, SearchAccessActivity.class));
    }}));
    dialog = new OsdDialog.Builder(a).setTitle("Search device or web").setView(body).setNegativeButton("Close", null).create();
    dialog.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface d) { close(); }});
    input.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int st, int count, int after) {}
      public void onTextChanged(CharSequence s, int st, int before, int count) { changed(); }
      public void afterTextChanged(Editable e) {}
    });
    input.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int action, android.view.KeyEvent event) {
      if (action == EditorInfo.IME_ACTION_SEARCH || (event != null && event.getAction() == KeyEvent.ACTION_UP && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
        if (list.getChildCount() > 0) list.getChildAt(0).requestFocus(); return true;
      } return false;
    }});
    a.sp.registerOnSharedPreferenceChangeListener(visibility);
    prefs.registerOnSharedPreferenceChangeListener(searchPreferences);
    engineLabel();
  }
  private TextView action(String text, final Runnable click) {
    TextView v = new TextView(a); v.setText(text); v.setTextColor(0xffffffff); v.setTextSize(16); v.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10)); v.setMinHeight(a.dp(48)); v.setFocusable(true); v.setClickable(true); v.setBackground(OsdDialog.focusBg(a));
    if (click != null) v.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { click.run(); }});
    return v;
  }
  private void engineLabel() { engine.setText("Search engine  " + (google ? "Google" : "DuckDuckGo") + "  (select to change)"); }
  private void show() {
    dialog.show(); input.requestFocus();
    dialog.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { close(); }
    });
  }
  private void close() { if (closed) return; closed = true; a.sp.unregisterOnSharedPreferenceChangeListener(visibility); prefs.unregisterOnSharedPreferenceChangeListener(searchPreferences); autocomplete.close(); session.begin(); ui.removeCallbacksAndMessages(null); local.shutdownNow(); }
  private void changed() {
    if (closed) return;
    final long autocompleteToken = autocomplete.reset();
    queryToken = session.begin(); query = SearchModel.clean(input.getText().toString());
    // Removing rows is only allowed for a deliberately changed query, never an async arrival.
    list.removeAllViews(); initialPublished = false; initial = new ArrayList<SearchModel.Entry>();
    if (debounce != null) ui.removeCallbacks(debounce);
    if (query.length() == 0) return;
    final long token = queryToken; final String q = query; final boolean useGoogle = google, useWeb = suggestions;
    debounce = new Runnable() { public void run() {
      if (!current(token)) return;
      // Direct web search is part of the initial relevance mix, even offline.
      initial.add(new SearchModel.Entry(SearchModel.WEB, "web:" + SearchModel.norm(q), q, "Search " + (useGoogle ? "Google" : "DuckDuckGo"), q, ""));
      local.execute(new Runnable() { public void run() {
        try {
          deliver(token, q, index.apps(apps, storedHidden));
          if (!Thread.currentThread().isInterrupted()) deliver(token, q, index.files(q));
        } catch (RuntimeException ignored) { /* Keep direct web search and the last published rows. */ }
      }});
      if (useWeb && q.length() >= 2) autocomplete.submit(autocompleteToken, q, useGoogle, new SearchAutocomplete.Result() {
        public void accept(List<SearchModel.Entry> values) { acceptResults(token, q, values); }
      });
      // A short initial window interleaves ready sources by relevance without waiting on the network.
      ui.postDelayed(new Runnable() { public void run() { if (current(token)) publish(token, q); }}, 110);
    }};
    ui.postDelayed(debounce, 220);
  }
  private boolean current(long token) { return !closed && session.generation() == token && !a.isFinishing() && !a.isDestroyed(); }
  private void deliver(final long token, final String q, final List<SearchModel.Entry> values) {
    ui.post(new Runnable() { public void run() {
      acceptResults(token, q, values);
    }});
  }
  private void acceptResults(long token, String q, List<SearchModel.Entry> values) {
    if (!current(token)) return;
    List<SearchModel.Entry> safe = SearchModel.visible(values, HiddenApps.get(a.sp));
    if (!initialPublished) initial.addAll(safe); else append(session.deliver(token, safe, q));
  }
  private void publish(long token, String q) {
    initialPublished = true; append(session.deliver(token, SearchModel.visible(initial, HiddenApps.get(a.sp)), q)); initial.clear();
  }
  private void append(List<SearchModel.Entry> rows) {
    // Existing row Views and their focus IDs remain alive. No notifyDataSetChanged or requestFocus.
    list.append(rows);
  }

  private void open(final SearchModel.Entry e) {
    if (e.kind == SearchModel.WEB) { try { a.startActivity(new Intent(Intent.ACTION_VIEW, SearchWeb.search(e.target, google))); } catch (RuntimeException x) { status.setText("No browser is available"); } return; }
    final long token = session.generation();
    local.execute(new Runnable() { public void run() {
      boolean allowed = true;
      if (e.pkg.length() != 0) {
        allowed = !HiddenApps.get(a.sp).contains(e.pkg);
        try { allowed &= a.getPackageManager().getApplicationInfo(e.pkg, 0).enabled; } catch (Exception x) { allowed = false; }
      } else allowed = index.available(e);
      final boolean ok = allowed;
      ui.post(new Runnable() { public void run() {
        if (!current(token)) return;
        if (!ok || (e.pkg.length() != 0 && HiddenApps.get(a.sp).contains(e.pkg))) { status.setText("This result is no longer available. Reindex to refresh files."); return; }
        try {
          if (e.kind == SearchModel.APP) a.launch(e.pkg);
          else if (e.kind == SearchModel.SHORTCUT && Build.VERSION.SDK_INT >= 25) SearchShortcuts.open(a, e);
          else if (e.kind == SearchModel.FILE) {
            Uri uri = e.target.startsWith("content:") ? Uri.parse(e.target) : SearchFilesProvider.uriFor(new File(e.target));
            Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, FileOps.mimeFor(e.label)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            view.setClipData(ClipData.newRawUri(e.label, uri)); a.startActivity(view);
          }
        } catch (RuntimeException x) { status.setText("This result cannot be opened. It may have moved or lost access."); }
      }});
    }});
  }
}
