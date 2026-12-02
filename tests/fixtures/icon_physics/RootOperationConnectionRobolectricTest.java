package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import com.topjohnwu.superuser.Shell;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowProcess;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class RootOperationConnectionRobolectricTest {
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
    static class Driver implements RootOperationConnection.Driver {
        int calls;boolean valid=true,fail;String[] argv;
        Future<Shell.Result> future=done(0);
        CountDownLatch closed=new CountDownLatch(1);
        public boolean valid(){return valid;}
        public Future<Shell.Result> start(BackendOperations.Request r,BackendOperationTarget t){
            calls++;argv=r.argvForVerifiedTarget(t);
            if(fail)throw new IllegalStateException("Disconnected during dispatch");
            return future;
        }
        public void close(){closed.countDown();}
    }
    static Future<Shell.Result> done(final int code){
        FutureTask<Shell.Result> f=new FutureTask<Shell.Result>(()->new Shell.Result(){
            public int getCode(){return code;}
            public boolean isSuccess(){return code==0;}
            public List<String> getOut(){throw new AssertionError("Output must not be captured");}
            public List<String> getErr(){throw new AssertionError("Output must not be captured");}
        });f.run();return f;
    }
    RootOperationConnection connection(Driver d,long ms){
        return new RootOperationConnection(d,target(),r->ms);
    }
    <T>T worker(Callable<T> work)throws Exception{
        FutureTask<T> task=new FutureTask<T>(work);
        Thread t=new Thread(task);t.setDaemon(true);t.start();
        try{return task.get(3,TimeUnit.SECONDS);}
        catch(ExecutionException e){throw new AssertionError(e.getCause());}
    }
    @Test public void fixedOwnTargetUserAndNoOutput()throws Exception{
        Driver d=new Driver();RootOperationConnection c=connection(d,1000);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.grant(BackendOperations.Permission.DUMP)));
        assertTrue(r.commandSucceeded());assertEquals(0,r.output().length);
        assertEquals("10",d.argv[3]);assertEquals(BackendOperations.OWN_PACKAGE,d.argv[4]);
        assertEquals(1,d.calls);c.close();assertTrue(d.closed.await(2,TimeUnit.SECONDS));
    }
    @Test public void nonzeroExitIsNotSuccessOrPrivilegeReadback()throws Exception{
        Driver d=new Driver();d.future=done(1);RootOperationConnection c=connection(d,1000);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.reboot()));
        assertEquals(BackendOperations.Outcome.COMPLETED,r.outcome);assertFalse(r.commandSucceeded());c.close();
    }
    @Test public void deadlineInvalidatesAndNeverRetries()throws Exception{
        Driver d=new Driver();d.future=new FutureTask<Shell.Result>(()->null);
        RootOperationConnection c=connection(d,20);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.reboot()));
        assertEquals(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,r.outcome);
        assertTrue(r.requiresReconciliation());assertTrue(d.closed.await(2,TimeUnit.SECONDS));
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->c.execute(BackendOperations.reboot())).outcome);
        assertEquals(1,d.calls);
    }
    @Test public void startExceptionCannotProveNotDispatched()throws Exception{
        Driver d=new Driver();d.fail=true;RootOperationConnection c=connection(d,1000);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.reboot()));
        assertEquals(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,r.outcome);
        assertTrue(r.requiresReconciliation());assertEquals(1,d.calls);
    }
    @Test public void missingExitDoesNotProveCompletion()throws Exception{
        Driver d=new Driver();d.future=done(Shell.Result.JOB_NOT_EXECUTED);
        RootOperationConnection c=connection(d,1000);
        BackendOperations.Reply r=worker(()->c.execute(BackendOperations.reboot()));
        assertEquals(BackendOperations.Outcome.DISCONNECTED_UNKNOWN,r.outcome);
        assertTrue(r.requiresReconciliation());assertNull(r.exitCode);
    }
    @Test public void invalidTransportAndInvalidDeadlineNeverDispatch()throws Exception{
        Driver d=new Driver();d.valid=false;RootOperationConnection c=connection(d,1000);
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->c.execute(BackendOperations.reboot())).outcome);
        assertEquals(0,d.calls);c.close();
        d=new Driver();RootOperationConnection zero=connection(d,0);
        assertEquals(BackendOperations.Outcome.REFUSED,worker(()->zero.execute(BackendOperations.reboot())).outcome);
        assertEquals(0,d.calls);zero.close();
    }
    @Test public void mainThreadCannotOpenRootOrExecute(){
        try{RootOperationConnection.openExplicitly(RuntimeEnvironment.getApplication());fail();}
        catch(IllegalStateException expected){}
        Driver d=new Driver();RootOperationConnection c=connection(d,1000);
        try{c.execute(BackendOperations.reboot());fail();}catch(IllegalStateException expected){}
        assertEquals(0,d.calls);c.close();
    }
    @Test @Config(sdk=21) public void api21UsesNoApi24Classes()throws Exception{
        Driver d=new Driver();RootOperationConnection c=connection(d,1000);
        assertTrue(worker(()->c.execute(BackendOperations.allow(BackendOperations.AppOp.SYSTEM_ALERT_WINDOW))).commandSucceeded());
        c.close();
    }
}
