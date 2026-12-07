package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.Toast;

final class LivePlaybackSettings {
  static int cache(Context c) {
    return LiveBufferPolicy.valid(c.getSharedPreferences("k",0).getInt("liveCacheMs",LiveBufferPolicy.DEFAULT));
  }
  static LiveBufferPolicy policy(Context c, int learned) {
    android.content.SharedPreferences p = c.getSharedPreferences("k",0);
    return new LiveBufferPolicy(cache(c), learned, p.contains("liveCacheMs"));
  }
  static void show(final Context a) {
    int selected = 0, value = cache(a);
    final String[] labels = {"1000 ms", "3000 ms", "5000 ms", "7500 ms (default)", "10000 ms"};
    for (int i=0;i<LiveBufferPolicy.CHOICES.length;i++) if (LiveBufferPolicy.CHOICES[i] == value) selected=i;
    new OsdDialog.Builder(a).setTitle("Live TV network buffer")
      .setSingleChoiceItems(labels,selected,new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface dialog,int which) {
          int ms = LiveBufferPolicy.CHOICES[which];
          a.getSharedPreferences("k",0).edit().putInt("liveCacheMs",ms).apply();
          PlayerActivity p = PlayerActivity.current;
          if (p != null && p.live && !p.destroyed) p.changeLiveCache(ms);
          dialog.dismiss(); LauncherSync.changed(a);
          Toast.makeText(a,"Live buffer " + ms + " ms. Each stall adds a few seconds for that channel, up to 30 s, and is remembered.",Toast.LENGTH_LONG).show();
        }
      }).setNegativeButton("Cancel",null).show();
  }
}
