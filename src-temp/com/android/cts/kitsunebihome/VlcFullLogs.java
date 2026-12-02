package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.*;

/** Temporary player diagnostics. No window, frame hooks, or bulk Binder transfers. */
final class VlcFullLogs {
  private static VlcFullLogs instance;
  private static volatile boolean active;
  private static volatile String currentTune="";
  private static volatile long tuneAt;
  private final String endpoint;
  private final VlcLogSpool spool;
  private final ScheduledExecutorService drain=Executors.newSingleThreadScheduledExecutor();
  private final ExecutorService upload=Executors.newSingleThreadExecutor();
  private final java.util.concurrent.atomic.AtomicBoolean uploading=new java.util.concurrent.atomic.AtomicBoolean();
  private final ByteArrayOutputStream buffer=new ByteArrayOutputStream();
  private final String writer=UUID.randomUUID().toString();
  private long session, seq, requestedSession;
  private volatile long stoppedSession;
  private volatile long retryAt;
  private volatile long deadline, finalUntil;
  private int lastTune=-1;
  private String section="";
  private boolean newChunk=true;
  private final VlcLogRedaction.Stream redaction=new VlcLogRedaction.Stream();
  private ScheduledFuture<?> tick, parkedExpiry;
  private VlcFullLogs(Context context,String url){
    endpoint=url;spool=new VlcLogSpool(new File(context.getNoBackupFilesDir(),"vlc-log-spool"));
  }
  static synchronized void configure(Context context,long session,long until,boolean finish) {
    if(instance==null&&until>SystemClock.elapsedRealtime()){
      int id=context.getResources().getIdentifier("performance_report_test_endpoint","string",context.getPackageName());
      if(id==0)return;
      instance=new VlcFullLogs(context,context.getString(id));
    }
    if(instance==null)return;
    VlcFullLogs logs=instance;
    if(finish)logs.stoppedSession=logs.requestedSession;
    if(until>0)logs.requestedSession=session;
    if(until<=0){active=false;PlayerTelemetryLog.fullConfigure(0,0);}
    logs.drain.execute(()->logs.apply(session,until,finish));
  }
  private void apply(long id,long until,boolean finish) {
    if(until>SystemClock.elapsedRealtime()){
      if(id==stoppedSession)return;
      if(parkedExpiry!=null){parkedExpiry.cancel(false);parkedExpiry=null;}
      if(session!=id){
        retryAt=0;
        buffer.reset(); session=id; seq=0; lastTune=-1;section="";newChunk=true;redaction.reset();spool.prune(id);
        PlayerTelemetryLog.fullConfigure(id,until);
        active=true;
        markCurrent();
      }else PlayerTelemetryLog.fullConfigure(id,until);
      deadline=until;finalUntil=0;active=true;
      if(tick==null||tick.isDone())tick=drain.scheduleWithFixedDelay(this::pump,0,150,TimeUnit.MILLISECONDS);
    }else if(deadline!=0 || (finish && session!=0 && finalUntil==0)){
      stop(finish);
    }
  }
  private void markCurrent(){
    if(!currentTune.isEmpty())PlayerTelemetryLog.fullEvent(true,"Tune already active at collection start; original elapsed ms="+tuneAt+" "+currentTune);
  }
  static void tune(String name,String id){
    currentTune="name="+field(name)+" id="+field(id);tuneAt=SystemClock.elapsedRealtime();
    if(active)PlayerTelemetryLog.fullEvent(true,"Tune "+currentTune);
  }
  static void event(String event){if(active)PlayerTelemetryLog.fullEvent(false,event);}
  private void pump(){
    try{
      if(deadline==0)return;
      if(SystemClock.elapsedRealtime()>=deadline){stop(true);return;}
      collect();
      if(SystemClock.elapsedRealtime()>=retryAt)send(false);
    }catch(IOException|RuntimeException ignored){/* Keep the body in memory for the next attempt. */}
  }
  private void collect() throws IOException {
    if(buffer.size()>=VlcLogSpool.CHUNK)seal();
    for(int n=0;n<160;n++){
      byte[] raw=PlayerTelemetryLog.fullDrain(session);if(raw==null)break;
      String[] row=new String(raw,StandardCharsets.UTF_8).split("\n",5);
      if(row.length!=5)continue;
      int tune=Integer.parseInt(row[1]),level=Integer.parseInt(row[2]);
      String module=VlcLogRedaction.clean("",field(row[3]));
      if(tune!=lastTune&&level!=-2)redaction.reset();
      String text=redaction.clean(module,row[4]);
      if(level==-2){append(row[0]+"ms "+text+"\n");continue;}
      if(tune!=lastTune){
        lastTune=tune;section=level==-1&&text.startsWith("Tune ")?text:"Tune metadata unavailable";
        newChunk=true;
      }
      if(newChunk){
        newChunk=false;
        append("\n[Tune "+tune+" at elapsed "+row[0]+" ms] "+section+"\n");
      }
      if(level!=-1||!text.startsWith("Tune "))append(row[0]+"ms "+module+" "+level+" "+text+"\n");
      if(buffer.size()>=VlcLogSpool.CHUNK){seal();if(SystemClock.elapsedRealtime()>=retryAt)send(false);}
    }
  }
  private void append(String text) throws IOException {buffer.write(text.getBytes(StandardCharsets.UTF_8));}
  private void seal() throws IOException {
    if(buffer.size()==0)return;
    long next=seq+1;
    String name=String.format(Locale.US,"%019d-%s-%012d.log",session,writer,next);
    spool.put(name,"KitsunebiHome VLC LOGCHUNK\nModel="+VlcLogRedaction.clean("",field(Build.MODEL))+"\nSession start (UTC epoch ms)="+session+
        "\nWriter="+writer+"\nSequence="+next+"\n",buffer.toByteArray());
    seq=next;buffer.reset();newChunk=true;
  }
  private void stop(boolean finish){
    long previousDeadline=deadline;
    active=false;PlayerTelemetryLog.fullConfigure(0,0);deadline=0;
    if(tick!=null)tick.cancel(false);tick=null;
    try{collect();append("[Collection stopped; final flush="+finish+"]\n");seal();}catch(IOException|RuntimeException ignored){}
    buffer.reset();lastTune=-1;section="";
    if(!finish){
      long delay=Math.max(0,previousDeadline-SystemClock.elapsedRealtime());
      parkedExpiry=drain.schedule(()->{if(deadline==0)spool.clear();},delay,TimeUnit.MILLISECONDS);
      return;
    }
    if(parkedExpiry!=null){parkedExpiry.cancel(false);parkedExpiry=null;}
    {
      finalUntil=SystemClock.elapsedRealtime()+32_000;
      send(true);
      drain.schedule(()->{if(deadline==0){finalUntil=0;spool.clear();}},32,TimeUnit.SECONDS);
    }
  }
  private void send(boolean finalPass){
    if(!uploading.compareAndSet(false,true))return;
    upload.execute(()->{
      try{
        for(int n=0;n<2;n++){
          long now=SystemClock.elapsedRealtime(), until=deadline;
          if((until==0||now>=until)&&(!finalPass||now>=finalUntil))return;
          File f=spool.claim();if(f==null)return;
          boolean ack=false;
          try{
            byte[] data=VlcLogSpool.read(f);
            long left=(finalPass?finalUntil:deadline)-SystemClock.elapsedRealtime();
            if(left>0)ack=PerformanceReportPost.sendLog(endpoint,data,Math.min(left,15_000));
          }
          catch(IOException ignored){}
          finally{spool.release(f,ack);}
          if(!ack){retryAt=SystemClock.elapsedRealtime()+30_000;return;}
        }
      }finally{
        uploading.set(false);
        if(!finalPass&&finalUntil>SystemClock.elapsedRealtime())drain.execute(()->send(true));
      }
    });
  }
  private static String field(String s){
    if(s==null)return "";
    return s.substring(0,Math.min(s.length(),512)).replace('\r',' ').replace('\n',' ');
  }
}
