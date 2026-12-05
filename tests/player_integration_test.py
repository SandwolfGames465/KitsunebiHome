import re,subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]; src=repo/"src/com/android/cts/kitsunebihome"
code=(src/"PlayerActivity.java").read_text()
def method(sig):
    i=code.index(sig); j=code.index("{",i); d=0
    for k in range(j,len(code)):
        d+= (code[k]=="{") - (code[k]=="}")
        if d==0: return code[i:k+1]
names=["int initialCache()","void showCover(boolean on)","void resetBufferState()","long readStat(boolean demux)","void viewTick(long now)","void flushView()","void forcePcm()","void forcePcm(MediaPlayer player)","void muteNative()","void restoreNativeVolume()","void muteForHold()","void restoreVolume()","boolean rawDisplayed()","boolean progressEvidence()","boolean movingProof()","int holdPercent(long now)","String holdDiag()","void startHold()","void endHold(long now)","void bufferTick()","void announceLiveStart(long now)","void resetBannerTiming()","void checkFrame()","void onNetwork(NetworkLossPolicy.Action a)"]
body="\n".join(method(n) for n in names)
# This pure-policy harness substitutes detached native snapshots; asynchronous Activity behavior
# belongs to PlayerRestartRobolectricTest, not these deterministic buffer-state checks.
for sig in ("long readStat(boolean demux)", "boolean rawDisplayed()", "boolean progressEvidence()", "boolean movingProof()", "void viewTick(long now)"):
    body = body.replace(sig + " {", sig + " { syncSnapshot();")
