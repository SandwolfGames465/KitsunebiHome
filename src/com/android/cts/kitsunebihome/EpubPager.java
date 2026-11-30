package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Paged EPUB view. JavaScript stays OFF: pagination is CSS multi-column plus native scrollTo.
 * Only the current book is served, from a fake https host, with a strict CSP. All else is blocked.
 */
final class EpubPager extends FrameLayout {
  static final String HOST = "appassets.kitsunebi.invalid";
  static final String BASE = "https://" + HOST + "/b/";
  static final String CSP = "default-src 'none'; img-src 'self'; style-src 'self' 'unsafe-inline'; font-src 'self'; script-src 'none'; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'";
  static final int PAD_DP = 20;

  interface Listener { void onPosition(int chapter, int page, int pages); void onError(String msg); }

  static final class Web extends WebView {
    Web(Context c) { super(c); }
    int range() { return computeHorizontalScrollRange(); }
  }

  private final Handler ui = new Handler(Looper.getMainLooper());
  private Web web;
  private EpubBook book;
  private Listener listener;
  private int chapter, pages = 1, page, font = ReaderPosition.FONT_DEFAULT;
  private int pendingPermille = 0; private boolean pendingLast;
  private int cssW, cssH, step, loadGen;
  private boolean destroyed; private volatile String expectedUrl;

  EpubPager(Context c) { super(c); setBackgroundColor(0xff101010); }

