package com.android.cts.kitsunebihome;

import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;
import java.io.IOException;

/** Own-app-only typed install boundary, hosted only by the verified Shizuku UserService. */
final class ShizukuInstallBinder extends Binder {
    static final int EXECUTE=FIRST_CALL_TRANSACTION+2,CANCEL=FIRST_CALL_TRANSACTION+3;
    interface Caller {int uid();}
    private final BackendOperationTarget target;
    private final ShizukuInstallEndpoint endpoint;
    private final int owner;
    private final Caller caller;
    ShizukuInstallBinder(BackendOperationTarget t,ShizukuInstallEndpoint e){
        if(t==null||e==null||!e.boundTo(t))throw new SecurityException("Verified matching install host required");
        target=t;endpoint=e;owner=t.appUid;caller=new Caller(){public int uid(){return Binder.getCallingUid();}};
    }
    /** Own-process test seam, never a privileged host binding. */
    ShizukuInstallBinder(int uid,ShizukuInstallEndpoint e,Caller c){
        if(uid!=android.os.Process.myUid()||e==null||c==null)throw new IllegalArgumentException();
        target=null;endpoint=e;owner=uid;caller=c;
    }
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code!=EXECUTE&&code!=CANCEL)return super.onTransact(code,data,reply,flags);
        if(target!=null&&!target.executionIdentityMatches()){endpoint.close();throw new SecurityException("Install host identity changed");}
        if(caller.uid()!=owner)throw new SecurityException("Own app UID required");
        if((flags&FLAG_ONEWAY)!=0||reply==null)throw new IllegalArgumentException("Synchronous install reply required");
        if(code==CANCEL){
            if(data.dataSize()>ShizukuInstallWire.MAX_REQUEST_BYTES)throw new IllegalArgumentException();
            data.enforceInterface(ShizukuInstallWire.DESCRIPTOR);
            if(data.dataAvail()!=0)throw new IllegalArgumentException("Trailing install cancel bytes");
            endpoint.close();reply.writeNoException();return true;
        }
        try(ShizukuInstallWire.Request request=ShizukuInstallWire.readRequest(data)){
            UpdaterShell.Reply result=endpoint.execute(request);
            byte[] out=result.output.getBytes("UTF-8");
            if(out.length>BackendOperations.MAX_OUTPUT_BYTES){out=new byte[0];result=new UpdaterShell.Reply("",false);}
            BackendOperationWire.writeReply(reply,new BackendOperations.Reply(
                result.completed?BackendOperations.Outcome.COMPLETED:BackendOperations.Outcome.DISCONNECTED_UNKNOWN,
                true,result.completed?Integer.valueOf(0):null,out));
            return true;
        }catch(IOException malformed){throw new IllegalArgumentException("Invalid install descriptor",malformed);}
    }
}
