package com.android.cts.kitsunebihome;

/** Independent, unwired foundation. No persisted mode, migration, UI or provider fallback. */
final class BackendSessions implements java.io.Closeable {
  enum Provider { NONE, ROOT, SHIZUKU }
  enum Status { READY, UNAVAILABLE, DENIED, UNSUPPORTED, CLOSED }
  enum Capability { IDENTITY }
  interface Transport extends java.io.Closeable {
    int uid();
    boolean valid();
    void close();
  }
  interface Factory {
    Transport openRoot();
    Transport openAuthorizedShizuku();
  }
  static final class Snapshot {
    final Provider provider;
    final Status status;
    final int uid;
    Snapshot(Provider p, Status s, int u) { provider=p; status=s; uid=u; }
    boolean supports(Capability c) { return status==Status.READY && c==Capability.IDENTITY; }
  }
  private final Factory factory;
  private Transport transport;
  private Provider provider=Provider.NONE;
  private Status status=Status.UNAVAILABLE;
  BackendSessions(Factory f) { if(f==null)throw new NullPointerException(); factory=f; }

  /** Explicit Root action only. Construction/status never starts or probes root. Worker thread. */
  synchronized Snapshot authorizeRootExplicitly() {
    reset();
    provider=Provider.ROOT;
    try {
      transport=factory.openRoot();
      if(transport==null || !transport.valid() || transport.uid()!=0) {
        dispose(); status=Status.DENIED;
      } else status=Status.READY;
    } catch(RuntimeException e) { dispose(); status=Status.UNAVAILABLE; }
    return snapshot();
  }
  /** Uses an already granted authorization only. Never requests permission or initializes Sui. */
  synchronized Snapshot connectAuthorizedShizuku() {
    reset();
    provider=Provider.SHIZUKU;
    try {
      transport=factory.openAuthorizedShizuku();
      if(transport==null) status=Status.UNAVAILABLE;
      else if(!transport.valid() || (transport.uid()!=0 && transport.uid()!=2000)) {
        dispose(); status=Status.DENIED;
      } else status=Status.READY;
    } catch(UnsupportedOperationException e) { dispose(); status=Status.UNSUPPORTED; }
      catch(SecurityException e) { dispose(); status=Status.DENIED; }
      catch(RuntimeException e) { dispose(); status=Status.UNAVAILABLE; }
    return snapshot();
  }
  synchronized Snapshot snapshot() {
    if(status==Status.READY) {
      try {
        if(transport==null || !transport.valid()) { dispose(); status=Status.UNAVAILABLE; }
      } catch(RuntimeException e) { dispose(); status=Status.UNAVAILABLE; }
    }
    int uid=-1;
    if(status==Status.READY) {
      try { uid=transport.uid(); }
      catch(RuntimeException e) { dispose(); status=Status.UNAVAILABLE; }
    }
    return new Snapshot(provider,status,uid);
  }
  private void dispose() {
    Transport old=transport; transport=null;
    if(old!=null)try { old.close(); } catch(RuntimeException ignored) {}
  }
  private void reset() { dispose(); provider=Provider.NONE; status=Status.UNAVAILABLE; }
  public synchronized void close() { reset(); status=Status.CLOSED; }
}
