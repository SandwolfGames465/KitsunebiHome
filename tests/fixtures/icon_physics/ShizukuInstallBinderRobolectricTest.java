package com.android.cts.kitsunebihome;
import android.os.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=27)
public class ShizukuInstallBinderRobolectricTest {
    ShizukuInstallWire.Request request(){return new ShizukuInstallWire.Request(UpdaterShell.Operation.decode(0,0,-1),null);}
    @Test public void wrongUidIsRejectedBeforeReadingParcelOrStartingProcess()throws Exception{
        AtomicInteger starts=new AtomicInteger();
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->{starts.incrementAndGet();throw new IOException();},0,2000)){
            ShizukuInstallBinder b=new ShizukuInstallBinder(android.os.Process.myUid(),e,()->android.os.Process.myUid()+1);
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            try{
                try{b.onTransact(ShizukuInstallBinder.EXECUTE,in,out,0);fail();}catch(SecurityException expected){}
                assertEquals(0,starts.get());
            }finally{in.recycle();out.recycle();}
        }
    }
    @Test public void requestDispatchReturnsBoundedTypedResult()throws Exception{
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->{try{return new ShizukuInstallEndpointRobolectricTest.Fake("Success",0);}catch(Exception x){throw new IOException(x);}},0,2000)){
            ShizukuInstallBinder b=new ShizukuInstallBinder(android.os.Process.myUid(),e,()->android.os.Process.myUid());
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            try{
                ShizukuInstallWire.writeRequest(in,request());in.setDataPosition(0);
                assertTrue(b.onTransact(ShizukuInstallBinder.EXECUTE,in,out,0));out.setDataPosition(0);
                BackendOperations.Reply result=BackendOperationWire.readReply(out);
                assertEquals(BackendOperations.Outcome.COMPLETED,result.outcome);
                assertEquals("Success",new String(result.output(),"UTF-8"));
            }finally{in.recycle();out.recycle();}
        }
    }
    @Test public void onewayAndTrailingCancelDataAreRejectedWithoutDispatch()throws Exception{
        AtomicInteger starts=new AtomicInteger();
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->{starts.incrementAndGet();throw new IOException();},0,2000)){
            ShizukuInstallBinder b=new ShizukuInstallBinder(android.os.Process.myUid(),e,()->android.os.Process.myUid());
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            try{
                try{b.onTransact(ShizukuInstallBinder.EXECUTE,in,out,IBinder.FLAG_ONEWAY);fail();}catch(IllegalArgumentException expected){}
                in.writeInterfaceToken(ShizukuInstallWire.DESCRIPTOR);in.writeInt(4);in.setDataPosition(0);
                try{b.onTransact(ShizukuInstallBinder.CANCEL,in,out,0);fail();}catch(IllegalArgumentException expected){}
                assertEquals(0,starts.get());
            }finally{in.recycle();out.recycle();}
        }
    }
    @Test public void cancellationInvalidatesHostButDoesNotClaimInstallCompletion()throws Exception{
        AtomicInteger starts=new AtomicInteger();
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->{starts.incrementAndGet();throw new IOException();},0,2000)){
            ShizukuInstallBinder b=new ShizukuInstallBinder(android.os.Process.myUid(),e,()->android.os.Process.myUid());
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            try{
                in.writeInterfaceToken(ShizukuInstallWire.DESCRIPTOR);in.setDataPosition(0);
                assertTrue(b.onTransact(ShizukuInstallBinder.CANCEL,in,out,0));
                assertFalse(e.execute(request()).completed);assertEquals(0,starts.get());
            }finally{in.recycle();out.recycle();}
        }
    }
}
