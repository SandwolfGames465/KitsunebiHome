#!/usr/bin/env python3
"""JVM regression tests with input-device/context doubles (not device tests).
Set ANDROID_JSON_JAR to the jar from Debian/Ubuntu libandroid-json-java.
"""
import os
from pathlib import Path
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[1]
jar = os.environ.get("ANDROID_JSON_JAR", "/usr/share/java/com.android.json.jar")
sources = {
"android/content/res/AssetManager.java": """
package android.content.res;
public class AssetManager {
  public java.io.InputStream open(String s) throws java.io.IOException {
    return new java.io.ByteArrayInputStream("{}".getBytes("UTF-8"));
  }
}""",
"android/content/Context.java": """
package android.content;
public class Context {
  private final java.io.File files;
  public Context(java.io.File f) { files = f; }
  public java.io.File getFilesDir() { return files; }
  public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(); }
}""",
"android/view/InputDevice.java": """
package android.view;
public class InputDevice {
  private final String name, descriptor;
  public InputDevice(String n, String d) { name=n; descriptor=d; }
  public String getName() { return name; }
  public String getDescriptor() { return descriptor; }
}""",
"android/view/KeyEvent.java": """
package android.view;
public class KeyEvent {
  public static final int KEYCODE_UNKNOWN=0, ACTION_DOWN=0, ACTION_UP=1;
  private final int key, scan, device, action;
  private final long time;
  private final InputDevice input;
  public KeyEvent(int k,int s,int d,int a,long t,InputDevice i) {
    key=k; scan=s; device=d; action=a; time=t; input=i;
  }
  public int getKeyCode() { return key; }
  public int getScanCode() { return scan; }
  public int getDeviceId() { return device; }
  public InputDevice getDevice() { return input; }
  public int getAction() { return action; }
  public long getDownTime() { return time; }
  public static String keyCodeToString(int k) { return "KEYCODE_"+k; }
}""",
"com/android/cts/kitsunebihome/RemoteLearningTest.java": """
package com.android.cts.kitsunebihome;
import android.content.Context;
import android.view.*;
public class RemoteLearningTest {
  static int checks;
  static final InputDevice A = new InputDevice("Remote A", "descriptor-A");
  static final InputDevice B = new InputDevice("Remote B", "descriptor-B");
  static KeyEvent e(int key,int scan,int id,int action,long time,InputDevice d) {
    return new KeyEvent(key,scan,id,action,time,d);
  }
  static void ok(boolean b) { checks++; if(!b) throw new AssertionError("check "+checks); }
  public static void main(String[] args) {
    Context c = new Context(new java.io.File(args[0]));
    // Defaults and off-by-default keys from the three requested remotes.
    ok(RemoteMap.NAMES.length == RemoteMap.LABELS.length);
    ok(RemoteMap.NAMES.length == RemoteMap.DEF_ACTION.length);
    ok(!RemoteMap.enabled(c,"inputs") && !RemoteMap.configured(c,"inputs"));
    ok(RemoteMap.actionFor(c,e(178,0,5,0,1,A)) == null);
    ok("options".equals(RemoteMap.actionFor(c,e(82,0,5,0,1,A))));
    ok("settings".equals(RemoteMap.action(c,"settings")));
    ok("channel_up".equals(RemoteMap.actionFor(c,e(166,0,5,0,1,A))));
    ok("channel_down".equals(RemoteMap.actionFor(c,e(167,0,5,0,1,A))));
    ok("guide".equals(RemoteMap.actionFor(c,e(170,0,5,0,1,A))));
    ok(!RemoteMap.enabled(c,"free_tv") && "system".equals(RemoteMap.action(c,"free_tv")));
    for (String app : new String[]{"youtube","netflix","disney","paramount"})
      ok(!RemoteMap.enabled(c,app) && "system".equals(RemoteMap.action(c,app)));
    // Input can be learned without implicitly enabling it.
    ok(RemoteMap.learn(c,"inputs",e(178,0,5,0,1,A)));
    ok(!RemoteMap.enabled(c,"inputs"));
    RemoteMap.setEnabled(c,"inputs",true);
    ok("inputs".equals(RemoteMap.actionFor(c,e(178,0,5,0,1,A))));
    RemoteMap.setEnabled(c,"inputs",false);
    // Back is learnable, not a reserved cancellation key.
    ok(RemoteMap.learn(c,"back",e(4,0,5,0,1,A)));
    RemoteMap.setAction(c,"back","info"); RemoteMap.setEnabled(c,"back",true);
    ok("info".equals(RemoteMap.actionFor(c,e(4,0,5,0,1,A))));
    RemoteMap.setEnabled(c,"back",false);
    // App shortcuts only intercept after the user chooses an action and enables.
    ok(RemoteMap.learn(c,"youtube",e(289,0,5,0,1,A)));
    RemoteMap.setEnabled(c,"youtube",true);
    ok(RemoteMap.actionFor(c,e(289,0,5,0,1,A)) == null);
    RemoteMap.setAction(c,"youtube","guide");
    ok("guide".equals(RemoteMap.actionFor(c,e(289,0,5,0,1,A))));
    RemoteMap.setAction(c,"youtube","unrecognized");
    ok("guide".equals(RemoteMap.action(c,"youtube")));
    RemoteMap.cache = null;
    ok("guide".equals(RemoteMap.actionFor(c,e(289,0,5,0,1,A))));
    RemoteMap.setEnabled(c,"youtube",false);
    KeyEvent unknown = e(0,701,5,0,1,A);
    ok(RemoteMap.learn(c,"mouse",unknown));
    ok(RemoteMap.configured(c,"mouse"));
    ok(!RemoteMap.enabled(c,"mouse"));
    RemoteMap.setEnabled(c,"mouse",true);
    ok("mouse".equals(RemoteMap.actionFor(c,unknown)));
    ok(RemoteMap.actionFor(c,e(0,701,6,0,1,B)) == null);
    ok(RemoteMap.actionFor(c,e(0,702,5,0,1,A)) == null);
    ok(RemoteMap.actionFor(c,e(83,701,5,0,1,A)) == null);
    // Reconnecting changes deviceId, not its stable descriptor.
    ok("mouse".equals(RemoteMap.actionFor(c,e(0,701,99,0,1,A))));
    RemoteMap.cache=null; // Verify JSON reload retains scan/device metadata.
    ok("mouse".equals(RemoteMap.actionFor(c,unknown)));
    RemoteMap.setEnabled(c,"mouse",false);
    RemoteMap.setEnabled(c,"mouse",true);
    ok("mouse".equals(RemoteMap.actionFor(c,unknown)));
    ok(RemoteMap.describe(c,"mouse").contains("701"));
    ok(RemoteMap.describe(c,"mouse").contains("Remote A"));
    // Same scan code on a different device is a separate mapping.
    ok(RemoteMap.learn(c,"guide",e(0,701,6,0,1,B)));
    ok(RemoteMap.enabled(c,"mouse"));
    RemoteMap.setEnabled(c,"guide",true);
    ok("guide".equals(RemoteMap.actionFor(c,e(0,701,6,0,1,B))));
    // A duplicate disables the prior mapping without discarding its metadata.
    ok(RemoteMap.learn(c,"settings",unknown));
    ok(!RemoteMap.enabled(c,"mouse"));
    ok(RemoteMap.configured(c,"mouse"));
    // Default HOME is also disabled if its key is reassigned.
    ok(RemoteMap.learn(c,"guide",e(3,102,5,0,1,A)));
    ok(!RemoteMap.enabled(c,"home"));
    RemoteMap.setEnabled(c,"guide",true);
    ok("guide".equals(RemoteMap.actionFor(c,e(3,0,8,1,1,B))));
    ok(!RemoteMap.learn(c,"mouse",e(0,0,5,0,1,A)));
    // Missing device objects fall back to captured ID; name handles missing descriptors.
    ok(RemoteMap.learn(c,"mouse",e(0,800,15,0,1,null)));
    RemoteMap.setEnabled(c,"mouse",true);
    ok("mouse".equals(RemoteMap.actionFor(c,e(0,800,15,0,1,null))));
    ok(RemoteMap.actionFor(c,e(0,800,16,0,1,null)) == null);
    InputDevice nameOnly = new InputDevice("Named remote","");
    ok(RemoteMap.learn(c,"mouse",e(0,801,15,0,1,nameOnly)));
    ok("mouse".equals(RemoteMap.actionFor(c,e(0,801,20,0,1,nameOnly))));
    // Reset clears scan-code identity.
    RemoteMap.set(c,"settings",false,83);
    ok(RemoteMap.entry(c,"settings").optInt("scanCode",0)==0);
    RemoteMap.setEnabled(c,"settings",true);
    ok("settings".equals(RemoteMap.actionFor(c,e(83,0,8,0,1,B))));
    // One-shot service-to-screen handoff and cancellation.
    final int[] calls={0};
    RemoteLearning.begin(new RemoteLearning.Listener() {
      public void captured(KeyEvent k) { calls[0]++; ok(k.getScanCode()==701); }
    });
    ok(RemoteLearning.active());
    RemoteLearning.capture(unknown);
    ok(!RemoteLearning.active() && calls[0]==1);
    RemoteLearning.capture(unknown);
    ok(calls[0]==1);
    RemoteLearning.begin(new RemoteLearning.Listener() {
      public void captured(KeyEvent k) { throw new AssertionError("cancel failed"); }
    });
    RemoteLearning.cancel(); RemoteLearning.capture(unknown);
    ok(!RemoteLearning.active());
    // Learning consumes only the captured press's repeats and release.
    RemoteLearning.KeyTail tail = new RemoteLearning.KeyTail();
    tail.remember(unknown);
    ok(tail.consume(unknown));
    ok(!tail.consume(e(0,701,6,1,1,B)));
    ok(!tail.consume(e(0,701,5,1,2,A)));
    ok(tail.consume(e(0,701,5,1,1,A)));
    ok(!tail.consume(e(0,701,5,1,1,A)));
    System.out.println(checks+" remote-learning regression checks passed");
  }
}"""
}
sources["com/android/cts/kitsunebihome/RemoteAppActions.java"] = 'package com.android.cts.kitsunebihome; final class RemoteAppActions { static String packageName(String a){return null;} static String label(android.content.Context c,String a){return "";} }'
with tempfile.TemporaryDirectory() as d:
    tmp = Path(d)
    for name, text in sources.items():
        f = tmp / name
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text)
    package = "com/android/cts/kitsunebihome"
    for name in ("RemoteMap.java", "RemoteLearning.java"):
        (tmp / package / name).write_text((repo / "src" / package / name).read_text())
    out = tmp / "classes"
    out.mkdir()
    subprocess.run(["javac", "--release", "8", "-cp", jar, "-d", str(out),
                    *map(str, tmp.rglob("*.java"))], check=True)
    files = tmp / "files"
    files.mkdir()
    subprocess.run(["java", "-cp", str(out) + ":" + jar,
                    "com.android.cts.kitsunebihome.RemoteLearningTest", str(files)], check=True)
