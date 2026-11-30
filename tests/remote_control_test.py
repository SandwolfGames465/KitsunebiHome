#!/usr/bin/env python3
"""JVM tests for the private service-to-player control and cross-process RemoteMap freshness. Stub Android classes, not device tests."""
import os, subprocess, tempfile
from pathlib import Path
repo = Path(__file__).resolve().parents[1]
jar = os.environ.get("ANDROID_JSON_JAR", "/usr/share/java/com.android.json.jar")
src = repo / "src/com/android/cts/kitsunebihome"
stubs = {
"android/content/Context.java": """package android.content;
public class Context { public static final int RECEIVER_NOT_EXPORTED = 4;
  public java.io.File dir; public String pkg = "p.k"; public Intent sent; public String sentPerm; public String regPerm; public int regFlags = -1;
  public java.io.File getFilesDir() { return dir; } public String getPackageName() { return pkg; }
  public void sendBroadcast(Intent i, String perm) { sent = i; sentPerm = perm; }
  public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, String perm, android.os.Handler h) { regPerm = perm; return null; }
  public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, String perm, android.os.Handler h, int flags) { regPerm = perm; regFlags = flags; return null; }
  public void unregisterReceiver(BroadcastReceiver r) {} public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(); } }""",
"android/content/res/AssetManager.java": """package android.content.res; public class AssetManager { public java.io.InputStream open(String s) { return new java.io.ByteArrayInputStream("{}".getBytes()); } }""",
"android/content/BroadcastReceiver.java": "package android.content; public class BroadcastReceiver {}",
"android/content/IntentFilter.java": "package android.content; public class IntentFilter { public IntentFilter(String a) {} }",
"android/content/Intent.java": """package android.content; public class Intent { String a, pkg; java.util.Map<String,String> x = new java.util.HashMap<String,String>();
  public Intent(String a) { this.a = a; } public String getAction() { return a; } public String getPackage() { return pkg; }
  public Intent setPackage(String p) { pkg = p; return this; } public Intent putExtra(String k, String v) { x.put(k, v); return this; } public String getStringExtra(String k) { return x.get(k); } }""",
"android/os/Handler.java": "package android.os; public class Handler {}",
"android/os/Process.java": "package android.os; public class Process { public static int myPid() { return 4242; } public static int myUid() { return 10001; } }",
"android/os/Build.java": "package android.os; public class Build { public static class VERSION { public static int SDK_INT = 33; } }",
"android/app/Application.java": "package android.app; public class Application { public static String getProcessName() { return \"p.k:player\"; } }",
"android/system/Os.java": "package android.system; public class Os { public static StructStat stat(String p) throws ErrnoException { return new StructStat(); } }",
"android/system/StructStat.java": "package android.system; public class StructStat { public int st_uid; }",
"android/system/ErrnoException.java": "package android.system; public class ErrnoException extends Exception { public String getMessage() { return \"e\"; } }",
"android/view/KeyEvent.java": """package android.view; public class KeyEvent { public static final int KEYCODE_UNKNOWN = 0; public int code, scan, dev;
  public KeyEvent(int c, int s, int d) { code = c; scan = s; dev = d; } public int getKeyCode() { return code; } public int getScanCode() { return scan; } public int getDeviceId() { return dev; }
  public InputDevice getDevice() { return null; } public static String keyCodeToString(int k) { return "K" + k; } }""",
"android/view/InputDevice.java": "package android.view; public class InputDevice { public String getName() { return \"\"; } public String getDescriptor() { return \"\"; } }",
"com/android/cts/kitsunebihome/PlayerKill.java": "package com.android.cts.kitsunebihome; final class PlayerKill { static boolean isPlayerProcess(String n, String p) { return n != null && n.equals(p + \":player\"); } }",
"T.java": """import android.content.*;
public class T { static int n; static void ok(boolean b, String m) { n++; if (!b) throw new AssertionError(m); }
 public static void main(String[] a) throws Exception {
  java.io.File d = java.nio.file.Files.createTempDirectory("rc").toFile();
  Class<?> rc = Class.forName("com.android.cts.kitsunebihome.RemoteControl");
  java.lang.reflect.Method al = rc.getDeclaredMethod("allowed", String.class); al.setAccessible(true);
  for (String s : new String[] {"channel_up","channel_down","info","play_pause","rewind","fast_forward"}) ok((Boolean) al.invoke(null, s), s);
  for (String s : new String[] {"home","system","options","power","", null, "Info"}) ok(!(Boolean) al.invoke(null, s), "deny " + s);
  java.lang.reflect.Method pm = rc.getDeclaredMethod("parseMarker", String.class); pm.setAccessible(true);
  ok(((int[]) pm.invoke(null, "123 1"))[0] == 123, "marker"); ok(pm.invoke(null, "x 1") == null, "bad"); ok(pm.invoke(null, "-1 1") == null, "neg"); ok(pm.invoke(null, "1") == null, "short"); ok(pm.invoke(null, "5 7") == null, "live 7"); ok(pm.invoke(null, "5 true") == null, "live word"); ok(pm.invoke(null, (String) null) == null, "null");
  Context c = new Context(); c.dir = d;
  java.lang.reflect.Method pa = rc.getDeclaredMethod("playerAvailable", Context.class, String.class); pa.setAccessible(true);
  ok(!(Boolean) pa.invoke(null, c, "info"), "no marker means unavailable");
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "999999999 1".getBytes());
  ok(!(Boolean) pa.invoke(null, c, "info"), "dead pid unavailable");
  final int[] uid = {10001}; final String[] cmd = {"p.k:player"};
  Class<?> pc = Class.forName("com.android.cts.kitsunebihome.RemoteControl$Proc");
  Object fake = java.lang.reflect.Proxy.newProxyInstance(pc.getClassLoader(), new Class<?>[] {pc}, (p, m, x) -> { switch (m.getName()) { case "uid": return uid[0]; case "myUid": return 10001; case "myPid": return 4242; default: if (cmd[0] == null) throw new java.io.IOException("gone"); return cmd[0] + "\0extra"; } });
  java.lang.reflect.Field pf = rc.getDeclaredField("proc"); pf.setAccessible(true); pf.set(null, fake);
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "77 1".getBytes());
  ok((Boolean) pa.invoke(null, c, "info"), "same uid exact name available");
  uid[0] = 10002; ok(!(Boolean) pa.invoke(null, c, "info"), "other uid rejected"); uid[0] = 10001;
  cmd[0] = "p.k"; ok(!(Boolean) pa.invoke(null, c, "info"), "main process name rejected");
  cmd[0] = "p.k:playerx"; ok(!(Boolean) pa.invoke(null, c, "info"), "prefix name rejected");
  cmd[0] = null; ok(!(Boolean) pa.invoke(null, c, "info"), "io error rejected"); cmd[0] = "p.k:player";
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "77 0".getBytes());
  ok((Boolean) pa.invoke(null, c, "info") && !(Boolean) pa.invoke(null, c, "channel_up"), "non-live blocks channel only");
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "77 2".getBytes());
  ok(!(Boolean) pa.invoke(null, c, "info"), "live flag other than 0/1 rejected");
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "77 1".getBytes());
  java.lang.reflect.Method snd = rc.getDeclaredMethod("send", Context.class, String.class); snd.setAccessible(true);
  ok((Boolean) snd.invoke(null, c, "info") && c.sent != null && "p.k".equals(c.sent.getPackage()) && "com.android.cts.kitsunebihome.permission.REMOTE_CONTROL".equals(c.sentPerm), "send scoped + permission"); c.sent = null;
  ok(!(Boolean) snd.invoke(null, c, "home") && c.sent == null, "no send for non allowlisted");
  uid[0] = 5; ok(!(Boolean) snd.invoke(null, c, "info") && c.sent == null, "no send for foreign uid"); uid[0] = 10001;
  java.lang.reflect.Method hd = rc.getDeclaredMethod("handle", Intent.class, Class.forName("com.android.cts.kitsunebihome.RemoteControl$Target")); hd.setAccessible(true);
  final String[] ran = new String[1]; final boolean[] live = {false};
  Class<?> tc = Class.forName("com.android.cts.kitsunebihome.RemoteControl$Target");
  final boolean[] blanked = {false};
  Object t = java.lang.reflect.Proxy.newProxyInstance(tc.getClassLoader(), new Class<?>[] {tc}, (p, m, x) -> { if (m.getName().equals("live")) return live[0]; if (m.getName().equals("blank")) return blanked[0]; ran[0] = (String) x[0]; return null; });
  Intent good = new Intent("com.android.cts.kitsunebihome.action.PLAYER_CONTROL").putExtra("action", "info");
  ok((Boolean) hd.invoke(null, good, t) && "info".equals(ran[0]), "handle info");
  blanked[0] = true; ran[0] = null; ok((Boolean) hd.invoke(null, good, t) && "unblank".equals(ran[0]), "blank: info only restores"); 
  Intent ub = new Intent("com.android.cts.kitsunebihome.action.PLAYER_CONTROL"); ub.putExtra("action", "unblank");
  ok((Boolean) hd.invoke(null, ub, t) && "unblank".equals(ran[0]), "blank: unblank restores only"); blanked[0] = false;
  ran[0] = null; ok(!(Boolean) hd.invoke(null, new Intent("com.android.cts.kitsunebihome.action.PLAYER_CONTROL").putExtra("action", "home"), t) && ran[0] == null, "reject home");
  ok(!(Boolean) hd.invoke(null, new Intent("other").putExtra("action", "info"), t), "reject wrong action");
  ok(!(Boolean) hd.invoke(null, new Intent("com.android.cts.kitsunebihome.action.PLAYER_CONTROL").putExtra("action", "channel_up"), t) && ran[0] == null, "channel needs live");
  live[0] = true; ok((Boolean) hd.invoke(null, new Intent("com.android.cts.kitsunebihome.action.PLAYER_CONTROL").putExtra("action", "channel_up"), t), "channel live");
  java.lang.reflect.Method reg = rc.getDeclaredMethod("register", Context.class, BroadcastReceiver.class, android.os.Handler.class, boolean.class); reg.setAccessible(true);
  reg.invoke(null, c, new BroadcastReceiver(), new android.os.Handler(), true);
  ok("com.android.cts.kitsunebihome.permission.REMOTE_CONTROL".equals(c.regPerm) && c.regFlags == 4, "perm + not exported on 33");
  ok(new String(java.nio.file.Files.readAllBytes(new java.io.File(d, "player_control.txt").toPath())).equals("4242 1"), "marker written");
  java.lang.reflect.Method un = rc.getDeclaredMethod("unregister", Context.class, BroadcastReceiver.class); un.setAccessible(true);
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "9999 1".getBytes());
  un.invoke(null, c, new BroadcastReceiver()); ok(new java.io.File(d, "player_control.txt").exists(), "old activity cannot clear newer marker");
  java.nio.file.Files.write(new java.io.File(d, "player_control.txt").toPath(), "4242 1".getBytes());
  un.invoke(null, c, new BroadcastReceiver()); ok(!new java.io.File(d, "player_control.txt").exists(), "owner clears marker");
  ok(!new java.io.File(d, "player_control.txt.tmp").exists(), "no temp left");
  android.os.Build.VERSION.SDK_INT = 26; c.regFlags = -1; reg.invoke(null, c, new BroadcastReceiver(), new android.os.Handler(), false);
  ok(c.regFlags == -1 && c.regPerm != null, "legacy still permission protected");
  // RemoteMap: a write from another process is seen on the next dispatch
  Class<?> rm = Class.forName("com.android.cts.kitsunebihome.RemoteMap");
  java.lang.reflect.Method af = rm.getDeclaredMethod("actionFor", Context.class, android.view.KeyEvent.class); af.setAccessible(true);
  ok(af.invoke(null, c, new android.view.KeyEvent(172, 0, 1)) == null, "guide off by default");
  java.nio.file.Files.write(new java.io.File(d, "remote_profiles.json").toPath(), "{\\"keymap\\":{\\"guide\\":{\\"enabled\\":true,\\"code\\":172,\\"action\\":\\"guide\\"}}}".getBytes());
  ok("guide".equals(af.invoke(null, c, new android.view.KeyEvent(172, 0, 1))), "fresh file read after external write");
  java.nio.file.Files.write(new java.io.File(d, "remote_profiles.json").toPath(), "{\\"keymap\\":{\\"inputs\\":{\\"enabled\\":true,\\"code\\":0,\\"scanCode\\":77,\\"deviceId\\":5,\\"action\\":\\"inputs\\"}}}".getBytes());
  ok("inputs".equals(af.invoke(null, c, new android.view.KeyEvent(0, 77, 5))), "unknown code 0 matches scan+device");
  ok(af.invoke(null, c, new android.view.KeyEvent(0, 77, 6)) == null, "other device ignored");
  System.out.println("remote control checks pass " + n);
 } }"""}
with tempfile.TemporaryDirectory() as d:
    for k, v in stubs.items():
        p = Path(d) / "stubs" / k; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(v)
    files = [str(Path(d)/"stubs"/k) for k in stubs] + [str(src/f) for f in ("RemoteControl.java","RemoteMap.java")]
    out = Path(d) / "o"; out.mkdir()
    subprocess.run(["javac","-J-Xmx256m","--release","17","-nowarn","-cp",jar,"-d",str(out)]+files, check=True)
    subprocess.run(["java","-Xmx256m","-cp",f"{out}:{jar}","T"], check=True)
