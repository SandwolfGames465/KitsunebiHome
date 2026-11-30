package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.util.*;

/** Durable one-shot local-calendar policy. Never catch up missed reboots. */
final class RebootSchedule {
  static final String FIRE="com.android.cts.kitsunebihome.AUTO_REBOOT";
  static final String ENABLED="rebootEnabled", HOUR="rebootHour", MINUTE="rebootMinute", DAYS="rebootDays";
  static final String TOKEN="rebootToken", AT="rebootAt", CONSUMED="rebootConsumed", BACKEND="rebootBackend";
  static final String REVISION="rebootRevision", CLAIM="rebootClaim", CLAIM_AT="rebootClaimAt";
  static String status="Off";
  static android.content.SharedPreferences prefs(Context c){return SoftmodSettings.prefs(c);}
  static String date(long time,TimeZone zone) {
    java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.US);f.setTimeZone(zone);return f.format(new Date(time));
  }
  /** Monday bit0 through Sunday bit6. Gaps skipped; GregorianCalendar selects later overlap. */
  static long next(long now,TimeZone zone,int hour,int minute,int days,String consumed) {
    if(hour<0||hour>23||minute<0||minute>59||(days&127)==0)return 0;
    GregorianCalendar day=new GregorianCalendar(zone,Locale.US);day.setTimeInMillis(now);
    day.set(Calendar.HOUR_OF_DAY,12);day.set(Calendar.MINUTE,0);day.set(Calendar.SECOND,0);day.set(Calendar.MILLISECOND,0);
    for(int i=0;i<15;i++,day.add(Calendar.DATE,1)) {
      int bit=(day.get(Calendar.DAY_OF_WEEK)+5)%7;if((days&(1<<bit))==0)continue;
      GregorianCalendar t=new GregorianCalendar(zone,Locale.US);t.clear();t.setLenient(false);
      t.set(day.get(Calendar.YEAR),day.get(Calendar.MONTH),day.get(Calendar.DATE),hour,minute,0);
      try {long at=t.getTimeInMillis();if(at>now&&!date(at,zone).equals(consumed))return at;}
      catch(IllegalArgumentException gap){/* There is no such local minute on this date. */}
    }
    return 0;
  }
  static AlarmManager alarms(Context c){return (AlarmManager)c.getSystemService(Context.ALARM_SERVICE);}
  static boolean exact(Context c){try{return Build.VERSION.SDK_INT<31||alarms(c).canScheduleExactAlarms();}catch(RuntimeException e){return false;}}
  static PendingIntent pending(Context c,String token,long at) {
    Intent i=new Intent(c,RebootAlarmReceiver.class).setAction(FIRE).putExtra("token",token).putExtra("at",at);
    return PendingIntent.getBroadcast(c,7417,i,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
  }
  static synchronized void rearm(Context c,long now) {
    android.content.SharedPreferences p=prefs(c);AlarmManager a=alarms(c);
    if(a!=null)a.cancel(pending(c,"",0));
    String token=UUID.randomUUID().toString();
    if(!p.edit().putString(TOKEN,token).putLong(AT,0).commit()){status="Could not save alarm";return;}
    if(!p.getBoolean(ENABLED,false)){status="Off";return;}
    if(!exact(c)){status="Exact alarm access required";return;}
    long at=next(now,TimeZone.getDefault(),p.getInt(HOUR,3),p.getInt(MINUTE,0),p.getInt(DAYS,127),p.getString(CONSUMED,""));
    if(at==0){status="Choose at least one day";return;}
    if(!p.edit().putLong(AT,at).commit()){status="Could not save alarm";return;}
    try {
      if(Build.VERSION.SDK_INT>=23)a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending(c,token,at));
      else a.setExact(AlarmManager.RTC_WAKEUP,at,pending(c,token,at));
      status="Scheduled";
    }catch(RuntimeException denied){p.edit().putLong(AT,0).commit();status="Exact alarm unavailable";}
  }
  /** Consume before starting service; duplicates/restarts cannot resurrect this occurrence. */
  static synchronized boolean consume(Context c,Intent i,long now) {
    android.content.SharedPreferences p=prefs(c);long at=p.getLong(AT,0);
    if(!FIRE.equals(i.getAction())||!p.getBoolean(ENABLED,false)||at<=0||at!=i.getLongExtra("at",0)
        ||!p.getString(TOKEN,"").equals(i.getStringExtra("token")))return false;
    String day=date(at,TimeZone.getDefault());
    boolean valid=now>=at&&now-at<=90000&&exact(c)&&!day.equals(p.getString(CONSUMED,""));
    if(!p.edit().putLong(AT,0).putString(CONSUMED,day).putString(CLAIM,valid?i.getStringExtra("token"):"").putLong(CLAIM_AT,valid?now:0).commit())return false;
    rearm(c,Math.max(now,at));return valid;
  }
  /** A service gets a single fresh claim, never a persisted countdown to resume after death. */
  static synchronized boolean claim(Context c,String token,long now){
    android.content.SharedPreferences p=prefs(c);long at=p.getLong(CLAIM_AT,0);
    boolean ok=token!=null&&!token.isEmpty()&&token.equals(p.getString(CLAIM,""))&&at>0&&now>=at&&now-at<10000;
    return p.edit().putString(CLAIM,"").putLong(CLAIM_AT,0).commit()&&ok;
  }
  static void changed(Context c){prefs(c).edit().putString(REVISION,UUID.randomUUID().toString()).putString(CLAIM,"").putLong(CLAIM_AT,0).commit();c.stopService(new Intent(c,RebootCountdownService.class));rearm(c,System.currentTimeMillis());}
}
