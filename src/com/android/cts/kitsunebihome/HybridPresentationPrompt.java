package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;

/** Only verified hybrids ask for presentation. No defaults or saved layout are rewritten. */
final class HybridPresentationPrompt {
  private final Activity owner;
  private OsdDialog dialog;
  HybridPresentationPrompt(Activity owner) { this.owner = owner; }
  static boolean needsAnswer(DeviceFormFactor.Kind kind, String saved) {
    return kind == DeviceFormFactor.Kind.HYBRID && !"tv".equals(saved) && !"tablet".equals(saved);
  }
  void maybeShow() { maybeShow(DeviceClassification.kind(owner)); }
  void maybeShow(DeviceFormFactor.Kind kind) {
    if (dialog != null || owner.isFinishing() || owner.isDestroyed()) return;
    String saved = owner.getSharedPreferences("k", 0).getString(DevicePresentation.KEY, null);
    if (!needsAnswer(kind, saved)) return;
    dialog = choose(owner, new DialogInterface.OnDismissListener() {
      public void onDismiss(DialogInterface d) { dialog = null; }
    });
  }
  void close() { if (dialog != null) { dialog.dismiss(); dialog = null; } }
  static OsdDialog choose(final Context c, DialogInterface.OnDismissListener dismissed) {
    return new OsdDialog.Builder(c).setTitle("TV or tablet?")
        .setMessage("This device supports both. Choose how KitsunebiHome should display. You can change this in Tab Management.")
        .setItems(new String[] {"TV", "Tablet"}, new DialogInterface.OnClickListener() {
          public void onClick(DialogInterface d, int which) {
            c.getSharedPreferences("k", 0).edit()
                .putString(DevicePresentation.KEY, which == 0 ? "tv" : "tablet").apply();
            LauncherSync.changed(c);
          }
        }).setOnDismissListener(dismissed).setNegativeButton("Back", null).show();
  }
}
