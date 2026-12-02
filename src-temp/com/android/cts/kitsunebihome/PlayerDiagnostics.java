package com.android.cts.kitsunebihome;

import android.os.*;

/** Private same-UID Binder. Remote calls execute on a Binder worker, not playback's UI.
 * No handlers, preferences, files, polling or Choreographer are constructed here. */
final class PlayerDiagnostics extends Binder {
  private static final String NAME="com.android.cts.kitsunebihome.PlaybackDiagnostics";
  private static final int CONFIG=IBinder.FIRST_CALL_TRANSACTION, SNAPSHOT=CONFIG+1, STOP=CONFIG+2;
  private final android.content.Context context;
  PlayerDiagnostics(android.content.Context c){context=c.getApplicationContext();}
  @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags) throws RemoteException {
    if(Binder.getCallingUid()!=android.os.Process.myUid())throw new SecurityException();
    in.enforceInterface(NAME);
    if(code==STOP){LauncherProbe.vlcConfigure(context,0,0,true);PlayerTelemetryLog.diagnosticsConfigure(0,0);SurfaceProbe.configureObservations(0,0);return true;}
    if(code==CONFIG) {
      long session=in.readLong(),remaining=in.readLong();
      LauncherProbe.vlcConfigure(context,session,remaining, false);
      PlayerTelemetryLog.diagnosticsConfigure(session,remaining);SurfaceProbe.configureObservations(session,remaining);
      out.writeNoException();return true;
    }
    if(code==SNAPSHOT) {
      out.writeNoException();out.writeString(PlayerTelemetryLog.diagnosticsSnapshot()+"\n"+SurfaceProbe.observationSnapshot());return true;
    }
    return super.onTransact(code,in,out,flags);
  }
  static void disable(IBinder owner) {
    if(owner==null)return;
    Parcel in=Parcel.obtain();
    try {in.writeInterfaceToken(NAME);owner.transact(STOP,in,null,IBinder.FLAG_ONEWAY);}
    catch(RemoteException|RuntimeException unavailable){}
    finally{in.recycle();}
  }
  static String request(IBinder owner,long session,long remaining,boolean snapshot) {
    if(owner==null)return "";
    Parcel in=Parcel.obtain(),out=Parcel.obtain();
    try {
      in.writeInterfaceToken(NAME);
      if(!snapshot){in.writeLong(session);in.writeLong(remaining);}
      if(!owner.transact(snapshot?SNAPSHOT:CONFIG,in,out,0))return "";
      out.readException();return snapshot?out.readString():"";
    }catch(RemoteException|RuntimeException unavailable){return "";}
    finally{in.recycle();out.recycle();}
  }
}
