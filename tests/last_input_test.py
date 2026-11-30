#!/usr/bin/env python3
"""JVM checks using real hint/profile code, bundled profiles, and Android input/pref doubles."""
from pathlib import Path
import subprocess
import tempfile

repo=Path(__file__).resolve().parents[1]
sdk=repo/"sdk/android-36/android.jar"
jsonjar="/usr/share/java/com.android.json.jar"
src=repo/"src/com/android/cts/kitsunebihome"
stubs={
"android/content/SharedPreferences.java":"""
package android.content;
public interface SharedPreferences {
  String getString(String k,String d);
  Editor edit();
  interface Editor { Editor putString(String k,String v); void apply(); }
}""",
"android/content/Context.java":"""
package android.content;
public class Context {
  public final Pref prefs; private final Pref settings; private final String assets;
  public Context(String path,String a) { prefs=new Pref(path); settings=new Pref(path+".settings"); assets=a; }
  public android.content.res.Resources getResources() { return null; }
  public String getPackageName() { return "com.android.cts.kitsunebihome"; }
  public android.graphics.drawable.Drawable getDrawable(int id) { return null; }
  public SharedPreferences getSharedPreferences(String s,int m) {
    if (s.equals("last_input")) return prefs;
    if (s.equals("k")) return settings;
    throw new AssertionError("preference namespace");
  }
  public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(assets); }
  public static final class Pref implements SharedPreferences,SharedPreferences.Editor {
    final java.util.Properties values=new java.util.Properties(); final String path; public int writes;
    Pref(String p) { path=p; try(java.io.InputStream in=new java.io.FileInputStream(p)) { values.load(in); } catch(java.io.IOException e) {} }
    public String getString(String k,String d) { return values.getProperty(k,d); }
    public SharedPreferences.Editor edit() { return this; }
    public SharedPreferences.Editor putString(String k,String v) { values.setProperty(k,v); return this; }
    public void apply() { writes++; try(java.io.OutputStream o=new java.io.FileOutputStream(path)) { values.store(o,""); } catch(java.io.IOException e) { throw new RuntimeException(e); } }
  }
}""",
"android/content/res/AssetManager.java":"""
package android.content.res;
public class AssetManager {
  final String path;
  public AssetManager(String p) { path=p; }
  public java.io.InputStream open(String s) throws java.io.IOException { return new java.io.FileInputStream(path+"/"+s); }
}""",
"android/view/InputDevice.java":"""
package android.view;
public class InputDevice {
  public static final int SOURCE_GAMEPAD=0x401,SOURCE_JOYSTICK=0x1000010,SOURCE_DPAD=0x201,
    SOURCE_KEYBOARD=0x101,SOURCE_TOUCHSCREEN=0x1002,SOURCE_STYLUS=0x4002,SOURCE_MOUSE=0x2002;
  final String name; final int vendor,sources; final boolean virtual;
  public InputDevice(String n,int v,int s,boolean virt) { name=n; vendor=v; sources=s; virtual=virt; }
  public String getName() { return name; }
  public int getVendorId() { return vendor; }
  public int getProductId() { return 0; }
  public int getSources() { return sources; }
  public boolean isVirtual() { return virtual; }
}""",
"android/view/InputEvent.java":"""
package android.view;
public class InputEvent {
  final InputDevice d; final int source,id; final long time;
  public InputEvent(InputDevice x,int s,int i,long t) { d=x;source=s;id=i;time=t; }
  public InputDevice getDevice() { return d; }
  public int getDeviceId() { return id; }
  public int getSource() { return source; }
  public long getEventTime() { return time; }
}""",
"android/view/KeyEvent.java":"""
package android.view;
public class KeyEvent extends InputEvent {
  public static final int KEYCODE_DPAD_UP=19,KEYCODE_DPAD_DOWN=20,KEYCODE_DPAD_LEFT=21,KEYCODE_DPAD_RIGHT=22,KEYCODE_DPAD_CENTER=23,
    KEYCODE_BUTTON_A=96,KEYCODE_BUTTON_B=97,KEYCODE_BUTTON_C=98,KEYCODE_BUTTON_X=99,KEYCODE_BUTTON_Y=100,KEYCODE_BUTTON_Z=101,
    KEYCODE_BUTTON_L1=102,KEYCODE_BUTTON_R1=103,KEYCODE_BUTTON_L2=104,KEYCODE_BUTTON_R2=105,KEYCODE_BUTTON_THUMBL=106,
    KEYCODE_BUTTON_THUMBR=107,KEYCODE_BUTTON_START=108,KEYCODE_BUTTON_SELECT=109,KEYCODE_BUTTON_MODE=110,
    KEYCODE_UNKNOWN=0,KEYCODE_HOME=3,KEYCODE_BACK=4,KEYCODE_CALL=5,KEYCODE_ENDCALL=6,KEYCODE_VOLUME_UP=24,KEYCODE_VOLUME_DOWN=25,KEYCODE_POWER=26,KEYCODE_CAMERA=27,KEYCODE_HEADSETHOOK=79,KEYCODE_FOCUS=80,KEYCODE_MENU=82,KEYCODE_NOTIFICATION=83,KEYCODE_SEARCH=84,
    KEYCODE_MEDIA_PLAY_PAUSE=85,KEYCODE_MEDIA_STOP=86,KEYCODE_MEDIA_NEXT=87,KEYCODE_MEDIA_PREVIOUS=88,KEYCODE_MEDIA_REWIND=89,KEYCODE_MEDIA_FAST_FORWARD=90,KEYCODE_MUTE=91,
    KEYCODE_SYSRQ=120,KEYCODE_MEDIA_PLAY=126,KEYCODE_MEDIA_PAUSE=127,KEYCODE_MEDIA_CLOSE=128,KEYCODE_MEDIA_EJECT=129,KEYCODE_MEDIA_RECORD=130,KEYCODE_VOLUME_MUTE=164,
    KEYCODE_APP_SWITCH=187,KEYCODE_LANGUAGE_SWITCH=204,KEYCODE_ASSIST=219,KEYCODE_BRIGHTNESS_DOWN=220,KEYCODE_BRIGHTNESS_UP=221,KEYCODE_SLEEP=223,KEYCODE_WAKEUP=224,KEYCODE_VOICE_ASSIST=231,KEYCODE_SOFT_SLEEP=276;
  final int code;
  /** Default is a genuine D-pad navigation key. */
  public KeyEvent(InputDevice x,int s,int id,long t) { this(x,s,id,t,KEYCODE_DPAD_CENTER); }
  public KeyEvent(InputDevice x,int s,int id,long t,int keyCode) { super(x,s,id,t); code=keyCode; }
  public int getKeyCode() { return code; }
  public static String keyCodeToString(int code) { return "KEYCODE_"+code; }
}""",
"android/view/MotionEvent.java":"""
package android.view;
public class MotionEvent extends InputEvent {
  public static final int ACTION_MASK=0xff,ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2;
  final int action;
  public MotionEvent(InputDevice x,int s,int id,long t) { this(x,s,id,t,ACTION_MOVE); }
  public MotionEvent(InputDevice x,int s,int id,long t,int a) { super(x,s,id,t); action=a; }
  public int getActionMasked() { return action&ACTION_MASK; }
}""",
"com/android/cts/kitsunebihome/MainActivity.java":"""
package com.android.cts.kitsunebihome;
public class MainActivity {
  static MainActivity foreground;
  Object hint = new Object(); int updates;
  public void runOnUiThread(Runnable r) { r.run(); }
  void updateHint() { updates++; }
}""",
"com/android/cts/kitsunebihome/LastInputTest.java":r"""
package com.android.cts.kitsunebihome;
import android.content.Context;
import android.view.*;
public class LastInputTest {
  static int checks; static long time;
  static void ok(boolean b) { checks++;if(!b)throw new AssertionError("check "+checks); }
  static void key(Context c,InputDevice d,int source) { LastInput.note(c,new KeyEvent(d,source,7,++time)); }
  static void motion(Context c,InputDevice d,int source) { LastInput.note(c,new MotionEvent(d,source,8,++time)); }
  public static void main(String[] args) {
    Context c=new Context(args[0],args[1]);
    if(args[2].equals("restore-fire")) {
      ok(LastInput.kind(c).equals("firetv"));
      ok(LastInput.hints(c).contains("Item options"));
      ok(!LastInput.hints(c).contains("(A)"));
      ok(c.prefs.writes==0); // Startup/recreate must read, never reset.
      System.out.println("Persisted Fire hints restored in a new JVM"); return;
    }
    if(args[2].equals("restore-touch")) {
      ok(LastInput.kind(c).equals("touch")); ok(LastInput.hints(c).isEmpty());
      ok(c.prefs.writes==0);
      System.out.println("Persisted touch hides hints in a new JVM"); return;
    }
    int gp=InputDevice.SOURCE_GAMEPAD, js=InputDevice.SOURCE_JOYSTICK, kb=InputDevice.SOURCE_KEYBOARD;
    InputDevice pad=new InputDevice("Xbox Wireless Controller",0,gp|js|kb,false);
    InputDevice fire=new InputDevice("Amazon Fire TV Remote",0x1949,gp|js|kb,false);
    InputDevice vendorFire=new InputDevice("Odd Bluetooth device",0x1949,gp,false);
    InputDevice onn=new InputDevice("Onn Google TV Remote G10",0,gp|kb,false);
    InputDevice unknown=new InputDevice("Strange remote",0,gp|kb,false);
    InputDevice keyboard=new InputDevice("USB Keyboard",0,kb,false);
    InputDevice touch=new InputDevice("Touch panel",0,InputDevice.SOURCE_TOUCHSCREEN,false);
    ok(LastInput.hints(c).isEmpty());
    MainActivity.foreground=new MainActivity();
    key(c,pad,gp); ok(LastInput.kind(c).equals("gamepad"));
    ok(LastInput.hints(c).contains("(A)") && !LastInput.hints(c).contains("⌂"));
    int writes=c.prefs.writes, updates=MainActivity.foreground.updates;
    key(c,pad,gp); motion(c,pad,js); key(c,pad,gp);
    ok(c.prefs.writes==writes && MainActivity.foreground.updates==updates);
    key(c,fire,kb); ok(LastInput.kind(c).equals("firetv")); ok(LastInput.device==fire && LastInput.deviceId==7);
    ok(LastInput.hints(c).contains("Item options")); ok(!LastInput.hints(c).contains("(A)"));
    key(c,vendorFire,gp); ok(LastInput.kind(c).equals("firetv")); // Vendor wins despite broad sources.
    key(c,onn,kb); ok(LastInput.kind(c).equals("googletv"));
    ok(LastInput.hints(c).contains("TV Live guide") && !LastInput.hints(c).contains("(A)"));
    // Manual Onn generation preference cannot override a different active device family.
    c.getSharedPreferences("k",0).edit().putString("remoteProfile","onn_old").apply();
    ok(LastInput.hints(c).equals(RemoteProfiles.hints(c,"onn_old")));
    key(c,fire,kb); ok(LastInput.hints(c).contains("Item options"));
    key(c,pad,gp); ok(LastInput.hints(c).contains("(A)"));
    key(c,unknown,kb); ok(LastInput.kind(c).equals("generic")); ok(!LastInput.hints(c).contains("(A)"));
    key(c,keyboard,kb); ok(LastInput.kind(c).equals("generic"));
    motion(c,pad,js); ok(LastInput.kind(c).equals("gamepad"));
    motion(c,touch,InputDevice.SOURCE_TOUCHSCREEN); ok(LastInput.kind(c).equals("touch"));
    ok(LastInput.hints(c).isEmpty());
    long old=time-1;
    LastInput.note(c,new KeyEvent(fire,kb,7,old)); ok(LastInput.kind(c).equals("touch")); // Delayed service duplicate.
    motion(c,touch,InputDevice.SOURCE_STYLUS); ok(LastInput.kind(c).equals("touch"));
    MainActivity.foreground=null; // Player/service updates persist without a visible Home.
    key(c,fire,kb); ok(LastInput.kind(c).equals("firetv"));
    ok(LastInput.hints(new Context(args[0],args[1])).contains("Item options"));
    if(args[2].equals("touch")) motion(c,touch,InputDevice.SOURCE_TOUCHSCREEN);
    System.out.println(checks+" last-input/profile/persistence checks passed");
  }
}"""
}
with tempfile.TemporaryDirectory() as d:
    tmp=Path(d); files=[]
    for name,text in stubs.items():
        p=tmp/name; p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);files.append(str(p))
    subprocess.run(["javac","--release","8","-cp",f"{sdk}:{jsonjar}","-d",d,*files,str(src/"LastInput.java"),str(src/"RemoteProfiles.java"),str(src/"ControllerHints.java")],check=True)
    cp=f"{d}:{jsonjar}:{sdk}"
    prefs=str(tmp/"prefs.properties")
    for phase in ("fire","restore-fire","touch","restore-touch"):
        subprocess.run(["java","-cp",cp,"com.android.cts.kitsunebihome.LastInputTest",prefs,str(repo/"assets"),phase],check=True)
        if phase=="restore-fire": Path(prefs).unlink()

for name in ("MainActivity","PlayerActivity","RemoteButtonsActivity","PermActivity"):
    text=(src/f"{name}.java").read_text()
    for hook in ("dispatchKeyEvent","dispatchGenericMotionEvent","dispatchTouchEvent"):
        # Activity overrides have two-space indentation; nested widget shells have four.
        chunk=text.split(f"\n  @Override public boolean {hook}(",1)[1].split("}",1)[0]
        assert "LastInput.note(this," in chunk,(name,hook)
service=(src/"HomeKeyService.java").read_text()
chunk=service.split("boolean onKeyEvent(",1)[1]
assert chunk.index("LastInput.note")<chunk.index("learnedTail.consume")
assert "getDeviceIds()" not in (src/"MainActivity.java").read_text()
assert "getDeviceIds()" not in (src/"RemoteProfiles.java").read_text()
print("All activity input paths and accessibility pre-consumption hook verified; no connected-device scans")
