package com.android.cts.kitsunebihome;
import android.content.*;
import android.os.Build;
/** Private immutable alarm endpoint. Only a current persisted token can start a countdown. */
public final class RebootAlarmReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c,Intent i){
    if(i==null||!RebootSchedule.consume(c,i,System.currentTimeMillis()))return;
    try {
      Intent s=new Intent(c,RebootCountdownService.class).putExtra("occurrence",i.getStringExtra("token"));
      if(Build.VERSION.SDK_INT>=26)c.startForegroundService(s);else c.startService(s);
    }catch(RuntimeException denied){RebootSchedule.status="Countdown unavailable; occurrence skipped";}
  }
}
