package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.*;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowProcess;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class AdbOperationConnectionRobolectricTest {
    BackendOperationTarget target(){
        int uid=1010123;ShadowProcess.setUid(uid);
        final android.app.Application app=RuntimeEnvironment.getApplication();
        final ApplicationInfo ai=new ApplicationInfo();ai.packageName=BackendOperations.OWN_PACKAGE;ai.uid=uid;
        PackageInfo pi=new PackageInfo();pi.packageName=ai.packageName;pi.applicationInfo=ai;
        Shadows.shadowOf(app.getPackageManager()).installPackage(pi);
        return BackendOperationTarget.ownProcess(new ContextWrapper(app){
            public String getPackageName(){return ai.packageName;}
            public ApplicationInfo getApplicationInfo(){return ai;}
        });
    }
    <T>T worker(Callable<T> work)throws Exception{
        FutureTask<T> task=new FutureTask<T>(work);
        Thread t=new Thread(task);t.setDaemon(true);t.start();
        try{return task.get(3,TimeUnit.SECONDS);}
        catch(ExecutionException e){throw new AssertionError(e.getCause());}
    }

    static class Driver implements AdbOperationConnection.Driver {
        volatile int calls;boolean valid=true,fail,hang;int exit;String command;
        CountDownLatch closed=new CountDownLatch(1);
        public boolean valid(){return valid;}
        public int run(String s)throws Exception{
            calls++;command=s;
            if(fail)throw new java.io.IOException("Lost result");
            if(hang)new CountDownLatch(1).await();
            return exit;
        }
        public void close(){closed.countDown();}
    }
    AdbOperationConnection connection(Driver d,long ms){
        return new AdbOperationConnection(d,target(),r->ms);
    }
    @Test public void usesOwnUserAndFixedArguments()throws Exception{
        Driver d=new Driver();BackendOperationConnection c=connection(d,1000);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.grant(BackendOperations.Permission.DUMP)));
        assertTrue(r.commandSucceeded());assertEquals(0,r.output().length);
        assertEquals("pm grant --user 10 "+BackendOperations.OWN_PACKAGE+" android.permission.DUMP",d.command);
        assertEquals(1,d.calls);c.close();
    }
    @Test public void nonzeroExitIsCompletedNotGranted()throws Exception{
        Driver d=new Driver();d.exit=1;AdbOperationConnection c=connection(d,1000);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.reboot()));
        assertEquals(BackendOperations.Outcome.COMPLETED,r.outcome);
        assertFalse(r.commandSucceeded());assertFalse(r.requiresReconciliation());c.close();
    }
    @Test public void timeoutClosesWithoutRetry()throws Exception{
        Driver d=new Driver();d.hang=true;AdbOperationConnection c=connection(d,30);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.reboot()));
        assertEquals(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,r.outcome);
        assertTrue(r.requiresReconciliation());assertTrue(d.closed.await(2,TimeUnit.SECONDS));
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->c.execute(BackendOperations.reboot())).outcome);
        assertEquals(1,d.calls);
    }
    @Test public void failureOrMissingExitRemainsUnknown()throws Exception{
        Driver d=new Driver();d.fail=true;AdbOperationConnection c=connection(d,1000);
        assertTrue(worker(()->c.execute(BackendOperations.reboot())).requiresReconciliation());c.close();
        d=new Driver();d.exit=-1;AdbOperationConnection missing=connection(d,1000);
        assertTrue(worker(()->missing.execute(BackendOperations.reboot())).requiresReconciliation());missing.close();
    }
    @Test public void invalidOrClosedTransportDoesNotDispatch()throws Exception{
        Driver d=new Driver();d.valid=false;AdbOperationConnection c=connection(d,1000);
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->c.execute(BackendOperations.reboot())).outcome);
        assertEquals(0,d.calls);c.close();
        d=new Driver();AdbOperationConnection closed=connection(d,1000);closed.close();
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->closed.execute(BackendOperations.reboot())).outcome);
        assertEquals(0,d.calls);
    }
    @Test public void zeroDeadlineDoesNotDispatch()throws Exception{
        Driver d=new Driver();AdbOperationConnection c=connection(d,0);
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->c.execute(BackendOperations.reboot())).outcome);
        assertEquals(0,d.calls);c.close();
    }
    @Test public void mainThreadAndUnselectedModeCannotOpen()throws Exception{
        try{AdbOperationConnection.openExplicitly(RuntimeEnvironment.getApplication());fail();}
        catch(IllegalStateException expected){}
        try{worker(()->AdbOperationConnection.openExplicitly(RuntimeEnvironment.getApplication()));fail();}
        catch(AssertionError expected){assertTrue(expected.getCause() instanceof SecurityException);}
    }
    @Test public void shellMetacharactersRejected(){
        for(String bad:new String[]{"x;id","x y","$(id)","x\ny","'x'",""}){
            try{AdbOperationConnection.command(new String[]{"pm",bad});fail(bad);}
            catch(SecurityException expected){}
        }
    }
    @Test @Config(sdk=21) public void rootAndAdbShareApi21ConnectionContract()throws Exception{
        Driver d=new Driver();BackendOperationConnection c=connection(d,1000);
        assertTrue(worker(()->c.execute(BackendOperations.allow(BackendOperations.AppOp.SYSTEM_ALERT_WINDOW))).commandSucceeded());
        c.close();
    }
}
