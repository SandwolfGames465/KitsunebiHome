
import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
p=(src/"PlayerActivity.java").read_text()
assert "if (error) { retryFailed(); return; }\n    if (mp == null) return;" in p
assert "if (mp == null) {\n      String last" in p and "initVlc();" in p
assert "PlayerRetry.liveStreamEnded(live, !userPaused" in p and "Event.Stopped" in p
assert "event.getRepeatCount() != 0) return true; if (error)" in p
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
public class T { static void ok(boolean b,int n){ if(!b) throw new AssertionError(n);} 
 public static void main(String[] a) throws Exception {
  Class<?> c=Class.forName("com.android.cts.kitsunebihome.PlayerRetry");
  java.lang.reflect.Method r=c.getDeclaredMethod("routes",int.class,int.class,boolean.class,boolean.class); r.setAccessible(true);
  java.lang.reflect.Method cr=c.getDeclaredMethod("canRetry",boolean.class,boolean.class,boolean.class,int.class); cr.setAccessible(true);
  int PLAY=126,PP=85,C=23,E=66;
  for(int k: new int[]{PLAY,PP,C,E}) { ok((Boolean)r.invoke(null,k,0,true,true),k); ok(!(Boolean)r.invoke(null,k,1,true,true),100+k); ok(!(Boolean)r.invoke(null,k,0,true,false),200+k);}
  ok(!(Boolean)r.invoke(null,C,0,false,true),1); ok((Boolean)r.invoke(null,PLAY,0,false,true),2);
  ok((Boolean)cr.invoke(null,true,false,false,1),3); ok(!(Boolean)cr.invoke(null,true,false,false,0),4);
  ok(!(Boolean)cr.invoke(null,true,true,false,1),5); ok(!(Boolean)cr.invoke(null,true,false,true,1),6); ok(!(Boolean)cr.invoke(null,false,false,false,1),7);
 }}""")
sdk=str(repo/"sdk/android-36/android.jar")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk,"-d",d,str(src/"PlayerRetry.java"),str(src/"DebugOverlay.java"),d+"/T.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"T"],check=True)
print("player retry executable checks pass")
