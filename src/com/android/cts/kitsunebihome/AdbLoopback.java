package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Optional, fixed-host ADB client. No listener, discovery, forwarding, or arbitrary command entry point. */
final class AdbLoopback {
  static final String KEY="adbLoopback", LABEL="ADB loopback helper";
  static final String PACKAGE="com.android.cts.kitsunebihome";
  static final String HOST="127.0.0.1";
  static final int PORT=5555;
  static final Handler main=new Handler(Looper.getMainLooper());
  static final ThreadFactory threads=new ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r,"Kitsunebi-loopback");t.setDaemon(true);return t;}};
  // A synchronous handoff, not an unbounded queue of input gestures or authentication prompts.
  static final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new SynchronousQueue<Runnable>(),threads);
  static final ScheduledExecutorService deadlines=Executors.newSingleThreadScheduledExecutor(threads);
  static volatile Job current;
  static volatile boolean authorized;
  static volatile String status="Not connected";
  static long lastAutomatic=-60000;
  interface Session extends AutoCloseable { boolean command(String command) throws Exception; void close(); }
  interface Factory { Session open(Context c) throws Exception; }
  static Factory factory=new Factory(){public Session open(Context c)throws Exception{return transport(c);}};
  interface Result { void done(boolean ok); }

  static boolean supported(){return Build.VERSION.SDK_INT>=26;}
  static boolean unlocked(Context c){android.os.UserManager u=(android.os.UserManager)c.getSystemService(Context.USER_SERVICE);return u!=null&&u.isUserUnlocked();}
  static boolean enabled(Context c){return supported()&&SoftmodSettings.prefs(c).getBoolean(KEY,false);}
  static synchronized void setEnabled(Context c,boolean on){
    SoftmodSettings.prefs(c).edit().putBoolean(KEY,on&&supported()).commit();
    if(!on){authorized=false;cancel(null);status="Disabled";}
  }
  static final class Job {
    final Context c; final Object owner; final Result result;
    RebootAccess.Guard rebootGuard;
    final AtomicBoolean finished=new AtomicBoolean();
    volatile boolean cancelled; volatile Session session; ScheduledFuture<?> deadline;
    Job(Context c,Object owner,Result result){this.c=c;this.owner=owner;this.result=result;}
    boolean live(){return !cancelled&&enabled(c)&&BackendSetup.matches(c,BackendHandoff.Provider.ADB)&&(rebootGuard==null||rebootGuard.live());}
    boolean command(String cmd)throws Exception{return live()&&(!"reboot".equals(cmd)||(rebootGuard!=null&&rebootGuard.beforeDispatch()&&live()))&&session.command(cmd)&&live();}
    void finish(boolean ok){
      if(!finished.compareAndSet(false,true))return;
      cancelled=true;
      if(deadline!=null)deadline.cancel(false);
      Session s=session;if(s!=null)s.close();
      synchronized(AdbLoopback.class){if(current==this)current=null;}
      if(result!=null)main.post(new Runnable(){public void run(){result.done(ok);}});
    }
  }
  static synchronized void cancel(Object owner){
    Job j=current;if(j==null||(owner!=null&&owner!=j.owner))return;
    j.cancelled=true;j.finish(false);
  }
  static synchronized boolean submit(Context input,Object owner,Result result,final boolean bootstrap,final int[] motion){return submit(input,owner,result,bootstrap,motion,false,null);}
  private static synchronized boolean submit(Context input,Object owner,Result result,final boolean bootstrap,final int[] motion,final boolean reboot,final RebootAccess.Guard guard){
    if(!(reboot?BackendSetup.matches(input,BackendHandoff.Provider.ADB):BackendSetup.canStart(input,BackendHandoff.Provider.ADB)))return false;
    final Context c=input.getApplicationContext()!=null?input.getApplicationContext():input;
    if(!enabled(c)||!unlocked(c)||!PACKAGE.equals(c.getPackageName())||current!=null)return false;
    final Job j=new Job(c,owner,result);j.rebootGuard=guard;current=j;
    try{
      j.deadline=deadlines.schedule(new Runnable(){public void run(){
        if(!j.finished.get()){status="Connection timed out";j.finish(false);}
      }},bootstrap?7:3,TimeUnit.SECONDS);
      worker.execute(new Runnable(){public void run(){
        boolean ok=false;
        try{
          if(!j.live())return;
          j.session=factory.open(c);
          if(!j.live())return;
          if(bootstrap){status="Connecting to local ADB";ok=bootstrap(j);}
          else if(reboot)ok=authorized&&RebootSchedule.prefs(c).getBoolean(RebootSchedule.ENABLED,false)&&j.command("reboot");
          else ok=j.command(motionCommand(motion));
          if(!ok&&j.live()&&status.equals("Connecting to local ADB"))status="Unavailable or not authorized. Check local ADB and approve its trust prompt, then retry.";
        }catch(Exception|LinkageError e){
          if(j.live())status="Local ADB unavailable or not authorized";
        }finally{j.finish(ok);if(j.session!=null)j.session.close();}
      }});
      return true;
    }catch(RejectedExecutionException e){
      j.cancelled=true;j.finished.set(true);
      if(j.deadline!=null)j.deadline.cancel(false);
      if(current==j)current=null;
      return false;
    }
  }
  static boolean bootstrap(Job j)throws Exception{
    authorized=false;
    if(BackendSetup.snapshot(j.c).effective==BackendHandoff.Mode.ADB_HELPER){
      // factory.open already completed the ADB authentication handshake. No mutation here.
      // Explicit setup grants are owned by SetupPermissionBatch, never by this connection job.
      synchronized(AdbLoopback.class){
        if(!j.live())return false;
        authorized=true;status="Local ADB authenticated";
      }
      return true;
    }
    int user=android.os.Process.myUid()/100000;
    // This is intentionally first. Never gate bootstrap on an already-existing WSS grant.
    if(!j.command("pm grant --user "+user+" "+PACKAGE+" "+SecureSettingsAccess.WRITE_SECURE))return false;
    if(!j.live()||!SecureSettingsAccess.has(j.c,SecureSettingsAccess.WRITE_SECURE)){
      status="ADB connected, but secure settings permission was not granted";return false;
    }
    // The opt-in explicitly consents to these own-app grants. No other package is accepted.
    j.command("pm grant --user "+user+" "+PACKAGE+" "+SecureSettingsAccess.DUMP);
    if(!j.live())return false;
    j.command("appops set --user "+user+" "+PACKAGE+" SYSTEM_ALERT_WINDOW allow");
    if(!j.live())return false;
    SecureSettingsAccess.ensure(j.c); // read/append, preserving every other accessibility service
    if(!j.live())return false;
    SoftmodSettings.applySaved(j.c); // only previously saved icon/ADB-keep policy
    if(!j.live())return false;
    synchronized(AdbLoopback.class){
      if(!j.live())return false;
      authorized=true;status="Connected. Secure settings granted; saved softmods reapplied.";
    }
    main.post(new Runnable(){public void run(){LauncherSync.changed(j.c);}});
    return true;
  }
  static boolean reboot(Context c,Object owner,RebootAccess.Guard guard,Result result){return authorized&&submit(c,owner,result,false,null,true,guard);}
  // Report the refusal without treating an unresolved journal entry as a running thread.
  static synchronized String connect(Context c,Object owner,Result result){
    if(!supported())return "Requires Android 8 or newer";
    if(!enabled(c))return "Enable the helper first";
    if(!unlocked(c))return "Unlock the device first";
    if(!PACKAGE.equals(c.getPackageName()))return "Local ADB unavailable for this app";
    try{
      // Recovers verified terminal receipts only. Never releases unknown operations.
      BackendHandoff.Snapshot s=BackendSetup.snapshot(c);
      if(s.pending())return "Setup mode change pending. The previous operation needs reconciliation.";
      if(s.needsReconciliation())return "A previous operation needs reconciliation before connecting";
      if(!BackendHandoff.permits(s.effective,BackendHandoff.Provider.ADB))
        return "Select ADB Helper in Setup mode first";
      if(current!=null)return "The local ADB helper is already working";
      if(request(c,owner,result))return "Connecting to local ADB";
      return "Could not start local ADB. Try Connect / recheck again.";
    }catch(RuntimeException unavailable){return "Setup state unavailable. Local ADB was not started.";}
  }
  static boolean request(Context c,Object owner,Result result){return submit(c,owner,result,true,null);}
  static synchronized void automatic(Context c){
    if(!enabled(c)||authorized||current!=null)return;
    long now=SystemClock.elapsedRealtime();if(now-lastAutomatic<60000)return;
    lastAutomatic=now;request(c,null,null);
  }
  static boolean input(Context c,Object owner,int[] points,Result result){
    if(!authorized||motionCommand(points)==null)return false;
    return submit(c,owner,result,false,points.clone());
  }
  /** Only integer, bounded touch coordinates generated by our own cursor, never shell fragments. */
  static String motionCommand(int[] p){
    if(p==null||(p.length!=2&&p.length!=4))return null;
    for(int n:p)if(n<0||n>32767)return null;
    return p.length==2?"input tap "+p[0]+" "+p[1]:
      "input swipe "+p[0]+" "+p[1]+" "+p[2]+" "+p[3]+" 300";
  }
  static File keyDirectory(Context c)throws IOException{
    if(!unlocked(c)||c.isDeviceProtectedStorage())throw new IOException("credential storage unavailable");
    File dir=new File(c.getNoBackupFilesDir(),"loopback-adb");
    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("private key directory");
    if(!dir.setReadable(false,false)||!dir.setWritable(false,false)||!dir.setExecutable(false,false)
        ||!dir.setReadable(true,true)||!dir.setWritable(true,true)||!dir.setExecutable(true,true))
      throw new IOException("private key directory mode");
    return dir;
  }
  static synchronized dadb.AdbKeyPair key(Context c)throws IOException{
    File dir=keyDirectory(c),priv=new File(dir,"adbkey"),pub=new File(dir,"adbkey.pub");
    if(!priv.exists()&&!pub.exists()){
      File a=new File(dir,"key.tmp"),b=new File(dir,"pub.tmp");
      try{
        dadb.AdbKeyPair.generate(a,b);
        privateFile(a);privateFile(b);
        if(!a.renameTo(priv)||!b.renameTo(pub))throw new IOException("key save");
      }finally{a.delete();b.delete();}
    }
    // Never silently replace a damaged or incomplete trusted key with another identity.
    if(!priv.isFile()||!pub.isFile())throw new IOException("incomplete key");
    privateFile(priv);privateFile(pub);
    return dadb.AdbKeyPair.read(priv,pub);
  }
  private static void privateFile(File f)throws IOException{
    if(!f.setReadable(false,false)||!f.setWritable(false,false)||!f.setExecutable(false,false)
        ||!f.setReadable(true,true)||!f.setWritable(true,true))throw new IOException("private key mode");
  }
  static Session transport(Context c)throws IOException{
    final dadb.Dadb adb=dadb.Dadb.create(HOST,PORT,key(c),700,1200,false);
    return new Session(){
      public boolean command(String command)throws Exception{return command!=null&&adb.shell(command).getExitCode()==0;}
      public void close(){try{adb.close();}catch(Exception e){}}
    };
  }

  /** Both Permissions (before WSS) and the unlocked Softmod menu use this same overlay. */
  static void show(final Context c){
    LinearLayout body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
    final Switch toggle=new Switch(c);toggle.setText("Use local ADB helper");toggle.setChecked(enabled(c));toggle.setEnabled(supported());
    body.addView(toggle);
    TextView info=new TextView(c);info.setTextColor(0xffffffff);
    info.setText(supported()?"Off by default. Connects only to 127.0.0.1 port 5555 if ADB is already listening. This never enables debugging or opens a port. Approve Android's normal ADB prompt with Always allow. On trusted connections it grants this app secure settings, diagnostics and overlay access, restores its accessibility service and your saved softmods. The private key stays in this app and is excluded from backup. Revoking trust, clearing app data or an unavailable daemon needs setup again. Helper off does not revoke existing grants.":"Requires Android 8 or newer.");
    body.addView(info);
    final TextView state=new TextView(c);state.setTextColor(0xffffffff);state.setText(status);body.addView(state);
    final OsdDialog[] dialog=new OsdDialog[1];
    final Result update=new Result(){public void done(boolean ok){if(dialog[0]!=null&&dialog[0].isShowing())state.setText(status);}};
    TextView connect=new TextView(c);connect.setText("Connect / recheck");connect.setTextColor(0xffffffff);
    connect.setPadding(24,20,24,20);connect.setFocusable(true);connect.setBackground(OsdDialog.focusBg(c));body.addView(connect);
    dialog[0]=new OsdDialog.Builder(c).setTitle(LABEL).setView(body)
      .setPositiveButton("Back",null)
      .setOnDismissListener(new DialogInterface.OnDismissListener(){public void onDismiss(DialogInterface d){cancel(d);}}).create();
    connect.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
      state.setText(connect(c,dialog[0],update));
    }});
    toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){public void onCheckedChanged(CompoundButton v,boolean on){
      setEnabled(c,on);state.setText(on?connect(c,dialog[0],update):status);
    }});
    dialog[0].show();
  }
}
