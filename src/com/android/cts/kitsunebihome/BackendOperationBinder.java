package com.android.cts.kitsunebihome;

import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;

/** Unexported Binder endpoint. Privileged hosts require the same locally verified target
 * object that owns the endpoint. No package/user input is accepted through Binder. */
final class BackendOperationBinder extends Binder {
    static final int EXECUTE=FIRST_CALL_TRANSACTION;
    static final int CANCEL=FIRST_CALL_TRANSACTION+1;
    interface Caller {int uid();}
    private final int ownerUid;
    private final BackendOperationEndpoint endpoint;
    private final Caller caller;
    private final BackendOperationTarget target;
    BackendOperationBinder(BackendOperationEndpoint e){
        this(android.os.Process.myUid(),e,new Caller(){public int uid(){return Binder.getCallingUid();}});
    }
    BackendOperationBinder(int uid,BackendOperationEndpoint e,Caller c){
        if(uid!=android.os.Process.myUid()||e==null||c==null)throw new IllegalArgumentException("Own process only");
        ownerUid=uid;endpoint=e;caller=c;target=null;
        attachInterface(null,BackendOperationWire.DESCRIPTOR);
    }
    BackendOperationBinder(BackendOperationTarget t,BackendOperationEndpoint e){
        if(t==null||e==null||!e.boundTo(t))throw new SecurityException("Matching verified endpoint target required");
        ownerUid=t.appUid;endpoint=e;target=t;
        caller=new Caller(){public int uid(){return Binder.getCallingUid();}};
        attachInterface(null,BackendOperationWire.DESCRIPTOR);
    }
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code!=EXECUTE&&code!=CANCEL)return super.onTransact(code,data,reply,flags);
        if(target!=null&&!target.executionIdentityMatches()){endpoint.close();throw new SecurityException("Host identity changed");}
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
