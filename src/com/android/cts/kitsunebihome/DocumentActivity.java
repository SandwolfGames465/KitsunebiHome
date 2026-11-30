package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;

/** Full-screen PDF / EPUB reader. Not exported. Opens only content:// grants or shared-storage files. */
public class DocumentActivity extends Activity {
  static final String EXTRA_URI = "doc_uri", EXTRA_TITLE = "doc_title";

  private final Handler ui = new Handler(Looper.getMainLooper());
  private SharedPreferences sp;
  private String uriStr, title;
  private PdfPageView pdf; private EpubPager epub; private EpubBook book;
  private volatile File temp; private volatile boolean dead, destroyed;
  private TextView status, message;
  private LinearLayout bar;
  private boolean controls;
  private int pdfPage, pdfCount;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    sp = getSharedPreferences("k", 0);
    uriStr = getIntent().getStringExtra(EXTRA_URI); title = getIntent().getStringExtra(EXTRA_TITLE);
    final FrameLayout root = new FrameLayout(this); root.setBackgroundColor(0xff101010);
    setContentView(root);
    message = new TextView(this); message.setTextColor(0xffffffff); message.setTextSize(18); message.setGravity(Gravity.CENTER); message.setPadding(dp(24), dp(24), dp(24), dp(24));
    status = label(""); status.setGravity(Gravity.CENTER);
    bar = new LinearLayout(this); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER); bar.setBackgroundColor(0xcc000000); bar.setPadding(dp(4), dp(4), dp(4), dp(4));
    Uri u = uriStr == null ? null : Uri.parse(uriStr);
    if (u == null || !DocumentSource.allowed(u)) { fatal("This document cannot be opened."); root.addView(message, new FrameLayout.LayoutParams(-1, -1)); return; }
    root.addView(message, new FrameLayout.LayoutParams(-1, -1)); message.setText("Opening " + (title == null ? "document" : title) + "...");
    root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    final Uri src = u;
    new Thread(new Runnable() { public void run() { load(root, src); }}).start();
  }

  private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

  private TextView label(String t) { TextView v = new TextView(this); v.setText(t); v.setTextColor(0xffffffff); v.setTextSize(15); v.setTypeface(Typeface.DEFAULT_BOLD); v.setPadding(dp(12), dp(8), dp(12), dp(8)); return v; }

  private TextView button(String t, final Runnable r) {
    TextView v = label(t); v.setMinWidth(dp(48)); v.setGravity(Gravity.CENTER); v.setClickable(true);
    v.setBackground(frame(false)); v.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View x, boolean f) { x.setBackground(frame(f)); }});
    v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { r.run(); }});
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = dp(3); lp.rightMargin = dp(3); bar.addView(v, lp);
    return v;
  }
  private GradientDrawable frame(boolean focus) { GradientDrawable g = new GradientDrawable(); g.setColor(0xaa000000); g.setStroke(dp(focus ? 3 : 1), focus ? OsdDialog.ORANGE : 0x66ffffff); g.setCornerRadius(dp(6)); return g; }

  private void fatal(final String m) { dead = true; if (destroyed) return; ui.post(new Runnable() { public void run() { message.setVisibility(View.VISIBLE); message.setText(m + "\n\nPress Back to return."); }}); }

  private void load(final FrameLayout root, final Uri u) {
    try {
      byte[] head = DocumentSource.head(this, u);
      if (DocumentSource.isPdf(head)) loadPdf(root, u);
      else if (DocumentSource.isZip(head)) loadEpub(root, u);
      else fatal("Unsupported document. Only PDF and EPUB can be opened.");
    } catch (final java.io.IOException e) { fatal(e.getMessage() == null ? "Could not read this file." : e.getMessage());
    } catch (RuntimeException e) { fatal("Could not open this document.");
    } catch (LinkageError e) { fatal("Could not open this document.");
    } finally { if (destroyed) cleanTemp(); }
  }

  private void loadPdf(final FrameLayout root, Uri u) throws java.io.IOException {
    File[] t = new File[1];
    final ParcelFileDescriptor fd = DocumentSource.pdfFd(this, u, t); temp = t[0];
    if (destroyed) { try { fd.close(); } catch (Exception ignore) {} cleanTemp(); return; }
    ui.post(new Runnable() { public void run() {
      if (destroyed || dead || isFinishing()) { try { fd.close(); } catch (Exception ignore) {} return; }
      pdf = new PdfPageView(DocumentActivity.this);
      pdf.setListener(new PdfPageView.Listener() {
        public void onPage(int p, int c) { pdfPage = p; pdfCount = c; status.setText((p + 1) + " / " + c); ReaderPosition.savePdf(sp, uriStr, p); }
        public void onError(String m) { fatal(m); }
      });
      root.addView(pdf, 0, new FrameLayout.LayoutParams(-1, -1)); message.setVisibility(View.GONE);
      buildPdfBar();
      pdf.open(fd, savedPdfPage());
    }});
  }
  private int savedPdfPage() { String s = sp.getString(ReaderPosition.key(uriStr), null); try { return s != null && s.startsWith("p:") ? Integer.parseInt(s.substring(2)) : 0; } catch (NumberFormatException e) { return 0; } }

  private void buildPdfBar() {
    button("<", new Runnable() { public void run() { pdf.prev(); }});
    bar.addView(status);
    button(">", new Runnable() { public void run() { pdf.next(); }});
    button("-", new Runnable() { public void run() { pdf.zoomOut(); }});
    button("+", new Runnable() { public void run() { pdf.zoomIn(); }});
    button("Fit", new Runnable() { public void run() { pdf.fit(); }});
  }

  private void loadEpub(final FrameLayout root, Uri u) throws java.io.IOException {
    File f;
    if (u.getScheme().equals("file")) f = new File(u.getPath()); else { f = DocumentSource.copy(this, u, DocumentSource.cacheDir(this), ".epub"); temp = f; }
    if (destroyed) { cleanTemp(); return; }
    final EpubBook bk = EpubBook.open(f);
    if (destroyed) { bk.close(); cleanTemp(); return; }
    ui.post(new Runnable() { public void run() {
      if (destroyed || dead || isFinishing()) { bk.close(); cleanTemp(); return; }
      book = bk;
      epub = new EpubPager(DocumentActivity.this);
      boolean ok = epub.init(new EpubPager.Listener() {
        public void onPosition(int c, int p, int n) { status.setText("Ch " + (c + 1) + "/" + book.spine.size() + "  p " + (p + 1) + "/" + n); ReaderPosition.saveEpub(sp, uriStr, c, p, n, epub.font()); }
        public void onError(String m) { fatal(m); }
      });
      if (!ok) { fatal("EPUB reading needs Android System WebView, which is not available on this device."); return; }
      root.addView(epub, 0, new FrameLayout.LayoutParams(-1, -1)); message.setVisibility(View.GONE);
      FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) epub.getLayoutParams(); lp.bottomMargin = dp(48);
      button("<", new Runnable() { public void run() { epub.prev(); }});
      bar.addView(status);
      button(">", new Runnable() { public void run() { epub.next(); }});
      button("A-", new Runnable() { public void run() { epub.changeFont(-ReaderPosition.FONT_STEP); }});
      button("A+", new Runnable() { public void run() { epub.changeFont(ReaderPosition.FONT_STEP); }});
      int[] pos = ReaderPosition.loadEpub(sp, uriStr, book.spine.size());
      epub.setBook(book, pos[0], pos[1], pos[2]);
    }});
  }

  private void enterControls(boolean on) {
    controls = on;
    for (int i = 0; i < bar.getChildCount(); i++) { View v = bar.getChildAt(i); if (v != status) { v.setFocusable(on); v.setFocusableInTouchMode(false); } }
    if (on) for (int i = 0; i < bar.getChildCount(); i++) if (bar.getChildAt(i) != status) { bar.getChildAt(i).requestFocus(); break; }
  }

  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    int k = e.getKeyCode();
    if (e.getAction() != KeyEvent.ACTION_DOWN) return controls ? super.dispatchKeyEvent(e) : (isPageKey(k) || isMenuKey(k) || k == KeyEvent.KEYCODE_BACK ? true : super.dispatchKeyEvent(e));
    if (k == KeyEvent.KEYCODE_BACK) { if (controls) { enterControls(false); return true; } finish(); return true; }
    if (controls) return super.dispatchKeyEvent(e);
    if (isMenuKey(k)) { if (pdf != null || epub != null) enterControls(true); return true; }
    if (pdf != null) return pdfKey(k) || super.dispatchKeyEvent(e);
    if (epub != null) return epubKey(k) || super.dispatchKeyEvent(e);
    return super.dispatchKeyEvent(e);
  }
  private boolean isMenuKey(int k) { return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_NUMPAD_ENTER; }
  private boolean isPageKey(int k) { return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_PAGE_UP || k == KeyEvent.KEYCODE_PAGE_DOWN || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_MEDIA_REWIND || k == KeyEvent.KEYCODE_SPACE; }

  /** Remote mapping for PDF: Left/Right turn pages (pan first when zoomed in), Up/Down pan when zoomed, else turn. */
  private boolean pdfKey(int k) {
    switch (k) {
      case KeyEvent.KEYCODE_DPAD_RIGHT: if (pdf.isZoomed() && pdf.canPanX(-1)) pdf.panStep(1, 0); else pdf.next(); return true;
      case KeyEvent.KEYCODE_DPAD_LEFT: if (pdf.isZoomed() && pdf.canPanX(1)) pdf.panStep(-1, 0); else pdf.prev(); return true;
      case KeyEvent.KEYCODE_DPAD_DOWN: if (pdf.isZoomed()) { if (pdf.canPanY(-1)) pdf.panStep(0, 1); else pdf.next(); } else pdf.next(); return true;
      case KeyEvent.KEYCODE_DPAD_UP: if (pdf.isZoomed()) { if (pdf.canPanY(1)) pdf.panStep(0, -1); else pdf.prev(); } else pdf.prev(); return true;
      case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_MEDIA_NEXT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: case KeyEvent.KEYCODE_SPACE: pdf.next(); return true;
      case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: case KeyEvent.KEYCODE_MEDIA_REWIND: pdf.prev(); return true;
      case KeyEvent.KEYCODE_PLUS: case KeyEvent.KEYCODE_EQUALS: case KeyEvent.KEYCODE_ZOOM_IN: pdf.zoomIn(); return true;
      case KeyEvent.KEYCODE_MINUS: case KeyEvent.KEYCODE_ZOOM_OUT: pdf.zoomOut(); return true;
    }
    return false;
  }
  private boolean epubKey(int k) {
    switch (k) {
      case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_MEDIA_NEXT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: case KeyEvent.KEYCODE_SPACE: epub.next(); return true;
      case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: case KeyEvent.KEYCODE_MEDIA_REWIND: epub.prev(); return true;
      case KeyEvent.KEYCODE_PLUS: case KeyEvent.KEYCODE_EQUALS: case KeyEvent.KEYCODE_ZOOM_IN: epub.changeFont(ReaderPosition.FONT_STEP); return true;
      case KeyEvent.KEYCODE_MINUS: case KeyEvent.KEYCODE_ZOOM_OUT: epub.changeFont(-ReaderPosition.FONT_STEP); return true;
    }
    return false;
  }

  @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); }  // views re-measure; positions are kept by each view

  private synchronized void cleanTemp() { File t = temp; if (t != null) { t.delete(); temp = null; } }

  @Override protected void onDestroy() {
    destroyed = true; dead = true;
    if (pdf != null) pdf.close();
    if (epub != null) epub.destroy();
    if (book != null) book.close();
    cleanTemp();
    super.onDestroy();
  }
}