harness='''package com.android.cts.kitsunebihome;
import java.util.*;
class SystemClock{static long t=100000; static long elapsedRealtime(){return t;} static long uptimeMillis(){return t;}}
class IMedia{ static class Stats{int readBytes,demuxReadBytes,displayedPictures;} static class Track{} static class VideoTrack extends Track{int frameRateNum=25,frameRateDen=1;}
 Stats s=new Stats(); Stats getStats(){return s;} int getTrackCount(){return 1;} Track getTrack(int i){return new VideoTrack();} void release(){} }
class Sess{boolean enabled;}
class MediaPlayer{ int rateSets,vol=80, volSets; int getVolume(){return vol;} void setVolume(int v){vol=v;volSets++;}  int digCalls; boolean digArg=true, digRet=true, digThrow; boolean setAudioDigitalOutputEnabled(boolean b){digCalls++;digArg=b; if(digThrow) throw new IllegalStateException(); return digRet;}  IMedia m=new IMedia(); boolean playing; int pauses,plays; float rate=1f, setRate=1f; long time;
 float pos=-1f; float getPosition(){return pos;} boolean mediaNull,mediaThrow; IMedia getMedia(){ if(mediaThrow) throw new IllegalStateException("x"); return mediaNull?null:m;} boolean isReleased(){return false;} boolean isPlaying(){return playing;} void pause(){pauses++;playing=false;} void play(){plays++;playing=true;}
 float getRate(){return rate;} void setRate(float r){rateSets++;setRate=r;rate=r;} long getTime(){return time;} }
class Ov{int renders; void render(NetworkLossPolicy.Action a){renders++;}}
class ChannelHealth{static int views,stalls; static void noteOnAir(Object c,Object ch){} static void noteViewing(Object c,Object ch,long ms){views++;}static void noteStall(Object c,Object ch){stalls++;}}
class Ch{int slot;String id="a",tvgId="",url="http://x/";}
class Store{LiveBufferStore.Entry server(String u){LiveBufferStore.Entry e=new LiveBufferStore.Entry(); e.speedBps=5e6; return e;} void saveServer(String u,double d){} void saveChannel(int a,String b,String c,int d,double e){}}
class Fail{void reset(){} void played(){}}
class Log{static void w(String a,String b,Throwable t){}} 
class HandlerS{void removeCallbacks(Object o){} void postDelayed(Object o,long d){}}
class Snapshot {boolean playing,displayed; long time,read,demux;float position;}
class Worker {void clear(){}}
class Harness{
 Snapshot nativeState=new Snapshot(); Worker nativeWorker=new Worker(); Object restartWatchdog=new Object();boolean snapshotQueued;
 void playbackProgress(){} void nativeCommand(String key,Runnable r){r.run();}
 void syncSnapshot(){nativeState.playing=mp.playing;nativeState.time=mp.time;nativeState.position=mp.pos;nativeState.displayed=!mp.mediaNull&&!mp.mediaThrow&&mp.m.s.displayedPictures>0;nativeState.read=mp.mediaNull||mp.mediaThrow?-1:LiveBufferCounters.unsigned(mp.m.s.readBytes);nativeState.demux=mp.mediaNull||mp.mediaThrow?-1:LiveBufferCounters.unsigned(mp.m.s.demuxReadBytes);}
 void startNativeHold(){startHold();muteForHold();}
 MediaPlayer mp=new MediaPlayer(); Ov netOverlay=new Ov(); Ch[] channels={new Ch()}; int index; Store bufStore=new Store(); Fail failures=new Fail(); AcquisitionProgress acq=new AcquisitionProgress(); PlayerBannerTiming bannerTiming=new PlayerBannerTiming(); Object hide=new Object(); void scheduleLiveBannerHide(){showInfo();} HandlerS h=new HandlerS();
 LiveBufferPolicy liveBuffer=new LiveBufferPolicy(3000); TuneInHold hold; View cover=new View();
 Object watchdog=new Object(),frameCheck=new Object();
 String pcmNote=""; Sess normalizationSession=new Sess(); long viewAcc,lastViewTick; Object ctx=null; int savedVolume=-1,nativePct; boolean playingSeen,voutSeen,moving,evidence,bufferingSeen,nonzeroSeen,announced; long t0=-1; float p0=-1f; boolean volMuted; boolean holdActive,destroyed,pendingTune,error,netDown,hasDisplayedFrame,active=true,ready=true,userPaused,live=true,countdownStarted;
 long tuneStart,lastSave,playBytes0,playTime0;  int generation,tuneInitialCache=3000,startMedias; static final long TUNE_DEADLINE_MS=15000; static final int BUILDUP_GOAL_MS=30000;
 double knownBps; static final String TAG="t"; double streamBps(){return knownBps;} void startMedia(){startMedias++;}
 void checkFrameStub(){} String playbackStatus=""; int infos; boolean software; void setStatus(String s,boolean e){playbackStatus=s;} void showInfo(){infos++;}
'''+body+'''
 static NetworkLossPolicy.Action act(int st,boolean retune){ NetworkLossPolicy p=new NetworkLossPolicy(); try{ java.lang.reflect.Constructor<NetworkLossPolicy.Action> c=NetworkLossPolicy.Action.class.getDeclaredConstructor(int.class,int.class,boolean.class,boolean.class); c.setAccessible(true); return c.newInstance(st,0,retune,true);}catch(Exception e){throw new RuntimeException(e);} }
 public static void main(String[] x) throws Exception {
  Harness H=new Harness(); H.resetBufferState(); H.mp.vol=70; H.startNativeHold();
  chk(H.holdActive&&H.cover.v&&H.tuneInitialCache==3000,"hold+cover at tune");
  chk(H.mp.vol==0&&H.savedVolume==70&&H.volMuted,"muted, volume saved");
  H.mp.playing=true; chk(H.mp.pauses==0,"startup never pauses (fetch continues)");
  H.mp.m.s.displayedPictures=5; H.checkFrame(); chk(!H.hasDisplayedFrame,"raw frame does not set flag under hold");
  chk(H.rawDisplayed(),"rawDisplayed reads stat only");
  H.nativePct=100; SystemClock.t+=2500; H.bufferTick();
  chk(!H.holdActive&&H.mp.pauses==0&&H.mp.vol==70&&!H.cover.v,"release restores volume and uncovers same tick");
  H.bufferTick(); chk(H.hasDisplayedFrame&&!H.cover.v&&H.mp.vol==70&&!H.volMuted,"frame visible: volume restored exactly, cover hidden");
  H.bufferTick(); chk(H.mp.rate==1f,"no rate request while native buffering target unmet");
  for(int i=0;i<120;i++){SystemClock.t+=1000;H.mp.time+=1000;H.bufferTick();chk(H.mp.rate==1f&&H.mp.rateSets==0,"fake port: ongoing playback never changes speed");}
  H.liveBuffer.buffering(100,SystemClock.t);H.liveBuffer.buffering(20,SystemClock.t+100);H.bufferTick();chk(H.mp.rate==1f&&H.mp.rateSets==0,"fake port rebuffer goal unmet: no speed adjustment");
  Harness M=new Harness(); M.resetBufferState(); M.mp.vol=55; M.startNativeHold(); M.restoreVolume(); chk(M.mp.vol==55,"error/manual restore");
  M.startNativeHold(); M.startNativeHold(); chk(M.mp.vol==0&&M.savedVolume==55,"channel change: restore before recapture, no latched zero");
  M.restoreVolume(); chk(M.mp.vol==55,"restored after repeat");
  Harness Z=new Harness(); Z.mp.vol=0; Z.startNativeHold(); Z.restoreVolume(); chk(Z.mp.vol==0&&Z.savedVolume==-1,"zero volume not forced to 100");
  Harness PE=new Harness(); PE.resetBufferState(); PE.startNativeHold(); PE.nativePct=0; PE.mp.time=0;
  SystemClock.t+=2100; PE.bufferTick(); chk(PE.holdActive,"no evidence: hold remains");
  PE.playingSeen=true; PE.mp.time=1000; SystemClock.t+=500; PE.bufferTick(); chk(PE.holdActive,"first time sample only");
  PE.mp.time=1600; SystemClock.t+=1000; PE.bufferTick(); chk(!PE.holdActive&&PE.mp.pauses==0,"Playing+advancing time releases w/o Buffering100 or stats");
  PE.bufferTick(); chk(PE.hasDisplayedFrame&&!PE.cover.v&&PE.mp.vol==80,"checkFrame fallback sets frame w/o getStats");
  Harness V=new Harness(); V.resetBufferState(); V.startNativeHold(); V.voutSeen=true; SystemClock.t+=2100; V.bufferTick(); V.bufferTick(); chk(!V.holdActive&&!V.cover.v&&!V.hasDisplayedFrame&&!V.playbackStatus.startsWith("Playing"),"Vout releases hold but never claims frame/lock/Playing");
  Harness C=new Harness(); C.resetBufferState(); C.startNativeHold(); C.mp.vol=60; C.muteForHold();
  SystemClock.t+=16000; C.bufferTick(); C.bufferTick(); chk(!C.holdActive&&!C.cover.v&&!C.hasDisplayedFrame,"stuck: cap uncovers, no fake frame");
  PE.resetBufferState(); chk(!PE.evidence&&!PE.playingSeen&&!PE.voutSeen&&PE.t0<0,"evidence resets per tune");
  Harness R=new Harness(); R.resetBufferState(); R.startNativeHold(); R.mp.mediaNull=true; R.playingSeen=true; R.mp.time=100; R.bufferTick(); R.mp.time=900; SystemClock.t+=300; R.bufferTick();
  chk(!R.holdActive&&!R.cover.v&&R.mp.vol==80&&R.hasDisplayedFrame&&R.playbackStatus.startsWith("Playing")&&R.infos==1,"evidence at 0.3s w/ null media: release+unmute+uncover+Playing same tick");
  Harness S=new Harness(); S.resetBufferState(); S.startNativeHold(); S.mp.mediaThrow=true; S.mp.pos=0.10f; SystemClock.t+=400; S.bufferTick(); chk(S.holdActive,"first position sample only");
  S.mp.pos=0.20f; SystemClock.t+=400; S.bufferTick(); chk(!S.holdActive&&S.hasDisplayedFrame,"position progress w/ throwing stats, no Playing needed");
  Harness T2=new Harness(); T2.resetBufferState(); T2.acq.reset(7,SystemClock.t); T2.startNativeHold(); T2.nativePct=0; T2.bufferingSeen=true;
  int last=0, mx=0, ups=0, prev=0; java.util.Map<Integer,Integer> at=new java.util.HashMap<>();
  for(int i=1;i<=14;i++){ SystemClock.t+=500; T2.bufferTick(); if(!T2.holdActive) break; String s=T2.playbackStatus; int v=Integer.parseInt(s.replaceAll("[^0-9]","")); if(v>prev) ups++; prev=v; mx=Math.max(mx,v); at.put(i,v); }
  chk(T2.holdActive&&!T2.hasDisplayedFrame,"single-0-then-silent: still holding, no false frame");
  chk(mx>0&&mx<100&&at.get(4)>=0&&ups>=2,"single 0 then silent: sporadic estimate rises (max "+mx+", ups "+ups+") at2s="+at.get(4)+" 4s="+at.get(8)+" 7s="+at.get(14));
  chk(!T2.playbackStatus.contains("100%"),"never 100 before progress");
  chk(mx<=95,"hold percent capped at 95 (max "+mx+")");
  T2.playingSeen=true; T2.mp.time=1000; T2.bufferTick(); T2.mp.time=1800; SystemClock.t+=500; T2.bufferTick();
  chk(T2.hasDisplayedFrame&&T2.playbackStatus.startsWith("Playing")&&!T2.playbackStatus.contains("%")&&T2.acq.update(SystemClock.t,0,false)==100,"moving proof: lock 100 then status cleared to Playing");
  Harness T5=new Harness(); T5.resetBufferState(); T5.startNativeHold(); T5.nonzeroSeen=true; T5.nativePct=100; SystemClock.t+=500; T5.bufferTick();
  chk(Integer.parseInt(T5.playbackStatus.replaceAll("[^0-9]",""))<=95,"native 100 maps to <=95 while holding");
  Harness T3=new Harness(); T3.resetBufferState(); T3.acq.reset(7,SystemClock.t); T3.startNativeHold(); T3.nativePct=40; T3.nonzeroSeen=true; SystemClock.t+=1000; T3.bufferTick();
  chk(T3.playbackStatus.contains("Acquiring")&&Integer.parseInt(T3.playbackStatus.replaceAll("[^0-9]",""))<=40,"real nonzero events supersede estimate");
  Harness T4=new Harness(); T4.resetBufferState(); T4.acq.reset(7,SystemClock.t); T4.startNativeHold(); SystemClock.t+=6000; T4.bufferTick();
  chk(Integer.parseInt(T4.playbackStatus.replaceAll("[^0-9]",""))>0,"no events at all: estimate advances");
  Harness VP=new Harness(); VP.resetBufferState(); VP.acq.reset(7,SystemClock.t); VP.startNativeHold(); VP.voutSeen=true; VP.bufferTick();
  int vpMax=0; for(int i=0;i<10;i++){SystemClock.t+=500; VP.bufferTick(); vpMax=Math.max(vpMax,Integer.parseInt(VP.playbackStatus.replaceAll("[^0-9]","")));}
  chk(!VP.holdActive&&!VP.hasDisplayedFrame&&vpMax>0&&vpMax<=95,"Vout-only release keeps acquiring percentage moving until actual frames");
  Harness KB=new Harness(); KB.knownBps=100000; KB.resetBufferState(); KB.acq.reset(7,SystemClock.t); KB.startNativeHold(); SystemClock.t+=4000; KB.bufferTick();
  chk(KB.holdPercent(SystemClock.t)>0&&!KB.hasDisplayedFrame,"known stream bitrate but absent byte progress uses time estimate, not zero forever");
  KB.hold.sample(SystemClock.t,0); KB.hold.sample(SystemClock.t+1000,100000); KB.nonzeroSeen=false;
  chk(KB.holdPercent(SystemClock.t)==31,"delivered media estimate uses buffer target 3000ms (1000ms maps to 31/95), not elapsed hold duration");
  KB.nonzeroSeen=true; KB.nativePct=80; chk(KB.holdPercent(SystemClock.t)==76,"real Buffering80 maps to 76/95");
  KB.nativePct=0; chk(KB.holdPercent(SystemClock.t)==0,"real buffer regression overrides prior estimates");
  Harness UP=new Harness(); UP.resetBufferState(); UP.startNativeHold(); UP.userPaused=true; UP.voutSeen=true; SystemClock.t+=1000; UP.bufferTick();
  chk(UP.holdActive&&!UP.hasDisplayedFrame&&!UP.announced,"user pause blocks startup release/announcement");
  Harness W=new Harness(); W.resetBufferState(); W.startNativeHold(); for(int i=0;i<30&&W.holdActive;i++){SystemClock.t+=500; W.mp.m.s.readBytes+=10; W.bufferTick();}
  chk(!W.holdActive&&SystemClock.t-W.tuneStart<=15000&&!W.hasDisplayedFrame&&!W.cover.v,"no progress: computed/cap <=15s, uncover, no fake frame");
  Harness F=new Harness(); F.resetBufferState(); F.startNativeHold(); F.playingSeen=true; F.mp.time=500; SystemClock.t+=300; F.bufferTick(); F.mp.time=1000; SystemClock.t+=300; F.bufferTick();
  chk(!F.holdActive&&F.hasDisplayedFrame,"first evidence before 2s even with slow byte samples");
  Harness Q=new Harness(); Q.resetBufferState(); Q.startNativeHold(); Q.nativePct=0;
  for(int i=0;i<20&&Q.holdActive;i++){SystemClock.t+=1000; Q.mp.m.s.readBytes+=100000; Q.bufferTick();}
  chk(!Q.holdActive&&SystemClock.t-Q.tuneStart>=3000,"measured slow evidence is respected, not instant");
  chk(H.holdDiag().contains("native buffering 100%")&&H.holdDiag().contains("Initial cache 3000"),"diag text");
  Harness D=new Harness(); D.resetBufferState(); D.startNativeHold(); D.nativePct=0;
  for(int i=0;i<20&&D.holdActive;i++){SystemClock.t+=1000; D.bufferTick();}
  chk(!D.holdActive,"15s absolute deadline releases without byte stats"); chk(SystemClock.t-D.tuneStart<=15000,"deadline <=15s");
  Harness N=new Harness(); N.resetBufferState(); N.startNativeHold(); N.hasDisplayedFrame=true; N.holdActive=false;
  int g=N.generation;
  N.mp.playing=true; N.cover.v=false; N.mp.rate=1f; N.onNetwork(act(NetworkLossPolicy.CHECKING,false));
  chk(N.mp.rateSets==0,"fake port network-down does not adjust rate");
  chk(N.netDown&&N.generation==g+1&&N.mp.pauses==1&&!N.userPaused&&N.cover.v&&N.mp.setRate==1f&&!N.holdActive,"loss: paused, cover, rate 1, not userPaused");
  N.pendingTune=false; N.checkFrame(); N.bufferTick(); chk(N.mp.pauses==1&&N.startMedias==0,"no retune/callback while down");
  N.onNetwork(act(NetworkLossPolicy.ONLINE,true)); chk(!N.netDown&&N.startMedias==1&&N.pendingTune&&!N.hasDisplayedFrame,"reconnect retunes");
  chk(N.mp.rate==1f&&N.mp.rateSets==0,"fake port online retune does not adjust rate");
  Harness P=new Harness(); P.forcePcm(); chk(P.mp.digCalls==0&&P.pcmNote.isEmpty(),"normalization OFF: no PCM call");
  P.normalizationSession.enabled=true; P.forcePcm(); chk(P.mp.digCalls==1&&!P.mp.digArg&&P.pcmNote.isEmpty(),"ON: calls false once");
  P.mp.digRet=false; P.forcePcm(); chk(!P.pcmNote.isEmpty(),"unconfirmed noted");
  P.mp.digThrow=true; P.forcePcm(); chk(P.pcmNote.contains("could not"),"exception noted, no crash");
  String src=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/com/android/cts/kitsunebihome/PlayerActivity.java")));
  chk(src.contains("if (live) { inspectVideoTrack(); inspectAudioTrack(); bufferTick(); break; }"),"live Playing event routes through actual movement confirmation, not premature status clear");
  chk(!src.contains("holdPause")&&!src.contains("holdPaused"),"no startup pause code");
  chk(src.contains("if (isError) { holdActive = false; restoreVolume(); showCover(false); }"),"error restores volume before cover");
  chk(!src.contains("if (stats.displayedPictures > 0) hasDisplayedFrame = true;"),"diagnostics no longer sets frame flag");
  System.out.println("player integration executed fake-port JVM checks pass (NOT native VLC runtime)");
 }
 static void chk(boolean b,String m){ if(!b) throw new AssertionError(m); }
}
class View{static final int VISIBLE=0,GONE=8; boolean v; void setVisibility(int i){v=(i==0);}}
'''
d=tempfile.mkdtemp(); Path(d,"Harness.java").write_text(harness)
sub=["LiveBufferStore","LiveBufferPolicy","LiveBufferCounters","TuneInHold","NetworkLossPolicy","PlayerRetry","AcquisitionProgress","PlayerBannerTiming"]
r=subprocess.run(["javac","-nowarn","--release","8","-cp",str(repo/"sdk/android-36/android.jar"),"-d",d,d+"/Harness.java"]+[str(src/(s+".java")) for s in sub],capture_output=True,text=True)
if r.returncode: print(r.stderr[:3000]); raise SystemExit(1)
subprocess.run(["java","-cp",d+":"+str(repo/"sdk/android-36/android.jar"),"com.android.cts.kitsunebihome.Harness"],check=True)
