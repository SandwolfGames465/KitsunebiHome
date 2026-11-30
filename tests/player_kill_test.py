import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
m=(repo/"AndroidManifest.xml").read_text()
assert 'android:name=".PlayerActivity" android:process=":player"' in m
assert m.count("android:process")==1
p=(src/"PlayerActivity.java").read_text()
assert "public void onBackPressed() { hardExit(); }" in p and "static void stopCurrent(Context c)" in p
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
public class T { static void ok(boolean b,int n){ if(!b) throw new AssertionError(n);}
 public static void main(String[] a) throws Exception {
  Class<?> c=Class.forName("com.android.cts.kitsunebihome.PlayerKill");
  java.lang.reflect.Method is=c.getDeclaredMethod("isPlayerProcess",String.class,String.class); is.setAccessible(true);
  java.lang.reflect.Method pk=c.getDeclaredMethod("pickPid",String[].class,int[].class,int[].class,String.class,int.class,int.class); pk.setAccessible(true);
  ok((Boolean)is.invoke(null,"a.b:player","a.b"),1); ok(!(Boolean)is.invoke(null,"a.b","a.b"),2);
  ok(!(Boolean)is.invoke(null,null,"a.b"),3); ok(!(Boolean)is.invoke(null,"a.b:playerx","a.b"),4); ok(!(Boolean)is.invoke(null,"x.y:player","a.b"),5);
  String[] n={"a.b","a.b:player","x:player"};
  ok((Integer)pk.invoke(null,n,new int[]{10,20,30},new int[]{1,1,1},"a.b",1,10)==20,6);
  ok((Integer)pk.invoke(null,n,new int[]{10,20,30},new int[]{1,1,1},"a.b",1,20)==-1,7);
  ok((Integer)pk.invoke(null,n,new int[]{10,20,30},new int[]{1,2,1},"a.b",1,10)==-1,8);
  ok((Integer)pk.invoke(null,new String[]{"a.b"},new int[]{10},new int[]{1},"a.b",1,10)==-1,9);
 }}""")
sdk=str(repo/"sdk/android-36/android.jar")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk,"-d",d,str(src/"PlayerKill.java"),d+"/T.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"T"],check=True)
print("player kill checks pass")
