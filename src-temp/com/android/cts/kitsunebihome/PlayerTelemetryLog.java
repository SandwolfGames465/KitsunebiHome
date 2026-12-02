package com.android.cts.kitsunebihome;

/** TEMP test builds only. JNI symbols exist in the native library only when FULL_VLC_TEST is defined. */
final class PlayerTelemetryLog {
  static void diagnosticsConfigure(long session,long remaining) { if(PlayerLog.available)nativeDiagnosticsConfigure(session,remaining); }
  static String diagnosticsSnapshot() { return PlayerLog.available?nativeDiagnosticsSnapshot():"Native VLC diagnostics unavailable"; }
  static void fullConfigure(long session,long until){if(PlayerLog.available)nativeFullConfigure(session,until);}
  static void fullEvent(boolean tune,String value){if(PlayerLog.available)nativeFullEvent(tune,value.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
  static byte[] fullDrain(long session){return PlayerLog.available?nativeFullDrain(session):null;}
  private static native void nativeFullConfigure(long session,long until);
  private static native void nativeFullEvent(boolean tune,byte[] value);
  private static native byte[] nativeFullDrain(long session);
  private static native void nativeDiagnosticsConfigure(long session,long remaining);
  private static native String nativeDiagnosticsSnapshot();
}
