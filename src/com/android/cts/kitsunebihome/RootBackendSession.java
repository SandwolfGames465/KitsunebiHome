package com.android.cts.kitsunebihome;

import com.topjohnwu.superuser.Shell;

/** Loaded only by the explicit Root method. No global shell, preheat, detection or sh fallback. */
final class RootBackendSession implements BackendSessions.Transport {
  private final Shell shell;
  private volatile boolean closed;
  private RootBackendSession(Shell s) { shell=s; }
  static RootBackendSession openExplicitly() {
    Shell s=Shell.Builder.create().setCommands("su").setTimeout(10).build();
    if(!s.isRoot() || !s.isAlive()) {
      try { s.close(); } catch(java.io.IOException ignored) {}
      throw new SecurityException("Root authorization unavailable");
    }
    return new RootBackendSession(s);
  }
  java.util.concurrent.Future<Shell.Result> startTyped(BackendOperations.Request request,
      BackendOperationTarget target) {
    if(!valid()||target==null||target.hosting!=BackendOperationTarget.Hosting.OWN_PROCESS)
      throw new SecurityException("Explicit root session and own app target required");
    StringBuilder command=new StringBuilder();
    for(String arg:request.argvForVerifiedTarget(target)){
      if(command.length()>0)command.append(' ');
      command.append("'").append(arg.replace("'", "'\"'\"'")).append("'");
    }
    // Fixed typed argv only. No .to() means libsu does not collect command output.
    return shell.newJob().add(command.toString()).enqueue();
  }
  public int uid() { if(!valid())throw new IllegalStateException("Session closed"); return 0; }
  public boolean valid() { return !closed && shell.isAlive() && shell.isRoot(); }
  public void close() {
    closed=true;
    try { shell.close(); } catch(java.io.IOException ignored) {}
  }
}
