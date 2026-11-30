#!/usr/bin/env python3
"""JVM tests for CaptionController, PlayerOk routing and SignalInfo (pure classes, no Android stubs)."""
import subprocess, tempfile
from pathlib import Path
src = Path(__file__).resolve().parents[1] / "src/com/android/cts/kitsunebihome"
T = """package com.android.cts.kitsunebihome;
public class T { static int n; static void ok(boolean b, String m) { n++; if (!b) throw new AssertionError(m); }
 public static void main(String[] a) {
  final boolean[] on = {false};
  CaptionController c = new CaptionController(new CaptionController.Store() { public boolean get() { return on[0]; } public void set(boolean v) { on[0] = v; } });
  final int[] cur = {-1}; final int[][] ids = {{}};
  c.attach(new CaptionController.Port() { public int[] ids() { return ids[0]; } public String[] names() { String[] s = new String[ids[0].length]; for (int i = 0; i < s.length; i++) s[i] = "L" + ids[0][i]; return s; }
    public int current() { return cur[0]; } public boolean select(int id) { cur[0] = id; return true; } });
  ok(!c.enabled(), "default off"); ok(c.trackCount() == 0, "no tracks");
  ids[0] = new int[]{5}; c.apply(); ok(cur[0] == -1, "off keeps no track");
  c.toggle(); ok(on[0], "toggled on"); c.apply(); ok(cur[0] == 5, "selects single track");
  ids[0] = new int[]{5, 9}; ok(c.multiple(), "multiple");
  c.pick(1); ok(cur[0] == 9, "pick");
  c.toggle(); ok(!on[0] && cur[0] == -1, "off disables track");
  ok(c.toggleKey(true, 0), "key first"); ok(!c.toggleKey(true, 1), "repeat ignored");
  ok(PlayerOk.MENU_LABELS.length == 3 && PlayerOk.MENU_LABELS[0].equals("CC") && PlayerOk.MENU_LABELS[1].equals("Signal Info") && PlayerOk.MENU_LABELS[2].equals("Blank Screen"), "labels");
  ok(PlayerOk.route(true, true, false, true, false, 0) == PlayerOk.RETRY, "retry beats menu");
  ok(PlayerOk.route(false, true, false, false, false, 0) == PlayerOk.INFO, "first ok info");
  ok(PlayerOk.route(false, true, false, true, false, 0) == PlayerOk.MENU, "second ok menu");
  ok(PlayerOk.route(false, true, false, true, true, 0) == PlayerOk.SELECT, "select");
  ok(PlayerOk.route(false, true, true, true, false, 0) == PlayerOk.COMMIT, "digits commit");
  SignalInfo.In in = new SignalInfo.In();
  String all = String.join("|", SignalInfo.lines(in));
  ok(all.contains(SignalInfo.NA), "unknown shows Unavailable");
  ok(!all.contains("http") && !all.toLowerCase().contains("dbm"), "no urls or rf");
  ok(SignalInfo.rate(0, 0, 0, 0) < 0, "bad interval unknown");
  System.out.println("ok " + n);
 } }"""
with tempfile.TemporaryDirectory() as d:
    Path(d, "T.java").write_text(T)
    Path(d, "android/view").mkdir(parents=True)
    Path(d, "android/view/KeyEvent.java").write_text("package android.view; public class KeyEvent { public static final int KEYCODE_DPAD_CENTER=23, KEYCODE_ENTER=66, KEYCODE_NUMPAD_ENTER=160, KEYCODE_BUTTON_A=96; }")
    files = [str(src / f) for f in ("CaptionController.java", "PlayerOk.java", "SignalInfo.java")]
    subprocess.check_call(["javac", "--release", "17", "-d", d, "-Xlint:none", d + "/T.java", d + "/android/view/KeyEvent.java"] + files)
    print(subprocess.check_output(["java", "-Xmx512m", "-cp", d, "com.android.cts.kitsunebihome.T"], text=True))
