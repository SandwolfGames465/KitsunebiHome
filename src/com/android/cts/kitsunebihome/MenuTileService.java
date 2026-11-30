package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.view.Window;
import android.view.WindowManager;

/** API 24+ only. Kept out of every component loaded by older platforms. */
public class MenuTileService extends TileService {
  private final Handler handler = new Handler(Looper.getMainLooper());
  private Dialog bridge;
  private boolean destroyed;

  @Override public void onStartListening() {
    super.onStartListening();
    Tile tile = getQsTile();
    if (tile == null) return;
    tile.setLabel(getString(R.string.menu_tile_label));
    tile.setContentDescription(getString(R.string.menu_tile_label));
    tile.setIcon(Icon.createWithResource(this, R.drawable.ic_launcher_foreground));
    // This is an action, not a persistent on/off setting.
    tile.setState(Tile.STATE_INACTIVE);
    tile.updateTile();
  }

  @Override public void onClick() {
    super.onClick();
    if (destroyed || bridge != null) return;
    if (deviceLocked()) requestUnlock(new Runnable() {
      @Override public void run() { if (!destroyed) openMenu(); }
    });
    else openMenu();
  }

  private void openMenu() {
    if (destroyed || bridge != null || deviceLocked()) return;
    if (!overlayAvailable()) {
      try { launchOverlayGrant(); }
      catch (RuntimeException e) { OsdWindow.fail(this, "tile: overlay grant screen unavailable"); }
      return;
    }
    final Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    Window window = dialog.getWindow();
    if (window == null) { OsdWindow.fail(this, "tile: no dialog window"); return; }
    window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    window.setDimAmount(0);
    window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
      | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    window.setLayout(1, 1);
    dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
      @Override public void onShow(android.content.DialogInterface ignored) {
        // showDialog is the public collapse request. Posting ensures it returned
        // before the existing overlay opens, NOT that the shade animation ended.
        handler.post(new Runnable() { @Override public void run() {
          if (bridge != dialog) return;
          try {
            if (!destroyed && !deviceLocked()) {
              if (overlayAvailable()) openOverlay();
              else OsdWindow.fail(MenuTileService.this, "tile: overlay host disappeared");
            }
          } finally { closeBridge(); }
        }});
      }
    });
    bridge = dialog;
    try { collapseWithDialog(dialog); }
    catch (RuntimeException e) {
      closeBridge();
      OsdWindow.fail(this, "tile: Quick Settings dialog unavailable");
    }
  }

  // Small seams let runtime tests substitute the SystemUI binder, not the menu.
  boolean deviceLocked() { return isLocked(); }
  void requestUnlock(Runnable ready) { unlockAndRun(ready); }
  boolean overlayAvailable() { return OsdWindow.available(this); }
  void openOverlay() { OsdWindow.open(this); }
  void collapseWithDialog(Dialog dialog) { showDialog(dialog); }

  static Intent overlayGrantIntent(String packageName) {
    return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
      Uri.parse("package:" + packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
  }

  @SuppressWarnings("deprecation")
  void launchOverlayGrant() {
    Intent intent = overlayGrantIntent(getPackageName());
    // The only Activity exception is the explicit system overlay grant screen.
    if (Build.VERSION.SDK_INT >= 34) {
      startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    } else startActivityAndCollapse(intent);
  }

  private void closeBridge() {
    Dialog old = bridge; bridge = null;
    if (old != null) try { old.dismiss(); } catch (RuntimeException ignored) {}
  }

  @Override public void onDestroy() {
    destroyed = true;
    handler.removeCallbacksAndMessages(null);
    closeBridge();
    // The actual OSD belongs to the application/accessibility host, not this
    // short-lived TileService. Do not dismiss it when SystemUI unbinds us.
    super.onDestroy();
  }
}
