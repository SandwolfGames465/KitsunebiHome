package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;

/** Compatibility entry point. Settings navigation uses RemoteButtonsMenu directly. */
public class RemoteButtonsActivity extends Activity {
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    RemoteButtonsMenu.show(this);
    finish();
  }
  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    LastInput.note(this,e); return super.dispatchKeyEvent(e);
  }
  @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
    LastInput.note(this,e); return super.dispatchGenericMotionEvent(e);
  }
  @Override public boolean dispatchTouchEvent(MotionEvent e) {
    LastInput.note(this,e); return super.dispatchTouchEvent(e);
  }
}
