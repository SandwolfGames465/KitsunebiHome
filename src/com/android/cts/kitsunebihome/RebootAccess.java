package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;

/** Fixed reboot operations only, never an arbitrary shell UI. Root means a successful su UID probe. */
final class RebootAccess {
  static final int NONE=0, SYSTEM=1, ADB=2, ROOT=3;
  static final ExecutorService worker=Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r,"reboot-access");t.setDaemon(true);return t;}});
  static final ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor(new java.util.concurrent.ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r,"reboot-timeout");t.setDaemon(true);return t;}});
  static final Handler main=new Handler(Looper.getMainLooper());
  interface Shell {boolean run(boolean reboot)throws Exception;}
  static Shell shell=new Shell(){public boolean run(boolean reboot)throws Exception{
    final java.lang.Process p=new ProcessBuilder("su","-c",reboot?"reboot":"id -u").redirectErrorStream(true).start();
    ScheduledFuture<?> timeout=watchdog.schedule(new Runnable(){public void run(){p.destroy();try{p.getInputStream().close();}catch(IOException ignored){}}},2500,TimeUnit.MILLISECONDS);
    try {ByteArrayOutputStream out=new ByteArrayOutputStream();int b;while((b=p.getInputStream().read())!=-1){if(out.size()>=128)return false;out.write(b);}
      return p.waitFor()==0&&(reboot||"0".equals(out.toString("US-ASCII").trim()));
    }finally{timeout.cancel(false);p.destroy();try{p.getInputStream().close();}catch(IOException ignored){}}
  }};
  static volatile long rootUntil;static volatile boolean root;
  interface Guard {boolean live(); default boolean beforeDispatch(){return live();}}
  interface Result {void done(boolean ok);}
  static boolean system(Context c){return BackendSetup.matches(c,BackendHandoff.Provider.SYSTEM)&&c.checkCallingOrSelfPermission("android.permission.REBOOT")==PackageManager.PERMISSION_GRANTED;}
  static boolean adb(Context c){return BackendSetup.matches(c,BackendHandoff.Provider.ADB)&&AdbLoopback.enabled(c)&&AdbLoopback.authorized&&AdbLoopback.unlocked(c);}
  static boolean root(){return root&&SystemClock.elapsedRealtime()<rootUntil;}
  static int available(Context c){return system(c)?SYSTEM:adb(c)?ADB:BackendSetup.matches(c,BackendHandoff.Provider.ROOT)&&root()?ROOT:NONE;}
  static boolean ready(Context c,int b){return b==SYSTEM?system(c):b==ADB?adb(c):b==ROOT&&BackendSetup.matches(c,BackendHandoff.Provider.ROOT)&&root();}
  static void probeRoot(final Context c,final Result result){
    if(!BackendSetup.matches(c,BackendHandoff.Provider.ROOT)){result.done(false);return;}
    worker.execute(new Runnable(){public void run(){boolean ok=false;try{ok=BackendSetup.matches(c,BackendHandoff.Provider.ROOT)&&shell.run(false);}catch(Exception ignored){}
    root=ok;rootUntil=SystemClock.elapsedRealtime()+60000;final boolean yes=ok;main.post(new Runnable(){public void run(){result.done(yes);}});}});}
  /** Only fixed operations. The owner guard is checked after potentially blocking UID/ADB handshakes. */
  interface Operations {boolean system(Context c);boolean root(boolean reboot)throws Exception;}
  static Operations operations=new Operations(){
    public boolean system(Context c){((PowerManager)c.getSystemService(Context.POWER_SERVICE)).reboot(null);return true;}
    public boolean root(boolean reboot)throws Exception{return shell.run(reboot);}
  };
  static boolean reboot(final Context c,final Object owner,final int b,final Guard guard,final Result result){
    if(!guard.live()||!ready(c,b))return false;
    if(b==SYSTEM){worker.execute(new Runnable(){public void run(){boolean ok=false;
      try{ok=guard.live()&&system(c)&&guard.beforeDispatch()&&guard.live()&&system(c)&&operations.system(c);}catch(RuntimeException denied){}
      final boolean yes=ok;main.post(new Runnable(){public void run(){result.done(yes);}});
    }});return true;}
    if(b==ADB)return AdbLoopback.reboot(c,owner,guard,new AdbLoopback.Result(){public void done(boolean ok){result.done(ok);}});
    worker.execute(new Runnable(){public void run(){boolean ok=false;
      try{if(guard.live()&&BackendSetup.matches(c,BackendHandoff.Provider.ROOT)&&operations.root(false)&&guard.beforeDispatch()&&guard.live()&&BackendSetup.matches(c,BackendHandoff.Provider.ROOT))ok=operations.root(true);}catch(Exception ignored){}
      final boolean yes=ok;main.post(new Runnable(){public void run(){result.done(yes);}});
    }});return true;
  }
}
