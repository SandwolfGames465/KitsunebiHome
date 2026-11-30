package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.io.*;

/** App-only wallpaper. Never changes the user's system wallpaper. */
final class LauncherWallpaper {
  static final int PICK = 907;
  final MainActivity a;
  FrameLayout layer;
  ImageView image;
  Bitmap displayed;
  boolean drawing;
  long version;
  LauncherWallpaper(MainActivity activity) { a = activity; }

  boolean needed() {
    if (a.sp.getBoolean("wallForce", false)) return true;
    WallpaperManager wm = WallpaperManager.getInstance(a);
    try { if (Build.VERSION.SDK_INT >= 23 && !wm.isWallpaperSupported()) return true; }
    catch (RuntimeException ignored) {}
    boolean live = a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER);
    Drawable d;
    try { d = wm.getDrawable(); }
    catch (RuntimeException e) { return !live; }
    if (d == null) return !live;
    Bitmap sample = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
    android.graphics.Rect old = new android.graphics.Rect(d.getBounds());
    try {
      // Render the entire drawable at a tiny size. Near black means each RGB channel <= 8.
      d.setBounds(0, 0, 32, 32); d.draw(new Canvas(sample));
      for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
        int p = sample.getPixel(x, y);
        if (Color.red(p) > 8 || Color.green(p) > 8 || Color.blue(p) > 8) return false;
      }
      return true;
    } catch (RuntimeException e) { return !live; }
    finally { d.setBounds(old); sample.recycle(); }
  }

  void attach(View ui) {
    layer = new FrameLayout(a);
    image = new ImageView(a); image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    image.setFocusable(false); image.setClickable(false);
    image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    layer.addView(image, new FrameLayout.LayoutParams(-1, -1));
    layer.addView(ui, new FrameLayout.LayoutParams(-1, -1));
    a.setContentView(layer);
    refresh(true);
  }

  void refresh(boolean force) {
    if (layer == null) return;
    boolean want = needed();
    long v = a.sp.getLong("wallVersion", 0);
    if (!force && want == drawing && v == version) return;
    drawing = want; version = v;
    if (want) {
      Bitmap next = decode(new File(a.getFilesDir(), "launcher-wallpaper"));
      if (next == null) {
        try (InputStream in = a.getAssets().open("launcher-default.png")) { next = BitmapFactory.decodeStream(in); }
        catch (IOException ignored) {}
      }
      image.setImageBitmap(next);
      Bitmap old = displayed; displayed = next;
      if (old != null && old != next) old.recycle();
      image.setVisibility(View.VISIBLE);
      layer.setBackgroundColor(0xff132e39);
      a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
    } else {
      image.setImageDrawable(null); image.setVisibility(View.GONE);
      if (displayed != null) { displayed.recycle(); displayed = null; }
      layer.setBackgroundColor(Color.TRANSPARENT);
      a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
    }
    AeroDockBackground.refreshOn(a);
  }

  static Bitmap decode(File f) {
    if (!f.isFile()) return null;
    try {
      BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
      BitmapFactory.decodeFile(f.getPath(), o);
      if (o.outWidth <= 0 || o.outHeight <= 0) return null;
      o.inSampleSize = 1;
      while (o.outWidth / o.inSampleSize > 2048 || o.outHeight / o.inSampleSize > 2048) o.inSampleSize *= 2;
      o.inJustDecodeBounds = false;
      return BitmapFactory.decodeFile(f.getPath(), o);
    } catch (RuntimeException | OutOfMemoryError e) { return null; }
  }

  void menu() {
    final boolean forced = a.sp.getBoolean("wallForce", false);
    LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(8));
    TextView note = new TextView(a);
    note.setText("Used only when system wallpaper is unavailable or entirely black, unless forced. This never changes your system wallpaper.");
    body.addView(note);
    Switch sw = new Switch(a); sw.setText("Force app wallpaper"); sw.setChecked(forced); sw.setPadding(0, a.dp(16), 0, a.dp(12)); body.addView(sw);
    sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
      public void onCheckedChanged(CompoundButton b, boolean checked) { a.sp.edit().putBoolean("wallForce", checked).apply(); refresh(false); }
    });
    final OsdDialog dialog = new OsdDialog.Builder(a).setTitle("Launcher wallpaper").setView(body).setNegativeButton("Done", null).create();
    Button pick = new Button(a); pick.setText("Pick an image...");
    pick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
      i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      try { a.startActivityForResult(i, PICK); dialog.dismiss(); }
      catch (ActivityNotFoundException e) { Toast.makeText(a, "No image picker is available on this device", Toast.LENGTH_LONG).show(); }
    }}); body.addView(pick);
    Button def = new Button(a); def.setText("Use bundled default");
    def.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      File f = new File(a.getFilesDir(), "launcher-wallpaper");
      if (f.exists() && !f.delete()) { Toast.makeText(a, "Could not reset wallpaper", Toast.LENGTH_LONG).show(); return; }
      a.sp.edit().putLong("wallVersion", System.nanoTime()).apply(); refresh(true);
    }}); body.addView(def);
    dialog.show();
  }

  void importImage(final Uri uri) {
    new Thread(new Runnable() { public void run() {
      File tmp = new File(a.getFilesDir(), "launcher-wallpaper.tmp");
      boolean ok = false;
      try {
        try (InputStream in = a.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
          if (in == null) throw new IOException("No image");
          byte[] buf = new byte[32768]; long total = 0; int n;
          while ((n = in.read(buf)) != -1) {
            total += n; if (total > 64L * 1024 * 1024) throw new IOException("Image too large");
            out.write(buf, 0, n);
          }
        }
        Bitmap check = decode(tmp); if (check == null) throw new IOException("Invalid image"); check.recycle();
        if (!tmp.renameTo(new File(a.getFilesDir(), "launcher-wallpaper"))) throw new IOException("Could not save image");
        ok = true;
      } catch (Exception ignored) {} finally { tmp.delete(); }
      final boolean saved = ok;
      a.runOnUiThread(new Runnable() { public void run() {
        if (saved) a.sp.edit().putLong("wallVersion", System.nanoTime()).apply();
        if (!a.isFinishing() && !a.isDestroyed()) {
          if (saved) refresh(true);
          Toast.makeText(a, saved ? "Launcher wallpaper saved" : "Could not load image (maximum 64 MB)", Toast.LENGTH_LONG).show();
        }
      }});
    }}, "wallpaper-import").start();
  }
}
