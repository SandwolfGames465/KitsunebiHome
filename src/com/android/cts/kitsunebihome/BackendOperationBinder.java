package com.android.cts.kitsunebihome;

import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;

/** Unexported same-app-process-identity Binder endpoint. Not yet a privileged UserService.
 * Guard prevents hosting with shell/root UID until verified target-app binding is implemented. */
final class BackendOperationBinder extends Binder {
    static final int EXECUTE=FIRST_CALL_TRANSACTION;
    static final int CANCEL=FIRST_CALL_TRANSACTION+1;
    interface Caller {int uid();}
    private final int ownerUid;
    private final BackendOperationEndpoint endpoint;
    private final Caller caller;
    BackendOperationBinder(BackendOperationEndpoint e){
        this(android.os.Process.myUid(),e,new Caller(){public int uid(){return Binder.getCallingUid();}});
    }
    BackendOperationBinder(int uid,BackendOperationEndpoint e,Caller c){
        if(uid!=android.os.Process.myUid()||e==null||c==null)throw new IllegalArgumentException("Own process only");
        ownerUid=uid;endpoint=e;caller=c;
        attachInterface(null,BackendOperationWire.DESCRIPTOR);
    }
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code!=EXECUTE&&code!=CANCEL)return super.onTransact(code,data,reply,flags);
        if(caller.uid()!=ownerUid)throw new SecurityException("Own app UID required");
        if((flags&FLAG_ONEWAY)!=0||reply==null)throw new IllegalArgumentException("Synchronous bounded reply required");
        if(code==CANCEL){
            if(data.dataSize()>BackendOperationWire.MAX_REQUEST_BYTES)throw new IllegalArgumentException();
            data.enforceInterface(BackendOperationWire.DESCRIPTOR);
            if(data.dataAvail()!=0)throw new IllegalArgumentException("Trailing cancel bytes");
            endpoint.close();reply.writeNoException();return true;
        }
        BackendOperations.Request request=BackendOperationWire.readRequest(data);
        BackendOperationWire.writeReply(reply,endpoint.execute(request));
        return true;
    }
}
