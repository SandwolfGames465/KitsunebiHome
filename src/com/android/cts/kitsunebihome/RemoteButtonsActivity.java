package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;

/** Permission-free first-run learning page. Ordinary settings retain their existing OSD entry. */
public class RemoteButtonsActivity extends Activity {
  RemoteButtonsMenu learningPage;
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (getIntent().getBooleanExtra("first", false)) learningPage = RemoteButtonsMenu.page(this, b);
    else { RemoteButtonsMenu.show(this); finish(); }
  }
  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    if (learningPage != null) { if (learningPage.captureKey(e)) return true; }
    else LastInput.note(this,e);
    return super.dispatchKeyEvent(e);
  }
  @Override protected void onSaveInstanceState(Bundle out) {
    if (learningPage != null) learningPage.saveMini(out);
    super.onSaveInstanceState(out);
  }
  @Override protected void onDestroy() {
    if (learningPage != null) learningPage.closePage();
    super.onDestroy();
  }
  @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
    LastInput.note(this,e); return super.dispatchGenericMotionEvent(e);
  }
  @Override public boolean dispatchTouchEvent(MotionEvent e) {
    LastInput.note(this,e); return super.dispatchTouchEvent(e);
  }
}
