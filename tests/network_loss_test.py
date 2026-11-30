import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
package com.android.cts.kitsunebihome;
public class T { static void ok(boolean b,int n){ if(!b) throw new AssertionError(n);}
 static final int ON=NetworkLossPolicy.ONLINE,CK=NetworkLossPolicy.CHECKING,TO=NetworkLossPolicy.TIMED_OUT;
 public static void main(String[] x){
  NetworkLossPolicy p=new NetworkLossPolicy(); NetworkLossPolicy.Action a;
  a=p.onOnline(true,0); ok(!a.changed&&a.state==ON,1);
  a=p.onOnline(false,100); ok(a.state==CK&&a.changed&&!a.retune,2);   // initial offline
  a=p.onOnline(false,100); ok(!a.changed,3);                          // dedup
  a=p.tick(30100); ok(a.state==CK&&a.percent==50,4);
  a=p.tick(60099); ok(a.state==CK&&a.percent==99,5);
  a=p.tick(60100); ok(a.state==TO&&a.percent==100,6);
  ok(NetworkLossPolicy.TIMEOUT_MSG.equals("The VulpoSAT wireless hub is not connected. Connect to WiFi, or contact customer service."),7);
  a=p.tick(70000); ok(!a.changed,8);
  a=p.onOnline(true,70000); ok(!a.retune,9);                          // debounce
  a=p.tick(70499); ok(!a.retune,10);
  a=p.tick(70500); ok(a.retune&&a.state==ON,11);                      // retune after timeout
  a=p.onOnline(true,70600); ok(!a.retune,12);                         // only once
  a=p.tick(71000); ok(!a.retune,13);
  p.onOnline(false,80000); a=p.onOnline(true,81000); ok(a.state==CK,14);
  a=p.onOnline(false,81200); ok(a.state==CK&&!a.retune,15);           // flap resets debounce
  a=p.tick(81800); ok(!a.retune,16);
  a=p.onOnline(true,82000); a=p.tick(82500); ok(a.retune,17);         // reconnect during checking
  p.onOnline(false,90000); p.tick(150000);
  a=p.retry(151000); ok(a.state==CK&&a.percent==0,18);                // retry resets
  a=p.tick(210999); ok(a.state==CK,19);
  a=p.tick(211000); ok(a.state==TO,20);
  a=p.retry(212000); ok(a.state==CK,21); p.onOnline(true,212100); a=p.tick(212600); ok(a.retune,22);
  // missing callback: poll alone recovers
  p.onOnline(false,300000); p.onOnline(true,301000); a=p.tick(301500); ok(a.retune,23);
  p.reset(); ok(p.state()==ON,24);
  System.out.println("network loss ok");
 }}
""")
cp=str(repo/"sdk/android-36/android.jar")
o=Path(d,"o");o.mkdir()
subprocess.check_call(["javac","--release","8","-nowarn","-cp",cp,"-d",str(o),str(src/"NetworkLossPolicy.java"),str(src/"LiveNetworkMonitor.java"),str(src/"NetworkLossOverlay.java"),str(Path(d,"T.java"))])
r=subprocess.run(["java","-cp",str(o),"com.android.cts.kitsunebihome.T"],capture_output=True,text=True)
print(r.stdout,r.stderr); assert r.returncode==0
