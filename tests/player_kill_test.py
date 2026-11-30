import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
m=(repo/"AndroidManifest.xml").read_text()
assert 'android:name=".PlayerActivity" android:process=":player"' in m
assert m.count("android:process")==1
p=(src/"PlayerActivity.java").read_text()
assert "public void onBackPressed() { hardExit(); }" in p and "static void stopCurrent(android.content.Context c)" in p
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
assert "protected void onUserLeaveHint() {\n    if (current == this) { hardExit(); return; }" in p
for bad in ("mp.stop()","mp.release()","detachViews()","vlc.release()"):
    i=p.index("protected void onStop()"); j=p.index("super.onDestroy();",i)
    seg=p[i:j]
    assert bad not in seg, bad
Path(d,"K.java").write_text("""
public class K { static void ok(boolean b,int n){ if(!b) throw new AssertionError(n);}
 public static void main(String[] a) throws Exception {
  Class<?> c=Class.forName("com.android.cts.kitsunebihome.PlayerKill");
  Class<?> si=Class.forName("com.android.cts.kitsunebihome.PlayerKill$Sys");
  java.lang.reflect.Method k=c.getDeclaredMethod("kill",si); k.setAccessible(true);
  final java.util.List<Integer> killed=new java.util.ArrayList<Integer>();
  for (final String name : new String[]{"a.b:player","a.b","a.b:playerx",null,"x:player"}) {
    killed.clear();
    Object s=java.lang.reflect.Proxy.newProxyInstance(K.class.getClassLoader(),new Class<?>[]{si},new java.lang.reflect.InvocationHandler(){
      public Object invoke(Object o,java.lang.reflect.Method m,Object[] g){
        if(m.getName().equals("processName")) return name; if(m.getName().equals("pkg")) return "a.b";
        if(m.getName().equals("myPid")) return 77; if(m.getName().equals("kill")) killed.add((Integer)g[0]); return null; }});
    boolean r=(Boolean)k.invoke(null,s);
    if ("a.b:player".equals(name)) { ok(r&&killed.size()==1&&killed.get(0)==77,1); } else { ok(!r&&killed.isEmpty(),2); }
  }
 }}""")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk,"-d",d,str(src/"PlayerKill.java"),d+"/K.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"K"],check=True)
print("player kill checks pass")
