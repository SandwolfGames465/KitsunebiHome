package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.Toast;

final class LivePlaybackSettings {
  static int cache(Context c) {
    return LiveBufferPolicy.valid(c.getSharedPreferences("k",0).getInt("liveCacheMs",LiveBufferPolicy.DEFAULT));
  }
  static void show(final Activity a) {
    int selected = 0, value = cache(a);
    final String[] labels = {"1000 ms", "3000 ms (default)", "5000 ms", "10000 ms"};
    for (int i=0;i<LiveBufferPolicy.CHOICES.length;i++) if (LiveBufferPolicy.CHOICES[i] == value) selected=i;
    new AlertDialog.Builder(a).setTitle("Live TV network buffer")
      .setSingleChoiceItems(labels,selected,new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface dialog,int which) {
          int ms = LiveBufferPolicy.CHOICES[which];
          a.getSharedPreferences("k",0).edit().putInt("liveCacheMs",ms).apply();
          PlayerActivity p = PlayerActivity.current;
          if (p != null && p.live && !p.destroyed) p.changeLiveCache(ms);
          dialog.dismiss();
          Toast.makeText(a,"Live buffer " + ms + " ms. Each stall adds a few seconds for that channel, up to 30 s, and is remembered.",Toast.LENGTH_LONG).show();
        }
      }).setNegativeButton("Cancel",null).show();
  }
}
