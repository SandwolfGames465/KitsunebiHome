package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Video (/Movies/), Music and Audiobooks lists backed by MediaStore, played by PlayerActivity (libVLC). */
class MediaPage {
  static View build(final MainActivity a, final String kind) {
    ScrollView sc = new ScrollView(a); LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8)); sc.addView(l);
    String perm = Build.VERSION.SDK_INT >= 33 ? (kind.equals("video") ? "android.permission.READ_MEDIA_VIDEO" : "android.permission.READ_MEDIA_AUDIO") : "android.permission.READ_EXTERNAL_STORAGE";
    if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
      a.requestPermissions(new String[]{perm}, 8);
      TextView t = new TextView(a); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); t.setText("Allow media access to list files, then reopen this tab."); l.addView(t); return sc;
    }
    Uri base = kind.equals("video") ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
    String like = kind.equals("video") ? "%/Movies/%" : kind.equals("audiobooks") ? "%/Audiobooks/%" : "%/Music/%";
    final List<String> uris = new ArrayList<String>(), titles = new ArrayList<String>();
    Cursor c = null;
    try {
      c = a.getContentResolver().query(base, new String[]{"_id", "title"}, "_data LIKE ?", new String[]{like}, "title COLLATE NOCASE ASC");
      while (c != null && c.moveToNext()) { uris.add(ContentUris.withAppendedId(base, c.getLong(0)).toString()); titles.add(c.getString(1)); }
    } catch (Throwable e) { TextView t = new TextView(a); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000); t.setTextColor(0xffffffff); t.setText("Could not read media: " + e); l.addView(t); }
    finally { if (c != null) c.close(); }
    if (kind.equals("music") && uris.isEmpty()) {
      // fall back to all audio not in Audiobooks
    }
    if (uris.isEmpty()) { TextView t = new TextView(a); t.setText(kind.equals("video") ? "No videos found under /Movies/." : kind.equals("audiobooks") ? "No audio found under /Audiobooks/." : "No audio found under /Music/."); t.setPadding(0, a.dp(16), 0, 0); l.addView(t); }
    for (int i = 0; i < uris.size(); i++) {
      final int ix = i; TextView t = new TextView(a); t.setText(titles.get(i)); t.setTextSize(a.land ? 20 : 16); t.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
      t.setFocusable(true); t.setClickable(true); t.setBackground(a.focusBg(0x88000000)); t.setTextColor(0xffffffff); t.setShadowLayer(4f, 0f, 1.5f, 0xcc000000);
      t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
        Intent in = new Intent(a, PlayerActivity.class); in.putExtra("uris", uris.toArray(new String[0])); in.putExtra("titles", titles.toArray(new String[0])); in.putExtra("index", ix); a.startActivity(in); }});
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = a.dp(4); l.addView(t, lp);
    }
    return sc;
  }
}
