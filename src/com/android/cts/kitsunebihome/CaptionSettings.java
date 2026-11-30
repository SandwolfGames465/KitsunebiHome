package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import java.io.*;

/** Closed Captions On/Off. A tiny file read fresh on every call, so the main and :player processes always agree. Default Off. */
final class CaptionSettings {
  private CaptionSettings() {}
  private static final String FILE = "captions_on.txt";
  static boolean enabled(Context c) {
    try {
      FileInputStream in = new FileInputStream(new File(c.getFilesDir(), FILE));
      try { return in.read() == '1'; } finally { in.close(); }
    } catch (IOException e) { return false; } catch (SecurityException e) { return false; }
  }
  static void set(Context c, boolean on) {
    File dst = new File(c.getFilesDir(), FILE), tmp = new File(c.getFilesDir(), FILE + ".tmp");
    try {
      FileOutputStream o = new FileOutputStream(tmp);
      try { o.write(on ? '1' : '0'); o.getFD().sync(); } finally { o.close(); }
      if (!tmp.renameTo(dst)) tmp.delete();
    } catch (IOException e) { tmp.delete(); }
  }
  static CaptionController.Store store(final Context c) {
    return new CaptionController.Store() {
      public boolean get() { return enabled(c); }
      public void set(boolean on) { CaptionSettings.set(c, on); }
    };
  }
  static void show(final Activity a) {
    new AlertDialog.Builder(a).setTitle("Closed Captions (Live TV and Video)")
      .setSingleChoiceItems(new String[] {"Off (default)", "On"}, enabled(a) ? 1 : 0, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface d, int w) { set(a, w == 1); d.dismiss(); }
      }).setNegativeButton("Cancel", null).show();
  }
}
