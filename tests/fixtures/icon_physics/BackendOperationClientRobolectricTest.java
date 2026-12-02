package com.android.cts.kitsunebihome;

import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendOperationClientRobolectricTest {
    static BackendOperationClient client(Binder b,final long ms)throws Exception{
        return new BackendOperationClient(b,new BackendOperationClient.Deadline(){
            public long milliseconds(BackendOperations.Request r){return ms;}
        });
    }
    static Binder success(final AtomicInteger calls){
        return new Binder(){
            protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
                if(code==BackendOperationBinder.CANCEL){reply.writeNoException();return true;}
                BackendOperationWire.readRequest(data);calls.incrementAndGet();
                BackendOperationWire.writeReply(reply,new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[]{5}));
                return true;
            }
        };
    }
    @Test public void localBinderRoundtrip()throws Exception{
        AtomicInteger calls=new AtomicInteger();
        try(BackendOperationClient c=client(success(calls),1000)){
            BackendOperations.Reply r=c.execute(BackendOperations.reboot());
            assertTrue(r.commandSucceeded());assertArrayEquals(new byte[]{5},r.output());assertEquals(1,calls.get());
        }
    }
    @Test public void nullRequestDoesNotDispatch()throws Exception{
        AtomicInteger calls=new AtomicInteger();
        try(BackendOperationClient c=client(success(calls),1000)){
            assertEquals(BackendOperations.Outcome.REFUSED,c.execute(null).outcome);assertEquals(0,calls.get());
        }
    }
    @Test public void closedClientRefusesNewWork()throws Exception{
        AtomicInteger calls=new AtomicInteger();BackendOperationClient c=client(success(calls),1000);c.close();
        assertEquals(BackendOperations.Outcome.REFUSED,c.execute(BackendOperations.reboot()).outcome);assertEquals(0,calls.get());
    }
    @Test public void deathInvalidatesPinnedConnection()throws Exception{
        AtomicInteger calls=new AtomicInteger();try(BackendOperationClient c=client(success(calls),1000)){
            c.binderDied();assertEquals(BackendOperations.Outcome.REFUSED,c.execute(BackendOperations.reboot()).outcome);
            assertEquals(0,calls.get());
        }
    }
    @Test public void malformedReplyInvalidatesConnection()throws Exception{
        Binder b=new Binder(){protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
            reply.writeInt(7);return true;
        }};
        try(BackendOperationClient c=client(b,1000)){
            BackendOperations.Reply r=c.execute(BackendOperations.reboot());
            assertEquals(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,r.outcome);assertTrue(r.requiresReconciliation());
            assertEquals(BackendOperations.Outcome.REFUSED,c.execute(BackendOperations.reboot()).outcome);
        }
    }
    @Test public void unhandledTransactionIsUnknownNotSuccess()throws Exception{
        try(BackendOperationClient c=client(new Binder(),1000)){
            BackendOperations.Reply r=c.execute(BackendOperations.reboot());
            assertFalse(r.commandSucceeded());assertTrue(r.requiresReconciliation());
        }
    }
    @Test public void callerDeadlineBoundsInterruptIgnoringTransaction()throws Exception{
        final CountDownLatch release=new CountDownLatch(1);
        final AtomicInteger calls=new AtomicInteger();
        Binder b=new Binder(){protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
            if(code==BackendOperationBinder.CANCEL){reply.writeNoException();return true;}
            calls.incrementAndGet();
            while(true)try{release.await();break;}catch(InterruptedException ignored){}
            BackendOperationWire.writeReply(reply,new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[0]));return true;
        }};
        try(BackendOperationClient c=client(b,100)){
            BackendOperations.Reply r=c.execute(BackendOperations.reboot());
            assertEquals(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,r.outcome);assertTrue(r.requiresReconciliation());
            assertEquals(BackendOperations.Outcome.REFUSED,c.execute(BackendOperations.reboot()).outcome);
            assertEquals(1,calls.get());
        }finally{release.countDown();}
    }
    @Test public void activeDeathReleasesWaiterWithoutAcceptingLateReply()throws Exception{
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        Binder b=new Binder(){protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
            entered.countDown();while(true)try{release.await();break;}catch(InterruptedException ignored){}
            BackendOperationWire.writeReply(reply,new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[0]));return true;
        }};
        final BackendOperationClient c=client(b,1000);ExecutorService caller=Executors.newSingleThreadExecutor();
        try{
            Future<BackendOperations.Reply> pending=caller.submit(new Callable<BackendOperations.Reply>(){
                public BackendOperations.Reply call(){return c.execute(BackendOperations.reboot());}
            });
            assertTrue(entered.await(1,TimeUnit.SECONDS));c.binderDied();
            BackendOperations.Reply r=pending.get(1,TimeUnit.SECONDS);
            assertEquals(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,r.outcome);assertFalse(r.commandSucceeded());
        }finally{release.countDown();c.close();caller.shutdownNow();}
    }
    @Test public void overlappingClientRequestRefusedBusy()throws Exception{
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        Binder b=new Binder(){protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
            if(code==BackendOperationBinder.CANCEL){reply.writeNoException();return true;}
            entered.countDown();try{release.await();}catch(InterruptedException ignored){}
            BackendOperationWire.writeReply(reply,new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[0]));return true;
        }};
        final BackendOperationClient c=client(b,1000);ExecutorService caller=Executors.newSingleThreadExecutor();
        try{
            Future<BackendOperations.Reply> pending=caller.submit(new Callable<BackendOperations.Reply>(){
                public BackendOperations.Reply call(){return c.execute(BackendOperations.reboot());}
            });
            assertTrue(entered.await(1,TimeUnit.SECONDS));
            assertEquals(BackendOperations.Outcome.BUSY,c.execute(BackendOperations.reboot()).outcome);
            release.countDown();assertTrue(pending.get(1,TimeUnit.SECONDS).commandSucceeded());
        }finally{release.countDown();c.close();caller.shutdownNow();}
    }
}