  /** False when no WebView implementation is installed. */
  boolean init(Listener l) {
    listener = l;
    try {
      web = new Web(getContext());
    } catch (RuntimeException t) { return false; } catch (LinkageError t) { return false; }
    web.setBackgroundColor(0xfff4f0e6);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(false); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
    s.setAllowFileAccessFromFileURLs(false); s.setAllowUniversalAccessFromFileURLs(false);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    s.setBlockNetworkLoads(true); s.setDomStorageEnabled(false); s.setDatabaseEnabled(false);
    s.setSupportMultipleWindows(false); s.setGeolocationEnabled(false); s.setSaveFormData(false);
    s.setBuiltInZoomControls(false); s.setSupportZoom(false); s.setJavaScriptCanOpenWindowsAutomatically(false);
    s.setTextZoom(font);
    web.setHorizontalScrollBarEnabled(false); web.setVerticalScrollBarEnabled(false);
    web.setOverScrollMode(View.OVER_SCROLL_NEVER);
    web.setFocusable(false); web.setFocusableInTouchMode(false);
    web.setDownloadListener(new DownloadListener() { public void onDownloadStart(String u, String ua, String cd, String m, long len) {} });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onCreateWindow(WebView v, boolean d, boolean g, android.os.Message m) { return false; }
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) { cb.onReceiveValue(null); return true; }
    });
    web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
      @Override public boolean shouldOverrideUrlLoading(WebView v, String u) { return true; }
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serve(r.getUrl().toString()); }
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, String u) { return serve(u); }
      @Override public void onPageFinished(WebView v, String u) { if (expectedUrl != null && expectedUrl.equals(u)) settle(loadGen, 0, -1); }
      @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {}
    });
    addView(web, new FrameLayout.LayoutParams(-1, -1));
    return true;
  }

  void setBook(EpubBook b, int chapter, int permille, int font) {
    book = b; this.chapter = chapter; this.font = ReaderPosition.clampFont(font); pendingPermille = permille;
    if (web != null) web.getSettings().setTextZoom(this.font);
    if (cssW > 0) loadChapter();
  }

  int font() { return font; }
  int chapter() { return chapter; }
  int page() { return page; }
  int pages() { return pages; }

  @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
    super.onSizeChanged(w, h, ow, oh);
    if (w <= 0 || h <= 0 || web == null) return;
    float d = getResources().getDisplayMetrics().density;
    int nw = (int) (w / d), nh = (int) (h / d);
    if (nw == cssW && nh == cssH) return;
    if (cssW > 0 && pages > 0) pendingPermille = pages <= 1 ? 0 : Math.min(999, page * 1000 / pages);
    cssW = nw; cssH = nh; step = Math.round(nw * d);
    if (book != null) loadChapter();
  }

  private void loadChapter() {
    if (destroyed || book == null || web == null) return;
    chapter = ReaderPosition.clamp(chapter, 0, book.spine.size() - 1);
    loadGen++;
    expectedUrl = BASE + book.spine.get(chapter);
    web.loadUrl(expectedUrl);
  }

  /** Waits for the column layout to stop growing, then positions the page. */
  private void settle(final int gen, final int tries, final int lastRange) {
    if (destroyed || gen != loadGen || web == null) return;
    int r = web.range();
    if ((r != lastRange || r <= 0) && tries < 25) {
      final int rr = r;
      ui.postDelayed(new Runnable() { public void run() { settle(gen, tries + 1, rr); }}, 40);
      return;
    }
    pages = step > 0 ? Math.max(1, (r + step / 2) / step) : 1;
    page = pendingLast ? pages - 1 : ReaderPosition.pageFromPermille(pendingPermille, pages);
    pendingLast = false; pendingPermille = 0;
    show();
  }

  private void show() { web.scrollTo(page * step, 0); if (listener != null) listener.onPosition(chapter, page, pages); }

  boolean next() {
    if (book == null) return false;
    if (page < pages - 1) { page++; show(); return true; }
    if (chapter < book.spine.size() - 1) { chapter++; pendingPermille = 0; loadChapter(); return true; }
    return false;
  }
  boolean prev() {
    if (book == null) return false;
    if (page > 0) { page--; show(); return true; }
    if (chapter > 0) { chapter--; pendingLast = true; loadChapter(); return true; }
    return false;
  }
  void changeFont(int delta) {
    int nf = ReaderPosition.clampFont(font + delta);
    if (nf == font || web == null) return;
    pendingPermille = pages <= 1 ? 0 : page * 1000 / pages;
    font = nf; web.getSettings().setTextZoom(font); loadChapter();
  }

  void destroy() {
    destroyed = true; ui.removeCallbacksAndMessages(null);
    if (web != null) { removeView(web); web.stopLoading(); web.destroy(); web = null; }
  }

  private static WebResourceResponse block() {
    Map<String, String> h = new HashMap<String, String>(); h.put("Content-Security-Policy", CSP);
    return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", h, new ByteArrayInputStream(new byte[0]));
  }

  /** Serves one book entry or blocks. Never falls through to the network. */
  WebResourceResponse serve(String url) {
    try {
      EpubBook b = book;
      if (b == null || url == null || !url.startsWith(BASE)) return block();
      String raw = url.substring(BASE.length());
      String path = EpubBook.resolve("", raw);
      if (path == null || !b.has(path)) return block();
      String mt = b.types.get(path);
      if (mt == null) return block();
      Map<String, String> h = new HashMap<String, String>(); h.put("Content-Security-Policy", CSP); h.put("X-Content-Type-Options", "nosniff");
      if (EpubBook.isHtml(mt)) {
        byte[] d = b.read(path, EpubBook.MAX_CHAPTER);
        return new WebResourceResponse("text/html", "utf-8", 200, "OK", h, new ByteArrayInputStream(inject(d, cssW, cssH)));
      }
      if (mt.startsWith("image/") || mt.equals("text/css") || mt.startsWith("font/") || mt.contains("font") || mt.equals("application/vnd.ms-opentype")) {
        byte[] d = b.read(path, EpubBook.MAX_RESOURCE);
        return new WebResourceResponse(mt, mt.equals("text/css") ? "utf-8" : null, 200, "OK", h, new ByteArrayInputStream(d));
      }
      return block();
    } catch (IOException e) {
      return block();
    } catch (RuntimeException e) { return block(); }
  }

  static String css(int w, int h) {
    int p = PAD_DP, colW = Math.max(60, w - 2 * p), bodyH = Math.max(60, h - 2 * p);
    return "<style>html{margin:0!important;padding:0!important;background:#f4f0e6!important;}"
      + "body{margin:0!important;padding:" + p + "px!important;height:" + bodyH + "px!important;width:auto!important;"
      + "-webkit-column-width:" + colW + "px!important;column-width:" + colW + "px!important;"
      + "-webkit-column-gap:" + (2 * p) + "px!important;column-gap:" + (2 * p) + "px!important;"
      + "-webkit-column-fill:auto!important;column-fill:auto!important;color:#1a1a1a!important;background:#f4f0e6!important;"
      + "line-height:1.45!important;overflow:visible!important;box-sizing:content-box!important;}"
      + "img,svg,video{max-width:" + colW + "px!important;max-height:" + bodyH + "px!important;height:auto;}"
      + "pre{white-space:pre-wrap!important;}</style>";
  }

  /** Inserts our stylesheet last in head (or at the front). Content is never rewritten otherwise. */
  static byte[] inject(byte[] html, int w, int h) {
    try {
      String s = new String(html, "UTF-8");
      String st = css(w, h);
      int i = s.toLowerCase(java.util.Locale.US).indexOf("</head>");
      s = i >= 0 ? s.substring(0, i) + st + s.substring(i) : st + s;
      return s.getBytes("UTF-8");
    } catch (Exception e) { return html; }
  }
}
