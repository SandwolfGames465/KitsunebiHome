package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;
import java.util.EnumSet;

/** Shizuku v13 Context-only UserService. Not an Android manifest component. */
public final class ShizukuOperationService extends Binder {
    static final int DESTROY=16777115;
    private final BackendOperationTarget target;
    private final BackendOperationEndpoint endpoint;
    private final BackendOperationBinder operations;
    private final ShizukuInstallEndpoint installer;
    private final ShizukuInstallBinder installs;

    public ShizukuOperationService(Context context){
        if(android.os.Build.VERSION.SDK_INT<24)throw new UnsupportedOperationException();
        target=BackendOperationTarget.privilegedService(context,BackendOperationTarget.Hosting.SHIZUKU);
        // Supported typed command mechanisms, not a claim that the device will grant any request.
        endpoint=new BackendOperationEndpoint(new BackendOperations.Capabilities(EnumSet.of(
                BackendOperations.Capability.GRANT_OWN_PERMISSION,
                BackendOperations.Capability.SET_OWN_APPOP,
                BackendOperations.Capability.REBOOT)),target);
        operations=new BackendOperationBinder(target,endpoint);
        installer=new ShizukuInstallEndpoint(target);
        installs=new ShizukuInstallBinder(target,installer);
        attachInterface(null,BackendOperationWire.DESCRIPTOR);
    }
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code==DESTROY){
            if(!target.executionIdentityMatches()||Binder.getCallingUid()!=target.executionUid)
                throw new SecurityException("Shizuku host required for teardown");
            endpoint.close();installer.close();
            if(reply!=null)reply.writeNoException();
            // This constructor cannot be used in the ordinary app process.
            android.os.Process.killProcess(android.os.Process.myPid());
            return true;
        }
        if(code==BackendOperationBinder.EXECUTE||code==BackendOperationBinder.CANCEL)
            return operations.onTransact(code,data,reply,flags);
        if(code==ShizukuInstallBinder.EXECUTE||code==ShizukuInstallBinder.CANCEL)
            return installs.onTransact(code,data,reply,flags);
        return super.onTransact(code,data,reply,flags);
    }
}
