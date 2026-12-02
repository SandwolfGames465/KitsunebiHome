package com.android.cts.kitsunebihome;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=27)
public class ShizukuInstallEndpointRobolectricTest {
    static class Fake extends Process {
        final ByteArrayOutputStream stdin=new ByteArrayOutputStream();final byte[] out;final int exit;
        Fake(String s,int e)throws Exception{out=s.getBytes("UTF-8");exit=e;}
        public OutputStream getOutputStream(){return stdin;}
        public InputStream getInputStream(){return new ByteArrayInputStream(out);}
        public InputStream getErrorStream(){return new ByteArrayInputStream(new byte[0]);}
        public int waitFor(){return exit;}
        public int exitValue(){return exit;}
        public void destroy(){}
    }
    ShizukuInstallWire.Request request(int id,long n,int session){
        return new ShizukuInstallWire.Request(UpdaterShell.Operation.decode(id,n,session),null);
    }
    @Test public void createIsScopedToVerifiedTargetUser(){
        assertArrayEquals(new String[]{"/system/bin/pm","install-create","-r","-S","19","--user","10"},
            ShizukuInstallEndpoint.argv(UpdaterShell.Operation.decode(1,19,-1),10));
        assertArrayEquals(new String[]{"/system/bin/pm","install-commit","9"},
            ShizukuInstallEndpoint.argv(UpdaterShell.Operation.decode(3,0,9),10));
    }
    @Test public void completedExitAndBoundedOutputAreRequired()throws Exception{
        Fake success=new Fake("Success",0);
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->success,0,2000)){
            UpdaterShell.Reply reply=e.execute(request(3,0,1));assertTrue(reply.completed);assertEquals("Success",reply.output);
        }
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->new FakeFactory().failed(),0,2000)){
            assertFalse(e.execute(request(3,0,1)).completed);
        }
    }
    static class FakeFactory {Process failed()throws IOException{try{return new Fake("Failure",1);}catch(Exception e){throw new IOException(e);}}}
    @Test public void oversizedOutputIsNeverSuccessful()throws Exception{
        final Fake noisy=new Fake(new String(new char[UpdaterShell.OUTPUT_LIMIT+1]),0);
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->noisy,0,2000)){
            assertFalse(e.execute(request(0,0,-1)).completed);
        }
    }
    @Test public void closePreventsAnyFurtherProcessDispatch()throws Exception{
        AtomicInteger started=new AtomicInteger();
        ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->{started.incrementAndGet();throw new IOException();},0,2000);
        e.close();assertFalse(e.execute(request(0,0,-1)).completed);assertEquals(0,started.get());
    }
    @Test public void timeoutInvalidatesEndpointWithoutReplacementWorker()throws Exception{
        AtomicInteger started=new AtomicInteger();
        try(ShizukuInstallEndpoint e=new ShizukuInstallEndpoint(args->{
            started.incrementAndGet();try{Thread.sleep(10000);}catch(InterruptedException x){Thread.currentThread().interrupt();}
            throw new IOException("No completion evidence");
        },0,25)){
            assertFalse(e.execute(request(0,0,-1)).completed);
            assertFalse(e.execute(request(0,0,-1)).completed);assertEquals(1,started.get());
        }
    }
}
