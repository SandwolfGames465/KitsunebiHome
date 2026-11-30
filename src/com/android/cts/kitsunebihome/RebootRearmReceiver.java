package com.android.cts.kitsunebihome;
import android.content.*;
/** System-protected broadcasts only rearm future occurrences, never start a reboot/countdown. */
public final class RebootRearmReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c,Intent i){
    if(i==null)return;String a=i.getAction();
    if(Intent.ACTION_BOOT_COMPLETED.equals(a)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
      ||Intent.ACTION_TIME_CHANGED.equals(a)||Intent.ACTION_TIMEZONE_CHANGED.equals(a)
      ||"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(a))RebootSchedule.changed(c);
  }
}
