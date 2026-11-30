import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
p=(src/"PlayerActivity.java").read_text()
assert "liveEvent(LiveFailurePolicy.END_REACHED" in p and "liveEvent(LiveFailurePolicy.STOPPED" in p
assert "failures.reset()" in p and "autoRetune()" in p
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
package com.android.cts.kitsunebihome;
public class T { static void ok(boolean b,int n){ if(!b) throw new AssertionError(n);}
 static final int I=LiveFailurePolicy.IGNORE,C=LiveFailurePolicy.SHOW_CARD,A=LiveFailurePolicy.AUTO_RETUNE,E=LiveFailurePolicy.SHOW_ACQUIRE_ERROR;
 static final int END=0,STOP=1,ERR=2;
 public static void main(String[] a) {
  LiveFailurePolicy f=new LiveFailurePolicy();
  ok(f.decide(ERR,true,false,false,false)==E,1);            // initial error before any play
  ok(f.decide(END,true,false,false,false)==E,2);            // EndReached before play is start failure, not card
  ok(f.decide(END,false,false,false,false)==I,3);           // VOD unchanged
  ok(f.decide(STOP,false,false,false,false)==I,4);
  ok(f.decide(ERR,true,true,false,false)==I,5); ok(f.decide(ERR,true,false,true,false)==I,6);
  f.played();
  ok(f.decide(END,true,false,false,false)==C,10);           // EndReached after playing => card
  ok(f.decide(STOP,true,false,false,true)==I,11);           // user pause ignored
  ok(f.decide(STOP,true,false,false,false)==A,12);          // Stopped after play => auto 1
  f.played();                                               // brief recovery must not reset budget
  ok(f.decide(ERR,true,false,false,false)==A,13);           // stall/error => auto 2
  f.played();
  ok(f.decide(STOP,true,false,false,false)==E,14);          // exhausted
  ok(f.decide(ERR,true,false,false,false)==E,15);
  ok(f.decide(END,true,false,false,false)==C,16);           // real EndReached still card
  ok(f.autoRetunes==2,17);
  f.reset();                                                // manual new channel / retry
  ok(!f.everPlayed && f.autoRetunes==0,18);
  ok(f.decide(STOP,true,false,false,false)==E,19);
  f.played(); ok(f.decide(STOP,true,false,false,false)==A,20);
  ok("Could not acquire satellite. Press Play or OK to re-tune.".equals(LiveFailurePolicy.ACQUIRE_ERROR),21);
 }}
""")
sdk=str(repo/"sdk/android-36/android.jar")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk,"-d",d,str(src/"LiveFailurePolicy.java"),d+"/T.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"com.android.cts.kitsunebihome.T"],check=True)
print("live failure policy checks pass")
