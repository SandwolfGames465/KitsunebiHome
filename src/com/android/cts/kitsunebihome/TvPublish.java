package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Build;
import java.util.*;

/** Publishes favorited Live TV stations as this app's own preview channel. API 26+ and only if a TV provider exists. */
public class TvPublish {
  public static boolean available(Context c) {
    return Build.VERSION.SDK_INT >= 26 && c.getPackageManager().resolveContentProvider("android.media.tv", 0) != null;
  }
  public static Intent deepLink(Context c, String chId) {
    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("kitsunebi://live/" + chId)); i.setComponent(new ComponentName(c, PlayerActivity.class)); return i;
  }

  /** Call off the UI thread. Returns the channel id if it was just created and needs the browsable request, else -1. */
  public static long publish(Context c) {
    if (!available(c)) return -1;
    SharedPreferences sp = c.getSharedPreferences("k", 0);
    if (!sp.getBoolean("publishPreview", true)) return -1;
    long created = -1;
    try {
      ContentResolver cr = c.getContentResolver();
      long chId = sp.getLong("previewChannelId", -1);
      if (chId >= 0) { // verify it still exists
        android.database.Cursor q = null; boolean ok = false;
        try { q = cr.query(TvContract.buildChannelUri(chId), new String[]{"_id"}, null, null, null); ok = q != null && q.moveToFirst(); } catch (Throwable t) {} finally { if (q != null) q.close(); }
        if (!ok) chId = -1;
      }
      if (chId < 0) {
        ContentValues v = new ContentValues();
        v.put("type", TvContract.Channels.TYPE_PREVIEW); v.put("display_name", "KitsunebiHome Live TV Favorites");
        v.put("app_link_intent_uri", new Intent(c, MainActivity.class).toUri(Intent.URI_INTENT_SCHEME));
        Uri u = cr.insert(TvContract.Channels.CONTENT_URI, v); if (u == null) return -1;
        chId = ContentUris.parseId(u); sp.edit().putLong("previewChannelId", chId).apply(); created = chId;
      }
      cr.delete(TvContract.PreviewPrograms.CONTENT_URI, "channel_id=?", new String[]{"" + chId});
      LiveData.loadCache(c);
      Set<String> favs = LiveData.favs(c); int n = 0;
      List<LiveData.Channel> snapshot; synchronized (LiveData.channels) { snapshot = new ArrayList<LiveData.Channel>(LiveData.channels); }
      for (LiveData.Channel ch : snapshot) {
        if (!favs.contains(ch.id) || n >= 20) continue;
        ContentValues v = new ContentValues();
        v.put("channel_id", chId); v.put("type", TvContract.PreviewPrograms.TYPE_CLIP); v.put("title", ch.name);
        v.put("short_description", LiveData.nowNextText(c,ch.id));
        if (ch.logo.length() > 0) v.put("poster_art_uri", ch.logo);
        v.put("poster_art_aspect_ratio", TvContract.PreviewPrograms.ASPECT_RATIO_16_9);
        v.put("intent_uri", deepLink(c, ch.id).toUri(Intent.URI_INTENT_SCHEME)); v.put("internal_provider_id", ch.id); v.put("weight", 100 - n);
        cr.insert(TvContract.PreviewPrograms.CONTENT_URI, v); n++;
      }
    } catch (Throwable t) { /* provider rejected or permission denied: leave silently */ }
    return created;
  }

  public static void requestBrowsable(Activity a, long chId) {
    try { Intent i = new Intent(TvContract.ACTION_REQUEST_CHANNEL_BROWSABLE); i.putExtra(TvContract.EXTRA_CHANNEL_ID, chId); a.startActivityForResult(i, 9); } catch (Throwable t) {}
  }
}
