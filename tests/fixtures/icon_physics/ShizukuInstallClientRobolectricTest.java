package com.android.cts.kitsunebihome;
import android.os.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=27,shadows=ShizukuInstallClientRobolectricTest.ParcelFdShadow.class)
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
    /** Robolectric models pipes as files and delays FD parcel transfer until the sender closes.
     * Make the fake parcel reference readable concurrently; this is NOT an ART/Binder FD test. */
    @org.robolectric.annotation.Implements(ParcelFileDescriptor.class)
    public static class ParcelFdShadow extends org.robolectric.shadows.ShadowParcelFileDescriptor {
        @Override @org.robolectric.annotation.Implementation
        protected void writeToParcel(Parcel out,int flags){
            super.writeToParcel(out,flags);
            int id=org.robolectric.util.ReflectionHelpers.getField(this,"fileIdPledgedOnClose");
            java.io.RandomAccessFile file=org.robolectric.util.ReflectionHelpers.getField(this,"file");
            java.util.Map<Integer,java.io.RandomAccessFile> transit=org.robolectric.util.ReflectionHelpers.getStaticField(
                org.robolectric.shadows.ShadowParcelFileDescriptor.class,"filesInTransitById");
            transit.put(id,file);
        }
    }
    static class PipeRemote extends Binder {
        byte[] received;final AtomicInteger calls=new AtomicInteger(),successReplies=new AtomicInteger();
        final java.util.concurrent.CountDownLatch sourceEnded=new java.util.concurrent.CountDownLatch(1);
        InputStream source(byte[] bytes){return new ByteArrayInputStream(bytes){
            @Override public synchronized int read(byte[] b,int off,int len){
                int n=super.read(b,off,len);if(n<0)sourceEnded.countDown();return n;
            }
        };}
        @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags){
            if(code==ShizukuInstallBinder.CANCEL){out.writeNoException();return true;}
            calls.incrementAndGet();
            try(ShizukuInstallWire.Request r=ShizukuInstallWire.readRequest(in);
                InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(r.input)){
                // Shadow pipes do not block at EOF. Await the fake writer before reading the file.
                try{sourceEnded.await(250,java.util.concurrent.TimeUnit.MILLISECONDS);}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[128];int n;
                while((n=input.read(b))!=-1)bytes.write(b,0,n);
                received=bytes.toByteArray();successReplies.incrementAndGet();
                BackendOperationWire.writeReply(out,new BackendOperations.Reply(
                    BackendOperations.Outcome.COMPLETED,true,Integer.valueOf(0),"Success".getBytes("UTF-8")));
                return true;
            }catch(IOException failure){throw new IllegalArgumentException(failure);}
        }
    }
    @Test public void writePipeTransfersExactlyTheVerifiedStream()throws Exception{
        PipeRemote remote=new PipeRemote();byte[] bytes=new byte[4097];
        for(int i=0;i<bytes.length;i++)bytes[i]=(byte)i;
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            assertTrue(client.execute(UpdaterShell.Operation.decode(2,bytes.length,17),remote.source(bytes)).completed);
            assertArrayEquals(bytes,remote.received);assertEquals(1,remote.calls.get());assertEquals(1,remote.successReplies.get());
        }
    }
    @Test public void truncatedWriteInvalidatesEvenWhenRemoteClaimsSuccess()throws Exception{
        PipeRemote remote=new PipeRemote();
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            assertFalse(client.execute(UpdaterShell.Operation.decode(2,10,17),remote.source(new byte[3])).completed);
            assertFalse(client.execute(help(),null).completed);assertEquals(1,remote.calls.get());assertEquals(1,remote.successReplies.get());
        }
    }
    @Test public void excessWriteInvalidatesEvenWhenRemoteClaimsSuccess()throws Exception{
        PipeRemote remote=new PipeRemote();
        try(ShizukuInstallClient client=new ShizukuInstallClient(remote,2000)){
            assertFalse(client.execute(UpdaterShell.Operation.decode(2,2,17),remote.source(new byte[3])).completed);
            assertFalse(client.execute(help(),null).completed);assertEquals(1,remote.calls.get());assertEquals(1,remote.successReplies.get());
        }
    }

}
