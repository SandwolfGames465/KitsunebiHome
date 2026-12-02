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
public class ShizukuInstallClientRobolectricTest {
    UpdaterShell.Operation help(){return UpdaterShell.Operation.decode(0,0,-1);}
    static class Remote extends Binder {
        final AtomicInteger calls=new AtomicInteger();boolean unsupported,unknown,block;
        @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags){
            if(code==ShizukuInstallBinder.CANCEL){out.writeNoException();return true;}
            calls.incrementAndGet();
            if(block)try{Thread.sleep(10000);}catch(InterruptedException e){Thread.currentThread().interrupt();}
            if(unsupported)return false;
            try(ShizukuInstallWire.Request request=ShizukuInstallWire.readRequest(in)){
                BackendOperationWire.writeReply(out,new BackendOperations.Reply(
                    unknown?BackendOperations.Outcome.DISCONNECTED_UNKNOWN:BackendOperations.Outcome.COMPLETED,
                    true,unknown?null:Integer.valueOf(0),"Success".getBytes("UTF-8")));
                return true;
            }catch(IOException e){throw new IllegalArgumentException(e);}
        }
    }
    @Test public void pinnedBinderReturnsTypedCompletedOutput()throws Exception{
        Remote remote=new Remote();
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            UpdaterShell.Reply reply=client.execute(help(),null);assertTrue(reply.completed);assertEquals("Success",reply.output);
            assertEquals(1,remote.calls.get());
        }
    }
    @Test public void unsupportedTransactionNeverRetries()throws Exception{
        Remote remote=new Remote();remote.unsupported=true;
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            assertFalse(client.execute(help(),null).completed);assertFalse(client.execute(help(),null).completed);
            assertEquals(1,remote.calls.get());
        }
    }
    @Test public void unknownReplyInvalidatesPinnedClient()throws Exception{
        Remote remote=new Remote();remote.unknown=true;
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            assertFalse(client.execute(help(),null).completed);assertFalse(client.execute(help(),null).completed);
            assertEquals(1,remote.calls.get());
        }
    }
    @Test public void timeoutDoesNotDispatchThroughReplacementWorker()throws Exception{
        Remote remote=new Remote();remote.block=true;
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,25)){
            assertFalse(client.execute(help(),null).completed);assertFalse(client.execute(help(),null).completed);
            assertEquals(1,remote.calls.get());
        }
    }
    @Test public void descriptorMismatchIsRejectedBeforeBinder()throws Exception{
        Remote remote=new Remote();
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            assertFalse(client.execute(help(),new ByteArrayInputStream(new byte[0])).completed);
            assertFalse(client.execute(UpdaterShell.Operation.decode(2,1,1),null).completed);
            assertEquals(0,remote.calls.get());
        }
    }
    @Test public void binderDeathClosesWithoutAnyNewDispatch()throws Exception{
        Remote remote=new Remote();
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            client.binderDied();assertFalse(client.execute(help(),null).completed);assertEquals(0,remote.calls.get());
        }
    }
}
