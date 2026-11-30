
import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
p=(src/"PlayerActivity.java").read_text()
assert "if (error) { retryFailed(); return; }\n    if (mp == null) return;" in p
assert "if (mp == null) {\n      String last" in p and "initVlc();" in p
assert "LiveFailurePolicy.STOPPED" in p and "Event.Stopped" in p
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
  java.lang.reflect.Method le=c.getDeclaredMethod("liveStreamEnded",boolean.class,boolean.class,boolean.class,boolean.class); le.setAccessible(true);
  ok((Boolean)le.invoke(null,true,true,false,false),10); ok(!(Boolean)le.invoke(null,false,true,false,false),11);
  ok(!(Boolean)le.invoke(null,true,true,true,false),12); ok(!(Boolean)le.invoke(null,true,true,false,true),13); ok(!(Boolean)le.invoke(null,true,false,false,false),14);
  java.lang.reflect.Field cf=c.getDeclaredField("CARD_MESSAGE"); cf.setAccessible(true); String card=(String)cf.get(null);
  ok(card.equals("Your subscription card may be invalid.\\nIf it continues to fail: re-insert it and tune again."),15);
  String start="Could not acquire satellite. Press Play or OK to re-tune.";
  Class<?> d=Class.forName("com.android.cts.kitsunebihome.DebugOverlay");
  java.lang.reflect.Method st=d.getDeclaredMethod("status",boolean.class,boolean.class,String.class,String.class); st.setAccessible(true);
  ok(card.equals(st.invoke(null,false,true,card,"")),17); ok(card.equals(st.invoke(null,true,true,card,"")),18);
  ok(start.equals(st.invoke(null,false,true,start,"")),19); ok(start.equals(st.invoke(null,true,true,start,"")),20);
  ok("Unable to play. Press Play to retry.".equals(st.invoke(null,false,true,"Error: x","")),21);
  ok("Acquiring Satellite: 45%".equals(st.invoke(null,false,false,"Acquiring Satellite: 45%","")),22);
  java.lang.reflect.Method bt=c.getDeclaredMethod("bufferingText",boolean.class,int.class,int.class,boolean.class); bt.setAccessible(true);
  ok("Acquiring Satellite: 45%".equals(bt.invoke(null,true,45,3000,true)),23); ok("Acquiring NAND data: 45%".equals(bt.invoke(null,false,45,0,false)),24);
  java.lang.reflect.Method ba=c.getDeclaredMethod("bannerAction",boolean.class,boolean.class,boolean.class,boolean.class,String.class,boolean.class); ba.setAccessible(true);
  java.lang.reflect.Method as=c.getDeclaredMethod("autoShowOnBuffer",boolean.class,boolean.class,String.class); as.setAccessible(true);
  ok((Integer)ba.invoke(null,false,true,false,false,"Acquiring Satellite: 100%",false)==0,30);
  ok((Integer)ba.invoke(null,false,true,false,false,"Playing",false)==0,31);
  ok((Integer)ba.invoke(null,false,true,false,true,"Playing",false)==0,32);
  ok((Integer)ba.invoke(null,false,true,true,false,"Retrying with software decoder...",false)==0,33);
  ok((Integer)ba.invoke(null,false,true,true,false,"Playing",false)==1,34);
  ok((Integer)ba.invoke(null,false,true,true,false,"Playing",true)==2,35);
  ok(!(Boolean)as.invoke(null,true,true,"Acquiring Satellite: 100%"),36); ok(!(Boolean)as.invoke(null,true,true,"Acquiring Satellite: 40%"),37);
  ok((Boolean)as.invoke(null,true,false,"Acquiring Satellite: 40%"),38); ok(!(Boolean)as.invoke(null,true,false,"Acquiring Satellite: 100%"),39);
  ok((Boolean)as.invoke(null,false,true,"Buffering 100%"),40); ok(!(Boolean)as.invoke(null,false,false,"Playing"),41);
  ok((Integer)ba.invoke(null,true,true,true,false,"x",false)==0,42);
  ok((Integer)ba.invoke(null,false,true,false,true,"Tuning...",false)==0,43);
  ok((Integer)ba.invoke(null,false,false,false,false,"Playing",false)==2,44);
 }}""")
sdk=str(repo/"sdk/android-36/android.jar")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk,"-d",d,str(src/"PlayerRetry.java"),str(src/"DebugOverlay.java"),d+"/T.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"T"],check=True)
print("player retry executable checks pass")
