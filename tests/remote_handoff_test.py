"""Execute production RemoteActions and PlayerKill against Android doubles, no VLC teardown."""
import subprocess, tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
pkg="com/android/cts/kitsunebihome"
sources={
"test/H.java": """package test; public class H { public static java.util.List<String> events=new java.util.ArrayList<>(); public static android.content.Intent intent; public static boolean fail; }""",
"android/content/Context.java": """package android.content; public class Context { public static final String ACTIVITY_SERVICE="activity"; public String getPackageName(){return "test.app";} public Object getSystemService(String k){return new android.app.ActivityManager();} public void startActivity(Intent i){test.H.events.add("start");test.H.intent=i;if(test.H.fail)throw new IllegalStateException("blocked");} }""",
"android/content/Intent.java": """package android.content; public class Intent { public static final int FLAG_ACTIVITY_NEW_TASK=1,FLAG_ACTIVITY_CLEAR_TOP=2,FLAG_ACTIVITY_SINGLE_TOP=4; public int flags;public java.util.Map<String,Object> extras=new java.util.HashMap<>();public Intent(Context c,Class<?> k){} public Intent putExtra(String k,String v){extras.put(k,v);return this;}public Intent putExtra(String k,boolean v){extras.put(k,v);return this;}public Intent addFlags(int f){flags|=f;return this;} }""",
"android/app/Application.java": """package android.app;public class Application { public static String getProcessName(){return "test.app";} }""",
"android/app/ActivityManager.java": """package android.app; public class ActivityManager {public static class RunningAppProcessInfo{public String processName;public int pid,uid;RunningAppProcessInfo(String n,int p,int u){processName=n;pid=p;uid=u;}} public java.util.List<RunningAppProcessInfo> getRunningAppProcesses(){return java.util.Arrays.asList(new RunningAppProcessInfo("test.app",10,100),new RunningAppProcessInfo("test.app:player",42,100),new RunningAppProcessInfo("test.app:player",66,200),new RunningAppProcessInfo("wrong.app:player",77,100));}}""",
"android/app/Activity.java": """package android.app; public class Activity extends android.content.Context { public boolean hasWindowFocus(){return true;}public android.view.View getCurrentFocus(){return null;} }""",
"android/os/Build.java": """package android.os;public class Build {public static class VERSION {public static int SDK_INT=28;}}""",
"android/os/Process.java": """package android.os; public class Process {public static int myPid(){return 10;}public static int myUid(){return 100;}public static void killProcess(int p){test.H.events.add("kill"+p);} }""",
"android/view/View.java": """package android.view; public class View {public boolean performLongClick(){return true;}}""",
"android/view/KeyEvent.java": """package android.view;public class KeyEvent {public static final int ACTION_UP=1;public int getAction(){return ACTION_UP;}public boolean isCanceled(){return false;}}""",
pkg+"/PlayerActivity.java": """package com.android.cts.kitsunebihome; public class PlayerActivity extends android.app.Activity {static PlayerActivity current;boolean active=true,destroyed,live=true;android.view.View root=new android.view.View(); FakeMedia mp=new FakeMedia();static void stopCurrent(android.content.Context c){PlayerKill.killRemote(c);}void go(int i){}void showInfo(){}void toggle(){}static class FakeMedia{long getTime(){return 0;}void setTime(long l){}void stop(){throw new AssertionError("VLC stop on handoff");}void release(){throw new AssertionError("VLC release on handoff");}}}""",
pkg+"/MainActivity.java": """package com.android.cts.kitsunebihome; public class MainActivity extends android.app.Activity {static MainActivity foreground;}""",
pkg+"/HomeKeyService.java": """package com.android.cts.kitsunebihome; public class HomeKeyService extends android.content.Context {}""",
pkg+"/GlobalOsd.java": """package com.android.cts.kitsunebihome; public class GlobalOsd {static boolean granted; static int dismissed; static boolean open(android.content.Context c){test.H.events.add("osd"+granted);return granted;} static void dismiss(){dismissed++;test.H.events.add("dismiss");}}""",
pkg+"/OsdWindow.java": """package com.android.cts.kitsunebihome; final class OsdWindow {static void open(android.content.Context c){ GlobalOsd.open(c); }}""",
pkg+"/GuidePager.java": """package com.android.cts.kitsunebihome; public class GuidePager {static GuidePager current(){return null;}void page(int d){}}""",
pkg+"/RemoteMap.java": """package com.android.cts.kitsunebihome;public class RemoteMap{static String actionFor(android.content.Context c,android.view.KeyEvent e){return "guide";}}""",
pkg+"/HandoffTest.java": """package com.android.cts.kitsunebihome;
public class HandoffTest{
 static int checks; static void ok(boolean b){checks++;if(!b)throw new AssertionError(checks+" "+test.H.events);}
 public static void main(String[] args){
 android.content.Context c=new android.content.Context();
 for(boolean inPlayer:new boolean[]{false,true}){
 PlayerActivity.current=inPlayer?new PlayerActivity():null;
 for(String action:new String[]{"home","guide","settings","inputs"}){
 test.H.events.clear();test.H.intent=null;RemoteActions.run(c,action);
 if(action.equals("settings")){ok(test.H.events.equals(java.util.Arrays.asList("osdfalse")));ok(test.H.intent==null);continue;}
 boolean exits=action.equals("home")||action.equals("guide");
 java.util.List<String> want=new java.util.ArrayList<>(); if(!action.equals("settings"))want.add("dismiss"); want.add("start"); if(exits)want.add("kill42");
 ok(test.H.events.equals(want));
 ok(test.H.intent.flags==7);
 String key=action.equals("guide")?"openTab":action.equals("settings")?"showOsd":action.equals("inputs")?"showInputs":"goHome";
 ok(test.H.intent.extras.size()==1);
 ok((action.equals("guide")?"livetv":Boolean.TRUE).equals(test.H.intent.extras.get(key)));
 }}
 PlayerActivity.current=null; HomeKeyService svc=new HomeKeyService();
 GlobalOsd.granted=true;test.H.events.clear();test.H.intent=null;RemoteActions.run(svc,"settings");
 ok(test.H.events.equals(java.util.Arrays.asList("osdtrue")));ok(test.H.intent==null);
 GlobalOsd.granted=false;test.H.events.clear();RemoteActions.run(svc,"settings");
 ok(test.H.events.equals(java.util.Arrays.asList("osdfalse")));ok(test.H.intent==null);
 GlobalOsd.granted=true;test.H.events.clear();RemoteActions.run(svc,"inputs");
 ok(test.H.events.equals(java.util.Arrays.asList("dismiss","start")));
 test.H.events.clear();RemoteActions.run(svc,"guide");
 ok(test.H.events.equals(java.util.Arrays.asList("dismiss","start","kill42")));
 test.H.events.clear();RemoteActions.run(c,"settings");
 ok(test.H.events.equals(java.util.Arrays.asList("osdtrue")));
 test.H.events.clear();test.H.fail=true;
 try{RemoteActions.run(c,"guide");throw new AssertionError("no exception");}catch(IllegalStateException expected){}
 ok(test.H.events.equals(java.util.Arrays.asList("dismiss","start")));
 test.H.fail=false;
 System.out.println(checks+" production routing/UID-PID handoff checks passed");
 }}"""
}
sources["com/android/cts/kitsunebihome/RemoteAppActions.java"] = 'package com.android.cts.kitsunebihome; final class RemoteAppActions { static String packageName(String a){return null;} static String label(android.content.Context c,String a){return "";} static android.content.Intent launchIntent(android.content.Context c,String a){return null;} static boolean launch(android.content.Context c,String a){return false;} }'
sources["android/view/KeyEvent.java"] = 'package android.view; public class KeyEvent {public static final int ACTION_UP=1,ACTION_DOWN=0,KEYCODE_GUIDE=172; public KeyEvent(int a,int k){} public int getAction(){return ACTION_UP;} public boolean isCanceled(){return false;}}'
sources["android/widget/Toast.java"] = 'package android.widget; public class Toast {public static final int LENGTH_SHORT=0; public static Toast makeText(android.content.Context c,String s,int t){return new Toast();} public void show(){}}'
sources[pkg+"/TabState.java"] = 'package com.android.cts.kitsunebihome; final class TabState {static boolean detectLiveTv(android.content.Context c){return true;}}'
sources[pkg+"/MainActivity.java"] = 'package com.android.cts.kitsunebihome; public class MainActivity extends android.app.Activity {static MainActivity foreground; public boolean isFinishing(){return false;} public boolean isDestroyed(){return false;} public boolean onKeyDown(int k,android.view.KeyEvent e){return true;}}'
with tempfile.TemporaryDirectory() as td:
    d=Path(td)
    for rel,content in sources.items():
        f=d/rel;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(content)
    (d/pkg/"RemoteControl.java").write_text("package com.android.cts.kitsunebihome; final class RemoteControl { static boolean allowed(String a){return false;} static boolean playerAvailable(android.content.Context c,String a){return false;} static boolean send(android.content.Context c,String a){return false;} }")
    for name in ["RemoteActions.java","PlayerKill.java"]:
        (d/pkg/name).write_text((repo/"src"/pkg/name).read_text())
    files=[str(f) for f in d.rglob("*.java")]
    subprocess.run(["javac","--release","8","-d",str(d/"cls")]+files,check=True)
    subprocess.run(["java","-cp",str(d/"cls"),"com.android.cts.kitsunebihome.HandoffTest"],check=True)
player=(repo/"src"/pkg/"PlayerActivity.java").read_text()
assert "static void stopCurrent(android.content.Context c) { PlayerKill.killRemote(c); }" in player
print("PlayerActivity stopCurrent delegates directly to tested process kill, no VLC teardown")
