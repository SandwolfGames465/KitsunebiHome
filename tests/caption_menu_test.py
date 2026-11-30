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
  final int[] cur = {-1}; final CaptionController.Track[][] tr = {{}};
  c.attach(new CaptionController.Port() { public CaptionController.Track[] tracks() { return tr[0]; }
    public int current() { return cur[0]; } public boolean select(int id) { cur[0] = id; return true; } });
  ok(!c.enabled(), "default off"); ok(c.trackCount() == 0, "no tracks");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "")}; c.apply(); ok(cur[0] == -1, "off keeps no track");
  c.toggle(); ok(on[0], "toggled on"); c.apply(); ok(cur[0] == 5, "selects single track");
  String steady = c.diagnostics(); for (int i=0;i<100;i++) c.apply(); ok(steady.equals(c.diagnostics()), "same native selected id never reselects on polls/events");
  cur[0] = -1; c.apply(); ok(cur[0] == 5 && !steady.equals(c.diagnostics()), "reattach native deselection reapplies without stale suppression");
  c.reset(); cur[0] = -1; c.apply(); ok(cur[0] == 5, "new media identical id reapplies");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "English"), new CaptionController.Track(9, "English")}; ok(c.multiple(), "multiple");
  String[] sh = c.beginPick(); ok(sh.length == 2 && sh[0].equals("English"), "picker snapshot");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(9, "English"), new CaptionController.Track(5, "English")};
  ok(c.pickDisplayed(1) && cur[0] == 9, "duplicate names reordered: row 1 is still displayed id 9");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "English")}; c.beginPick(); tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "Other")};
  ok(!c.pickDisplayed(0), "changed name rejected");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "English"), new CaptionController.Track(9, "English")}; c.beginPick(); tr[0] = new CaptionController.Track[0];
  ok(!c.pickDisplayed(1), "removed track rejected"); ok(!c.pickDisplayed(7), "oob rejected");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "English"), new CaptionController.Track(9, "English")}; c.beginPick(); c.pickDisplayed(0); ok(cur[0] == 5, "pick 5");
  c.reset(); tr[0] = new CaptionController.Track[]{new CaptionController.Track(9, "Fr")}; c.apply(); ok(cur[0] == 9, "reset forgets pick, selects first");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(-1, "Disable"), new CaptionController.Track(4, "")}; ok(c.trackCount() == 1 && c.trackNames()[0].equals("Track 4"), "disable filtered, fallback label");
  tr[0] = new CaptionController.Track[]{new CaptionController.Track(5, "English"), new CaptionController.Track(9, "English")};
  c.toggle(); ok(!on[0] && cur[0] == -1, "off disables track");
  ok(c.toggleKey(true, 0), "key first"); ok(!c.toggleKey(true, 1), "repeat ignored");
  ok(PlayerOk.route(true, true, true, true, false, 0) == PlayerOk.RETRY, "retry beats digits");
  ok(PlayerOk.isOk(android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) && PlayerOk.isOk(android.view.KeyEvent.KEYCODE_BUTTON_A), "ok keys");
  ok(!CaptionStyleMap.options(1f, false, 0, false, 0, false, 0, false, 0).toString().contains("scale"), "scale 1 emits nothing");
  ok(CaptionStyleMap.textScalePercent(0.99f) == 99 && CaptionStyleMap.textScalePercent(1.01f) == 101 && CaptionStyleMap.textScalePercent(1f) == 0 && CaptionStyleMap.textScalePercent(100f) == 500 && CaptionStyleMap.textScalePercent(Float.NaN) == 0, "scale trend");
  ok(String.join("|", CaptionStyleMap.options(1f, false, 0, false, 0, true, 0, false, 0)).contains("shadow-opacity=0"), "edge none clears shadow");
  ok(String.join("|", CaptionStyleMap.options(1f, false, 0, false, 0, true, 1, false, 0)).contains("shadow-opacity=0"), "outline clears shadow");
  ok(String.join("|", CaptionStyleMap.options(1f, false, 0, false, 0, true, 2, true, 0xff112233)).contains("outline-thickness=0"), "shadow clears outline");
  ok(CaptionStyleMap.options(1f, false, 0, false, 0, false, 1, false, 0).isEmpty(), "no edge type set: nothing");
  SignalInfo.In bi = new SignalInfo.In(); bi.bufferReportedPct = 40; bi.health = 0.9; bi.measuredBps = Double.NaN;
  String bs = String.join("|", SignalInfo.lines(bi)); ok(bs.contains("40% (reported)") && bs.contains("Poor"), "reported label and health");
  ok(!bs.contains("NaN"), "NaN rejected");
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
    files = [str(src / f) for f in ("CaptionController.java", "PlayerOk.java", "SignalInfo.java", "CaptionStyleMap.java")]
    subprocess.check_call(["javac", "--release", "17", "-d", d, "-Xlint:none", d + "/T.java", d + "/android/view/KeyEvent.java"] + files)
    print(subprocess.check_output(["java", "-Xmx512m", "-cp", d, "com.android.cts.kitsunebihome.T"], text=True))
