package com.android.cts.kitsunebihome;

import java.io.*;
import java.util.EnumSet;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendOperationEndpointRobolectricTest {
    static BackendOperations.Capabilities caps(){
        return new BackendOperations.Capabilities(EnumSet.allOf(BackendOperations.Capability.class));
    }
    static class P extends Process {
        InputStream input;boolean destroyed;int code;
        P(byte[] bytes){input=new ByteArrayInputStream(bytes);}
        public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
        public InputStream getInputStream(){return input;}
        public InputStream getErrorStream(){return new ByteArrayInputStream(new byte[0]);}
        public int waitFor()throws InterruptedException{return code;}
        public int exitValue(){return code;}
        public void destroy(){destroyed=true;}
    }
    static BackendOperationEndpoint endpoint(final Process p,final long timeout){
        return new BackendOperationEndpoint(caps(),new BackendOperationEndpoint.ProcessFactory(){
            public Process start(BackendOperations.Request r){return p;}
        },new BackendOperationEndpoint.Deadline(){public long milliseconds(BackendOperations.Request r){return timeout;}});
    }
    @Test public void actualPipeCapturesSmallOutput()throws Exception{
        try(BackendOperationEndpoint e=new BackendOperationEndpoint(caps(),new BackendOperationEndpoint.ProcessFactory(){
            public Process start(BackendOperations.Request r)throws IOException{
                return new ProcessBuilder("/bin/sh","-c","printf typed-endpoint").redirectErrorStream(true).start();
            }
        },new BackendOperationEndpoint.Deadline(){public long milliseconds(BackendOperations.Request r){return 1000;}})){
            BackendOperations.Reply r=e.execute(BackendOperations.reboot());
            assertTrue(r.commandSucceeded());assertEquals("typed-endpoint",new String(r.output(),"US-ASCII"));
        }
    }
    @Test public void oversizedOutputNeverReturnsPartialSuccess(){
        try(BackendOperationEndpoint e=endpoint(new P(new byte[BackendOperations.MAX_OUTPUT_BYTES+1]),1000)){
            BackendOperations.Reply r=e.execute(BackendOperations.reboot());
            assertFalse(r.commandSucceeded());assertTrue(r.requiresReconciliation());assertEquals(0,r.output().length);
            assertEquals(BackendOperations.Outcome.REFUSED,e.execute(BackendOperations.reboot()).outcome);
        }
    }
    @Test public void nonzeroExitIsPreserved(){
        P p=new P(new byte[0]);p.code=7;
        try(BackendOperationEndpoint e=endpoint(p,1000)){
            BackendOperations.Reply r=e.execute(BackendOperations.reboot());assertEquals(Integer.valueOf(7),r.exitCode);assertFalse(r.commandSucceeded());
        }
    }
    @Test public void emptyCapabilitiesNeverCreateProcess(){
        final AtomicInteger calls=new AtomicInteger();
        try(BackendOperationEndpoint e=new BackendOperationEndpoint(
            new BackendOperations.Capabilities(EnumSet.noneOf(BackendOperations.Capability.class)),
            new BackendOperationEndpoint.ProcessFactory(){public Process start(BackendOperations.Request r){calls.incrementAndGet();return new P(new byte[0]);}},
            new BackendOperationEndpoint.Deadline(){public long milliseconds(BackendOperations.Request r){return 1000;}})){
            assertEquals(BackendOperations.Outcome.UNSUPPORTED,e.execute(BackendOperations.reboot()).outcome);assertEquals(0,calls.get());
        }
    }
    @Test public void closeRefusesNewRequests(){
        BackendOperationEndpoint e=endpoint(new P(new byte[0]),1000);e.close();
        assertEquals(BackendOperations.Outcome.REFUSED,e.execute(BackendOperations.reboot()).outcome);
    }
    @Test public void nullRequestRefused(){
        try(BackendOperationEndpoint e=endpoint(new P(new byte[0]),1000)){
            assertEquals(BackendOperations.Outcome.REFUSED,e.execute(null).outcome);
        }
    }
    @Test public void timeoutReturnsUnknownAndInvalidatesEndpoint()throws Exception{
        final CountDownLatch release=new CountDownLatch(1), entered=new CountDownLatch(1);
        P p=new P(new byte[0]){
            public int waitFor()throws InterruptedException{
                entered.countDown();
                while(true)try{release.await();return 0;}catch(InterruptedException ignored){}
            }
        };
        try(BackendOperationEndpoint e=endpoint(p,100)){
            BackendOperations.Reply r=e.execute(BackendOperations.reboot());
            assertEquals(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,r.outcome);assertTrue(r.requiresReconciliation());
            assertEquals(BackendOperations.Outcome.REFUSED,e.execute(BackendOperations.reboot()).outcome);
        }finally{release.countDown();}
    }
    @Test public void overlappingCallIsBusyAndCancellationUnknown()throws Exception{
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        P p=new P(new byte[0]){
            public int waitFor()throws InterruptedException{entered.countDown();release.await();return 0;}
        };
        final BackendOperationEndpoint e=endpoint(p,1000);
        ExecutorService caller=Executors.newSingleThreadExecutor();
        try{
            Future<BackendOperations.Reply> running=caller.submit(new Callable<BackendOperations.Reply>(){
                public BackendOperations.Reply call(){return e.execute(BackendOperations.reboot());}
            });
            assertTrue(entered.await(1,TimeUnit.SECONDS));
            assertEquals(BackendOperations.Outcome.BUSY,e.execute(BackendOperations.reboot()).outcome);
            e.close();BackendOperations.Reply r=running.get(1,TimeUnit.SECONDS);
            assertEquals(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,r.outcome);assertFalse(r.commandSucceeded());
        }finally{release.countDown();e.close();caller.shutdownNow();}
    }
    @Test public void processCreationFailureDoesNotClaimCompletion(){
        try(BackendOperationEndpoint e=new BackendOperationEndpoint(caps(),new BackendOperationEndpoint.ProcessFactory(){
            public Process start(BackendOperations.Request r)throws IOException{throw new IOException("refused");}
        },new BackendOperationEndpoint.Deadline(){public long milliseconds(BackendOperations.Request r){return 1000;}})){
            BackendOperations.Reply r=e.execute(BackendOperations.reboot());assertFalse(r.commandSucceeded());assertTrue(r.requiresReconciliation());
        }
    }
}
