package com.android.cts.kitsunebihome;
import android.content.*;
/** Legacy producers only queue an approval. Never launch an app/activity from a background broadcast. */
public final class ShortcutReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c,Intent i){
    if(i==null||!HomeShortcuts.INSTALL.equals(i.getAction()))return;
    if(HomeShortcuts.queueLegacy(c,i)==null)return;
    MainActivity a=MainActivity.foreground;
    if(a!=null)a.h.post(()->a.openPendingShortcut());
  }
}
