package com.android.cts.kitsunebihome;

import android.content.Context;

/** Hard-kills the dedicated :player process. Fails closed: never kills any other process. */
final class PlayerKill {
  private PlayerKill() {}
  static boolean isPlayerProcess(String name, String pkg) {
    return name != null && pkg != null && name.equals(pkg + ":player");
  }
  static String processName(Context c) {
    try {
      if (android.os.Build.VERSION.SDK_INT >= 28) return android.app.Application.getProcessName();
      java.io.FileInputStream in = new java.io.FileInputStream("/proc/self/cmdline");
      try {
        byte[] b = new byte[256]; int n = in.read(b); if (n <= 0) return null;
        int e = 0; while (e < n && b[e] != 0) e++;
        return new String(b, 0, e, "UTF-8");
      } finally { in.close(); }
    } catch (Throwable t) { return null; }
  }
  interface Sys { String processName(); String pkg(); int myPid(); void kill(int pid); }
  static Sys sys(final Context c) {
    return new Sys() {
      public String processName() { return PlayerKill.processName(c); }
      public String pkg() { return c.getPackageName(); }
      public int myPid() { return android.os.Process.myPid(); }
      public void kill(int pid) { android.os.Process.killProcess(pid); }
    };
  }
  /** Immediate. Kills self only inside the exact pkg:player process; otherwise does nothing and returns false. */
  static boolean kill(Sys s) {
    if (!isPlayerProcess(s.processName(), s.pkg())) return false;
    s.kill(s.myPid());
    return true;
  }
  /** Picks the exact pkg:player pid owned by uid, never the caller. Returns -1 if none. */
  static int pickPid(String[] names, int[] pids, int[] uids, String pkg, int myUid, int callerPid) {
    for (int i = 0; i < names.length; i++)
      if (isPlayerProcess(names[i], pkg) && uids[i] == myUid && pids[i] != callerPid && pids[i] > 0) return pids[i];
    return -1;
  }
  /** From any process (main service/activity): hard-kills the player process directly. No IPC to the player. */
  static boolean killRemote(Context c) {
    try {
      if (isPlayerProcess(processName(c), c.getPackageName())) { android.os.Process.killProcess(android.os.Process.myPid()); return true; }
      android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
      java.util.List<android.app.ActivityManager.RunningAppProcessInfo> l = am.getRunningAppProcesses();
      if (l == null) return false;
      String[] n = new String[l.size()]; int[] p = new int[n.length], u = new int[n.length];
      for (int i = 0; i < n.length; i++) { n[i] = l.get(i).processName; p[i] = l.get(i).pid; u[i] = l.get(i).uid; }
      int pid = pickPid(n, p, u, c.getPackageName(), android.os.Process.myUid(), android.os.Process.myPid());
      if (pid < 0) return false;
      android.os.Process.killProcess(pid); return true;
    } catch (Throwable t) { return false; }
  }
}
