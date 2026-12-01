package com.android.cts.kitsunebihome;

import android.util.Log;

/** Native VLC callback, without subprocesses or reading other apps' logs. */
final class PlayerLog {
  static boolean available;
  static {
    try { System.loadLibrary("kitsunebiplayer"); available = true; }
    catch (LinkageError e) { Log.w("KitsunebiPlayer", "Native log bridge unavailable; VLC uses its default log tag"); }
  }
  static void attach(long instance) { if (available) nativeAttach(instance); }
  static void detach(long instance) { if (available) nativeDetach(instance); }
  static void clear() { if (available) nativeClear(); }
  static String lastError() { return available ? nativeLastError() : ""; }
  static String recent() { return available ? nativeRecentLog() : "Native VLC log capture unavailable"; }
  static void diagnosticsConfigure(long session,long remaining) { if(available)nativeDiagnosticsConfigure(session,remaining); }
  static String diagnosticsSnapshot() { return available?nativeDiagnosticsSnapshot():"Native VLC diagnostics unavailable"; }
  private static native void nativeDiagnosticsConfigure(long session,long remaining);
  private static native String nativeDiagnosticsSnapshot();
  private static native String nativeRecentLog();
  private static native void nativeAttach(long instance);
  private static native void nativeDetach(long instance);
  private static native void nativeClear();
  private static native String nativeLastError();
}
