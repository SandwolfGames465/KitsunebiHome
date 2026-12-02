package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.view.*;
import android.widget.*;

/** One consumed occurrence, one bounded visible countdown. Never resume a dead process's timer. */
public final class RebootCountdownService extends Service {
  final Handler handler=new Handler(Looper.getMainLooper());
  volatile boolean running,ending,executing,canceling;
  volatile boolean backendMayDispatch;
  boolean checking;
  long lastSample;
  RebootScreenGuardAccess.Ticket screenTicket;
  volatile RebootScreenGuard.Result screenResult=RebootScreenGuard.unknown("Not sampled");
  int backend,seconds=-1;
  long deadline,wallBase,elapsedBase;
  String revision,zone;
  UpdateRebootBarrier barrier;
  String reservation;
  OsdDialog dialog;
  TextView label;
  PowerManager.WakeLock wake;
  BroadcastReceiver changes;
  interface Clock {long elapsed();long wall();}
  static Clock clock=new Clock(){public long elapsed(){return SystemClock.elapsedRealtime();}public long wall(){return System.currentTimeMillis();}};
  final RebootAccess.Guard guard=new RebootAccess.Guard(){
    public boolean live(){return valid();}
    public boolean beforeDispatch(){
      if(!valid())return false;
      RebootScreenGuard.Result fresh=RebootScreenGuardAccess.beforeDispatch(RebootCountdownService.this,backend);
      screenResult=fresh;
      synchronized(RebootCountdownService.this){
        if(!fresh.clear()||!valid())return false;
        // Atomic with finish(): a cancel cannot release while dispatch becomes possible.
        backendMayDispatch=true;return true;
      }
    }
  };
  @Override public IBinder onBind(Intent i){return null;}
  @Override public int onStartCommand(Intent i,int flags,int startId){
    if(running)return START_NOT_STICKY;
    if(i==null||!RebootSchedule.claim(this,i.getStringExtra("occurrence"),clock.wall())){stopSelf();return START_NOT_STICKY;}
    barrier=UpdateRebootBarrier.forContext(this);
    reservation=UpdaterRunner.reserveCountdown(this,barrier);
    if(reservation==null){ending=true;RebootSchedule.defer(this,clock.wall(),"Reboot deferred: update or recovery in progress");stopSelf();return START_NOT_STICKY;}
    running=true;
    revision=RebootSchedule.prefs(this).getString(RebootSchedule.REVISION,"");
    zone=java.util.TimeZone.getDefault().getID();
    backend=RebootSchedule.prefs(this).getInt(RebootSchedule.BACKEND,RebootAccess.NONE);
    try{
      NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
      if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("auto_reboot","Auto Reboot countdown",NotificationManager.IMPORTANCE_LOW));
      Notification.Builder n=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"auto_reboot"):new Notification.Builder(this);
      n.setSmallIcon(android.R.drawable.ic_lock_power_off).setContentTitle("Auto Reboot").setContentText("A cancelable countdown is opening").setOngoing(true);
      if(Build.VERSION.SDK_INT>=34)startForeground(7417,n.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
      else startForeground(7417,n.build());
      if(!baseValid()){finish("Countdown unavailable; occurrence skipped");return START_NOT_STICKY;}
      PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
      wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,getPackageName()+":auto-reboot");
      wake.setReferenceCounted(false);wake.acquire(75000);
      LauncherProbe.note(LauncherProbe.REBOOT_ACQUIRE);
      changes=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent in){finish("Occurrence canceled");}};
      IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_TIME_CHANGED);filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
      if(Build.VERSION.SDK_INT>=33)registerReceiver(changes,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changes,filter);
      if(!RebootSchedule.defer(this,clock.wall(),"Checking screen wake locks")){finish("Could not schedule safe retry");return START_NOT_STICKY;}
      // A previous root result can have expired while waiting for the alarm. Always probe afresh.
      if(backend==RebootAccess.ROOT)RebootAccess.probeRoot(new RebootAccess.Result(){public void done(boolean ok){if(!running||ending)return;if(ok)checkScreen(false);else finish("Root unavailable; occurrence skipped");}});
      else if(RebootAccess.ready(this,backend))checkScreen(false);
      else finish("Reboot backend unavailable; occurrence skipped");
    }catch(RuntimeException denied){finish("Countdown unavailable; occurrence skipped");}
    return START_NOT_STICKY;
  }
  boolean baseValid(){
    return running&&!ending&&!canceling&&barrier!=null&&barrier.ownsCountdown(reservation)&&RebootSchedule.prefs(this).getBoolean(RebootSchedule.ENABLED,false)
      &&revision.equals(RebootSchedule.prefs(this).getString(RebootSchedule.REVISION,""))
      &&zone.equals(java.util.TimeZone.getDefault().getID())&&RebootSchedule.exact(this)
      &&!GlobalOsd.locked(this)&&OsdWindow.available(this);
  }
  boolean valid(){
    if(!baseValid()||dialog==null||!dialog.isShowing()||dialog.shownType!=OsdWindow.type(this))return false;
    View decor=dialog.getWindow().getDecorView();
    if(!decor.isAttachedToWindow()||!decor.isShown())return false;
    if(backend==RebootAccess.ROOT?!RebootAccess.root:!RebootAccess.ready(this,backend))return false;
    return Math.abs((clock.wall()-wallBase)-(clock.elapsed()-elapsedBase))<2000;
  }
  void deferScreen(String reason){
    RebootSchedule.defer(this,clock.wall(),"Reboot deferred: "+reason);
    finish(RebootSchedule.status,true);
  }
  void checkScreen(final boolean atZero){
    if(checking||ending||canceling)return;
    if(!baseValid()){finish("Occurrence skipped");return;}
    checking=true;
    screenTicket=RebootScreenGuardAccess.check(this,backend,new RebootScreenGuardAccess.Result(){public void done(RebootScreenGuard.Result result){
      checking=false;screenTicket=null;
      if(!running||ending||canceling)return;
      screenResult=result;lastSample=clock.elapsed();
      if(!result.clear()){deferScreen(result.reason);return;}
      if(!baseValid()){finish("Occurrence skipped");return;}
      if(dialog==null)begin();else if(atZero)dispatch();else if(clock.elapsed()>=deadline)checkScreen(true);
    }});
  }
  void dispatch(){
    if(!valid()||!screenResult.clear()){deferScreen("Final screen check unavailable");return;}
    if(executing)return;executing=true;
    if(!RebootAccess.reboot(this,this,backend,guard,new RebootAccess.Result(){public void done(boolean ok){
      if(canceling)return;
      if(!backendMayDispatch&&!screenResult.clear()){deferScreen(screenResult.reason);return;}
      finish(ok?"Reboot requested":"Reboot unavailable; occurrence skipped");
    }}))finish("Reboot unavailable; occurrence skipped");
    else handler.postDelayed(expired,10000);
  }
  void begin(){
    if(!baseValid()){finish("Occurrence skipped");return;}
    try{
      OsdDialog.withParent(null,new Runnable(){public void run(){
        dialog=new OsdDialog(RebootCountdownService.this){
          int held;
          @Override public boolean dispatchKeyEvent(KeyEvent e){
            int key=e.getKeyCode();
            if(key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE
                ||key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_BUTTON_A){
              if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){
                held=key;canceling=true;handler.removeCallbacksAndMessages(null);
                label.setText("Reboot canceled");handler.postDelayed(new Runnable(){public void run(){finish("Occurrence canceled");}},2000);
              }
              if(e.getAction()==KeyEvent.ACTION_UP){boolean cancel=held==key;held=0;if(cancel)finish("Occurrence canceled");}
              return true;
            }
            return super.dispatchKeyEvent(e);
          }
        };
        LinearLayout content=new LinearLayout(RebootCountdownService.this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(32,24,32,24);content.setBackgroundColor(0xf2172332);
        label=new TextView(RebootCountdownService.this);label.setTextColor(0xffffffff);label.setTextSize(24);content.addView(label);
        TextView cancel=new TextView(RebootCountdownService.this);cancel.setText("Cancel");cancel.setTextSize(20);cancel.setTextColor(0xffffffff);
        cancel.setPadding(24,20,24,20);cancel.setFocusable(true);cancel.setClickable(true);cancel.setBackground(OsdDialog.focusBg(RebootCountdownService.this));
        cancel.setOnClickListener(new View.OnClickListener(){public void onClick(View v){finish("Occurrence canceled");}});
        content.addView(cancel);dialog.setContentView(content);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener(){public void onDismiss(DialogInterface d){if(!ending)finish("Occurrence canceled");}});
        dialog.show();
      }});
      handler.postDelayed(notVisible,2000);
      dialog.getWindow().getDecorView().post(new Runnable(){public void run(){
        if(!running||ending||canceling)return;
        wallBase=clock.wall();elapsedBase=clock.elapsed();deadline=elapsedBase+60000;
        if(!valid()){finish("Countdown not visible; occurrence skipped");return;}
        handler.removeCallbacks(notVisible);tick.run();
      }});
    }catch(RuntimeException unavailable){finish("Countdown unavailable; occurrence skipped");}
  }
  final Runnable notVisible=new Runnable(){public void run(){finish("Countdown not visible; occurrence skipped");}};
  static String countdownText(int seconds){return "The satellite receiver will restart in "+seconds+" seconds. Press Cancel to keep using the receiver.";}
  final Runnable tick=new Runnable(){public void run(){
    if(!valid()){finish("Countdown canceled; occurrence skipped");return;}
    long left=deadline-clock.elapsed();
    if(left<=0){
      if(!executing)checkScreen(true);
    }else{
      int remain=(int)((left+999)/1000);
      if(seconds!=remain){seconds=remain;label.setText(countdownText(remain));}
      if(!checking&&clock.elapsed()-lastSample>=2000)checkScreen(false);
      if(!ending)handler.postDelayed(this,250);
    }
  }};
  final Runnable expired=new Runnable(){public void run(){finish("Reboot request timed out; occurrence skipped");}};
  void finish(String state){finish(state,false);}
  synchronized void finish(String state,boolean deferred){
    if(ending)return;ending=true;running=false;RebootSchedule.status=state;
    // Once a backend may have dispatched, client timeout/destruction is not proof it stopped.
    // Keep the reservation busy for explicit recovery, never race a late reboot with an install.
    if(!backendMayDispatch&&barrier!=null&&reservation!=null){barrier.cancelCountdown(reservation);reservation=null;}
    if(!deferred)RebootSchedule.clearDeferred(this);
    if(screenTicket!=null){screenTicket.cancel();screenTicket=null;}
    handler.removeCallbacksAndMessages(null);AdbLoopback.cancel(this);
    if(dialog!=null){OsdDialog old=dialog;dialog=null;old.dismiss();}
    if(changes!=null){try{unregisterReceiver(changes);}catch(RuntimeException ignored){}changes=null;}
    if(wake!=null){if(wake.isHeld()){wake.release();LauncherProbe.note(LauncherProbe.REBOOT_RELEASE);}wake=null;}
    try{stopForeground(true);}catch(RuntimeException ignored){}
    stopSelf();
  }
  @Override public void onDestroy(){finish("Countdown ended; occurrence skipped");super.onDestroy();}
  @Override public void onTimeout(int startId){finish("Countdown timed out; occurrence skipped");}
  public void onTimeout(int startId,int type){finish("Countdown timed out; occurrence skipped");}
  @Override public void onTaskRemoved(Intent rootIntent){finish("Countdown ended; occurrence skipped");}
}
