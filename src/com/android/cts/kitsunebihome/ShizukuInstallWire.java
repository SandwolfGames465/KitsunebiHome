package com.android.cts.kitsunebihome;

import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import java.io.Closeable;
import java.io.IOException;

/** Typed install IPC framing only. Does not authorize, bind, execute or reserve an install. */
final class ShizukuInstallWire {
    static final String DESCRIPTOR="com.android.cts.kitsunebihome.install.v1";
    static final int MAX_REQUEST_BYTES=512;
    private ShizukuInstallWire(){}
    static final class Request implements Closeable {
        final UpdaterShell.Operation operation;
        final ParcelFileDescriptor input;
        Request(UpdaterShell.Operation op,ParcelFileDescriptor fd){
            if(op==null)throw new IllegalArgumentException("Operation required");
            UpdaterShell.Operation.decode(op.wireId(),op.size,op.session);
            if((op.kind==UpdaterShell.Kind.WRITE)!=(fd!=null))
                throw new IllegalArgumentException("Only WRITE owns an input descriptor");
            operation=op;input=fd;
        }
        public void close()throws IOException{if(input!=null)input.close();}
    }
    static void writeRequest(Parcel data,Request request){
        if(data==null||request==null)throw new IllegalArgumentException();
        UpdaterShell.Operation op=request.operation;
        data.writeInterfaceToken(DESCRIPTOR);
        data.writeInt(op.wireId());data.writeLong(op.size);data.writeInt(op.session);
        data.writeInt(request.input==null?0:1);
        if(request.input!=null)request.input.writeToParcel(data,0);
        if(data.dataSize()>MAX_REQUEST_BYTES)throw new IllegalArgumentException("Oversized install request");
    }
    /** Caller UID and host identity checks must precede decoding at the eventual service boundary. */
    static Request readRequest(Parcel data)throws IOException{
        if(data==null||data.dataSize()>MAX_REQUEST_BYTES)throw new IllegalArgumentException("Oversized install request");
        ParcelFileDescriptor fd=null;
        try{
            data.enforceInterface(DESCRIPTOR);
            UpdaterShell.Operation op=UpdaterShell.Operation.decode(data.readInt(),data.readLong(),data.readInt());
            int present=data.readInt();
            if(present!=0&&present!=1)throw new IllegalArgumentException("Invalid descriptor marker");
            if(present==1)fd=ParcelFileDescriptor.CREATOR.createFromParcel(data);
            if(data.dataAvail()!=0)throw new IllegalArgumentException("Trailing install bytes");
            Request request=new Request(op,fd);fd=null;return request;
        }finally{if(fd!=null)fd.close();}
    }
}
