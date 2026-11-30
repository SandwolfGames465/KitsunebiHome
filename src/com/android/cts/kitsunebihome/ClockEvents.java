package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.ContentObserver;
import android.os.*;

/** Event registrations belong to a resumed visible clock owner, never the application. */
final class ClockEvents {
  final Context c; final Runnable changed; BroadcastReceiver system,prefs; ContentObserver setting;
  ClockEvents(Context c,Runnable changed){this.c=c;this.changed=changed;}
  void start(){
    if(system!=null)return;
    system=new BroadcastReceiver(){public void onReceive(Context c,Intent i){changed.run();}};
    IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_TIME_CHANGED);f.addAction(Intent.ACTION_TIMEZONE_CHANGED);f.addAction(Intent.ACTION_LOCALE_CHANGED);f.addAction(Intent.ACTION_TIME_TICK);
    if(Build.VERSION.SDK_INT>=33)c.registerReceiver(system,f,Context.RECEIVER_NOT_EXPORTED);else c.registerReceiver(system,f);
    prefs=LauncherSync.register(c,changed);
    setting=new ContentObserver(new Handler(Looper.getMainLooper())){@Override public void onChange(boolean self){changed.run();}};
    c.getContentResolver().registerContentObserver(android.provider.Settings.System.getUriFor(android.provider.Settings.System.TIME_12_24),false,setting);
  }
  void stop(){
    if(system!=null){try{c.unregisterReceiver(system);}catch(RuntimeException ignored){}system=null;}
    if(prefs!=null){try{c.unregisterReceiver(prefs);}catch(RuntimeException ignored){}prefs=null;}
    if(setting!=null){c.getContentResolver().unregisterContentObserver(setting);setting=null;}
  }
}
