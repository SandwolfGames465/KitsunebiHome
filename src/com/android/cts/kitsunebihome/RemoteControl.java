package com.android.cts.kitsunebihome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import java.io.*;

/** Private service-to-player control. Signature permission, package-scoped, fixed action allowlist, never launches the player. */
final class RemoteControl {
  private RemoteControl() {}
  static final String PERMISSION = "com.android.cts.kitsunebihome.permission.REMOTE_CONTROL";
  static final String BROADCAST = "com.android.cts.kitsunebihome.action.PLAYER_CONTROL";
  static final String EXTRA = "action";
  static final String[] ALLOWED = {"channel_up", "channel_down", "info", "play_pause", "rewind", "fast_forward", "unblank"};
  private static final String MARKER = "player_control.txt";

  /** Process lookups, replaceable in tests. */
  interface Proc { String cmdline(int pid) throws IOException; int uid(int pid) throws IOException; int myUid(); int myPid(); }
  static Proc proc = new Proc() {
    public String cmdline(int pid) throws IOException {
      BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/" + pid + "/cmdline"), "UTF-8"));
      try { return r.readLine(); } finally { r.close(); }
    }
    public int uid(int pid) throws IOException {
      try { return android.system.Os.stat("/proc/" + pid).st_uid; } catch (android.system.ErrnoException e) { throw new IOException(e.getMessage()); }
    }
    public int myUid() { return android.os.Process.myUid(); }
    public int myPid() { return android.os.Process.myPid(); }
  };

  static boolean allowed(String a) { if (a != null) for (String s : ALLOWED) if (s.equals(a)) return true; return false; }
  static boolean needsLive(String a) { return "channel_up".equals(a) || "channel_down".equals(a); }

  static String markerText(int pid, boolean live) { return pid + " " + (live ? "1" : "0"); }
  /** Returns {pid, live}; live must be exactly 0 or 1. Null when malformed. */
  static int[] parseMarker(String t) {
    if (t == null) return null;
    String[] p = t.trim().split(" ");
    if (p.length != 2) return null;
    try {
      int pid = Integer.parseInt(p[0]);
      if (pid <= 0) return null;
      if (p[1].equals("1")) return new int[] {pid, 1};
      if (p[1].equals("0")) return new int[] {pid, 0};
    } catch (NumberFormatException e) {}
    return null;
  }
  private static final String BLANK = "player_blank.txt";
  private static File blankFile(Context c) { return new File(c.getFilesDir(), BLANK); }
  /** Player side: mark or clear the blank screen state (atomic, same pid rules as the control marker). */
  static void setBlank(Context c, boolean on) {
    if (!on) { deleteBlankOwned(c); return; }
    File dst = blankFile(c), tmp = new File(c.getFilesDir(), BLANK + ".tmp");
    try {
      FileOutputStream o = new FileOutputStream(tmp);
      try { o.write(Integer.toString(proc.myPid()).getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
      if (!tmp.renameTo(dst)) tmp.delete();
    } catch (IOException e) { tmp.delete(); }
  }
  /** Deletes the blank marker only when it names this process, never another pid's. */
  static void deleteBlankOwned(Context c) {
    String t = read(blankFile(c));
    if (t == null) return;
    try { if (Integer.parseInt(t.trim()) != proc.myPid()) return; } catch (NumberFormatException e) { }
    blankFile(c).delete();
  }
  /** Before a hard kill: drop the markers this process owns so no stale blank or control state survives. */
  static void clearOwned(Context c) {
    deleteBlankOwned(c);
    int[] m = parseMarker(read(marker(c)));
    if (m != null && m[0] == proc.myPid()) marker(c).delete();
  }
  /** Service side: true only while a live player process of this UID owns the blank marker. */
  static boolean blankActive(Context c) {
    String t = read(blankFile(c));
    if (t == null) return false;
    int pid;
    try { pid = Integer.parseInt(t.trim()); } catch (NumberFormatException e) { return false; }
    if (pid <= 0) return false;
    int[] cm = parseMarker(read(marker(c)));
    if (cm == null || cm[0] != pid) return false;
    return playerAvailable(c, "unblank");
  }
  private static File marker(Context c) { return new File(c.getFilesDir(), MARKER); }
  private static String read(File f) {
    try {
      FileInputStream in = new FileInputStream(f);
      try { byte[] b = new byte[64]; int n = in.read(b); return n > 0 ? new String(b, 0, n, "UTF-8") : null; } finally { in.close(); }
    } catch (IOException e) { return null; } catch (SecurityException e) { return null; }
  }
  /** True only while the marker's pid is a process of this UID named exactly "<pkg>:player". */
  static boolean playerAvailable(Context c, String action) {
    int[] m = parseMarker(read(marker(c)));
    if (m == null) return false;
    if (needsLive(action) && m[1] != 1) return false;
    try {
      if (proc.uid(m[0]) != proc.myUid()) return false;
      String name = proc.cmdline(m[0]);
      if (name == null) return false;
      int z = name.indexOf((char) 0); if (z >= 0) name = name.substring(0, z);
      return PlayerKill.isPlayerProcess(name, c.getPackageName());
    } catch (IOException e) { return false; } catch (SecurityException e) { return false; }
  }
  static boolean send(Context c, String action) {
    if (!allowed(action) || !playerAvailable(c, action)) return false;
    c.sendBroadcast(new Intent(BROADCAST).setPackage(c.getPackageName()).putExtra(EXTRA, action), PERMISSION);
    return true;
  }
  interface Target { boolean live(); boolean blank(); void run(String action); }
  static boolean handle(Intent i, Target t) {
    if (i == null || t == null || !BROADCAST.equals(i.getAction())) return false;
    String a = i.getStringExtra(EXTRA);
    if (!allowed(a) || (needsLive(a) && !t.live())) return false;
    // While blank, ANY private command only restores the screen. Never zap or pause behind the black cover.
    if (t.blank()) { t.run("unblank"); return true; }
    t.run(a); return true;
  }
  static void register(Context c, BroadcastReceiver r, Handler h, boolean live) {
    IntentFilter f = new IntentFilter(BROADCAST);
    if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, PERMISSION, h, Context.RECEIVER_NOT_EXPORTED);
    else c.registerReceiver(r, f, PERMISSION, h);
    deleteBlankOwned(c);
    writeMarker(c, markerText(proc.myPid(), live));
  }
  /** Temp file then rename, so readers never see a partial marker. */
  static void writeMarker(Context c, String text) {
    File dst = marker(c), tmp = new File(c.getFilesDir(), MARKER + ".tmp");
    try {
      FileOutputStream o = new FileOutputStream(tmp);
      try { o.write(text.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
      if (!tmp.renameTo(dst)) tmp.delete();
    } catch (IOException e) { tmp.delete(); }
  }
  /** Removes the marker only when it still names this process. */
  static void unregister(Context c, BroadcastReceiver r) {
    try { c.unregisterReceiver(r); } catch (RuntimeException e) {}
    int[] m = parseMarker(read(marker(c)));
    if (m != null && m[0] == proc.myPid()) { marker(c).delete(); deleteBlankOwned(c); }
  }
}
