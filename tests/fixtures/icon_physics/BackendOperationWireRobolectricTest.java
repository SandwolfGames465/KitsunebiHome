package com.android.cts.kitsunebihome;

import android.os.Parcel;
import java.io.*;
import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendOperationWireRobolectricTest {
    private BackendOperations.Request roundtrip(BackendOperations.Request r){
        Parcel p=Parcel.obtain();
        try{BackendOperationWire.writeRequest(p,r);assertTrue(p.dataSize()<=512);p.setDataPosition(0);return BackendOperationWire.readRequest(p);}
        finally{p.recycle();}
    }
    @Test public void requestRoundtripsExactAllowlist(){
        for(BackendOperations.Permission x:BackendOperations.Permission.values())assertEquals(x,roundtrip(BackendOperations.grant(x)).permission);
        for(BackendOperations.AppOp x:BackendOperations.AppOp.values())assertEquals(x,roundtrip(BackendOperations.allow(x)).appOp);
        assertEquals(BackendOperations.Kind.REBOOT,roundtrip(BackendOperations.reboot()).kind);
    }
    @Test(expected=IllegalArgumentException.class) public void unknownPermissionRejected(){
        Parcel p=Parcel.obtain();try{p.writeInterfaceToken(BackendOperationWire.DESCRIPTOR);p.writeInt(1);p.writeInt(1);p.writeInt(999);p.setDataPosition(0);BackendOperationWire.readRequest(p);}finally{p.recycle();}
    }
    @Test(expected=IllegalArgumentException.class) public void trailingRequestRejected(){
        Parcel p=Parcel.obtain();try{BackendOperationWire.writeRequest(p,BackendOperations.reboot());p.writeInt(7);p.setDataPosition(0);BackendOperationWire.readRequest(p);}finally{p.recycle();}
    }
    @Test(expected=IllegalArgumentException.class) public void oversizedRequestRejectedBeforeDecode(){
        Parcel p=Parcel.obtain();try{p.writeByteArray(new byte[1024]);p.setDataPosition(0);BackendOperationWire.readRequest(p);}finally{p.recycle();}
    }
    @Test(expected=SecurityException.class) public void wrongDescriptorRejected(){
        Parcel p=Parcel.obtain();try{p.writeInterfaceToken("wrong");p.writeInt(1);p.writeInt(3);p.writeInt(0);p.setDataPosition(0);BackendOperationWire.readRequest(p);}finally{p.recycle();}
    }
    @Test public void maximumReplyRoundtrips(){
        Parcel p=Parcel.obtain();try{
            byte[] bytes=new byte[BackendOperations.MAX_OUTPUT_BYTES];bytes[bytes.length-1]=11;
            BackendOperationWire.writeReply(p,new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,bytes));
            assertTrue(p.dataSize()<=BackendOperationWire.MAX_REPLY_BYTES);p.setDataPosition(0);
            BackendOperations.Reply r=BackendOperationWire.readReply(p);assertTrue(r.commandSucceeded());assertArrayEquals(bytes,r.output());
        }finally{p.recycle();}
    }
    @Test public void unknownReplyRoundtripsWithoutTerminalExit(){
        Parcel p=Parcel.obtain();try{
            BackendOperationWire.writeReply(p,new BackendOperations.Reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,true,null,new byte[0]));
            p.setDataPosition(0);BackendOperations.Reply r=BackendOperationWire.readReply(p);
            assertTrue(r.requiresReconciliation());assertNull(r.exitCode);
        }finally{p.recycle();}
    }
    @Test(expected=IllegalArgumentException.class) public void maliciousArrayPrefixRejectedBeforeAllocation(){
        Parcel p=Parcel.obtain();try{
            p.writeNoException();p.writeInt(1);p.writeInt(1);p.writeInt(1);p.writeInt(1);p.writeInt(0);
            p.writeInt(8);p.writeInt(Integer.MAX_VALUE);p.setDataPosition(0);BackendOperationWire.readReply(p);
        }finally{p.recycle();}
    }
    @Test(expected=IllegalArgumentException.class) public void trailingReplyRejected(){
        Parcel p=Parcel.obtain();try{
            BackendOperationWire.writeReply(p,new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[0]));
            p.writeInt(9);p.setDataPosition(0);BackendOperationWire.readReply(p);
        }finally{p.recycle();}
    }
    private BackendOperationEndpoint endpoint(final AtomicInteger calls){
        return new BackendOperationEndpoint(new BackendOperations.Capabilities(EnumSet.allOf(BackendOperations.Capability.class)),
            new BackendOperationEndpoint.ProcessFactory(){public Process start(BackendOperations.Request r){
                calls.incrementAndGet();
                return new Process(){
                    public InputStream getInputStream(){return new ByteArrayInputStream(new byte[0]);}
                    public InputStream getErrorStream(){return new ByteArrayInputStream(new byte[0]);}
                    public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
                    public int waitFor(){return 0;}public int exitValue(){return 0;}public void destroy(){}
                };
            }},new BackendOperationEndpoint.Deadline(){public long milliseconds(BackendOperations.Request r){return 1000;}});
    }
    @Test public void ownUidBinderExecutesTypedRequest()throws Exception{
        AtomicInteger calls=new AtomicInteger();try(BackendOperationEndpoint endpoint=endpoint(calls)){
            BackendOperationBinder b=new BackendOperationBinder(android.os.Process.myUid(),endpoint,
                new BackendOperationBinder.Caller(){public int uid(){return android.os.Process.myUid();}});
            Parcel data=Parcel.obtain(),reply=Parcel.obtain();try{
                BackendOperationWire.writeRequest(data,BackendOperations.reboot());data.setDataPosition(0);
                assertTrue(b.onTransact(BackendOperationBinder.EXECUTE,data,reply,0));reply.setDataPosition(0);
                assertTrue(BackendOperationWire.readReply(reply).commandSucceeded());assertEquals(1,calls.get());
            }finally{data.recycle();reply.recycle();}
        }
    }
    @Test public void foreignUidRejectedBeforeDispatch()throws Exception{
        AtomicInteger calls=new AtomicInteger();try(BackendOperationEndpoint endpoint=endpoint(calls)){
            BackendOperationBinder b=new BackendOperationBinder(android.os.Process.myUid(),endpoint,
                new BackendOperationBinder.Caller(){public int uid(){return android.os.Process.myUid()+1;}});
            Parcel data=Parcel.obtain(),reply=Parcel.obtain();try{
                BackendOperationWire.writeRequest(data,BackendOperations.reboot());data.setDataPosition(0);
                try{b.onTransact(BackendOperationBinder.EXECUTE,data,reply,0);fail("Foreign UID accepted");}catch(SecurityException expected){}
                assertEquals(0,calls.get());
            }finally{data.recycle();reply.recycle();}
        }
    }
    @Test public void cancelBinderClosesEndpointWithoutDispatch()throws Exception{
        AtomicInteger calls=new AtomicInteger();try(BackendOperationEndpoint endpoint=endpoint(calls)){
            BackendOperationBinder b=new BackendOperationBinder(android.os.Process.myUid(),endpoint,
                new BackendOperationBinder.Caller(){public int uid(){return android.os.Process.myUid();}});
            Parcel data=Parcel.obtain(),reply=Parcel.obtain();try{
                data.writeInterfaceToken(BackendOperationWire.DESCRIPTOR);data.setDataPosition(0);
                assertTrue(b.onTransact(BackendOperationBinder.CANCEL,data,reply,0));
                assertEquals(BackendOperations.Outcome.REFUSED,endpoint.execute(BackendOperations.reboot()).outcome);assertEquals(0,calls.get());
            }finally{data.recycle();reply.recycle();}
        }
    }
}
