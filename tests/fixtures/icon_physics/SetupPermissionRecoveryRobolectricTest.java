package com.android.cts.kitsunebihome;
import android.content.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=28)
public class SetupPermissionRecoveryRobolectricTest {
    static final String A="4c41e300-d50b-45c1-956a-a8733c104730", B="4c41e300-d50b-45c1-956a-a8733c104731";
    static class Boot implements SetupBootIdentity.Source {String id=A;public String read(){return id;}}
    static class Fixture {
        final SharedPreferences prefs;
        final BackendHandoff h;
        final SetupPermissionInventoryRobolectricTest.Platform platform=new SetupPermissionInventoryRobolectricTest.Platform();
        final Boot boot=new Boot();String token;
        Fixture(){this(RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(),0));}
        Fixture(SharedPreferences p){prefs=p;h=new BackendHandoff(prefs);h.initialize(false);h.select(BackendHandoff.Mode.ADB_HELPER);}
        SetupPermissionBatch batch(){return new SetupPermissionBatch(prefs,h,platform,boot);}
        Fixture record(String phase,String bootId)throws Exception{
            token=h.begin(BackendHandoff.Provider.ADB);
            JSONObject j=new JSONObject().put("version",1).put("type","PERMISSION_BATCH").put("token",token)
                .put("provider","ADB").put("phase",phase);
            if(bootId!=null)j.put("bootId",bootId);
            assertTrue(prefs.edit().putString("permission_batch_v1",j.toString()).commit());return this;
        }
        JSONObject journal()throws Exception{return new JSONObject(prefs.getString("permission_batch_v1",""));}
    }
    void denied(Runnable r){try{r.run();fail();}catch(IllegalStateException expected){}}
    <T>T worker(Callable<T> work)throws Exception{FutureTask<T> f=new FutureTask<>(work);new Thread(f).start();return f.get(5,TimeUnit.SECONDS);}
    @Test public void sameBootNeverExpiresOrAcknowledges()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",A);
        for(int n=0;n<4;n++){
            assertEquals(SetupPermissionBatch.Recovery.WAITING_FOR_REBOOT,f.batch().recovery());
            assertFalse(f.batch().acknowledge(f.token));assertEquals(f.token,f.h.snapshot().operation);
        }
    }
    @Test public void verifiedRebootNeedsExplicitAcknowledgementAndNeverFakesGrant()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",A);f.boot.id=B;
        assertEquals(SetupPermissionBatch.Recovery.READY,f.batch().recovery());
        assertEquals("IN_FLIGHT",f.journal().getString("phase"));assertNotNull(f.h.snapshot().operation);
        assertTrue(f.batch().acknowledge(f.token));assertFalse(f.h.snapshot().needsReconciliation());
        assertFalse(f.h.snapshot().autoGrant);assertTrue(f.platform.granted.isEmpty());
        assertEquals("ACKNOWLEDGED",f.journal().getString("phase"));assertEquals("KERNEL_REBOOT",f.journal().getString("reason"));
        assertFalse(f.batch().acknowledge(f.token));
    }
    @Test public void queuedModeAppliedButNeverAutomaticallyGranted()throws Exception{
        Fixture f=new Fixture().record("ACTIVE",A);f.h.select(BackendHandoff.Mode.ROOT);f.boot.id=B;
        assertTrue(f.batch().acknowledge(f.token));assertEquals(BackendHandoff.Mode.ROOT,f.h.snapshot().effective);
        assertFalse(f.h.snapshot().autoGrant);assertTrue(f.platform.granted.isEmpty());
    }
    @Test public void legacyAnchorsNowAndRequiresSubsequentKernelReboot()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",null);
        assertEquals(SetupPermissionBatch.Recovery.WAITING_FOR_REBOOT,f.batch().recovery());
        assertEquals(A,f.journal().getString("bootId"));assertFalse(f.batch().acknowledge(f.token));
        f.boot.id=B;assertTrue(f.batch().acknowledge(f.token));
    }
    @Test public void missingKernelIdentityCannotUnlock()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",A);f.boot.id=null;
        assertEquals(SetupPermissionBatch.Recovery.BOOT_UNAVAILABLE,f.batch().recovery());
        assertFalse(f.batch().acknowledge(f.token));assertNotNull(f.h.snapshot().operation);
    }
    @Test public void legacyWithoutIdentityCannotEvenAnchor()throws Exception{
        Fixture f=new Fixture().record("ACTIVE",null);f.boot.id=null;
        assertEquals(SetupPermissionBatch.Recovery.BOOT_UNAVAILABLE,f.batch().recovery());
        assertFalse(f.journal().has("bootId"));assertNotNull(f.h.snapshot().operation);
    }
    @Test public void wrongTokenNeverReleases()throws Exception{
        Fixture f=new Fixture().record("ACTIVE",A);f.boot.id=B;
        assertFalse(f.batch().acknowledge(UUID.randomUUID().toString()));assertEquals(f.token,f.h.snapshot().operation);
    }
    @Test public void mismatchedProviderNeverReleases()throws Exception{
        Fixture f=new Fixture().record("ACTIVE",A);f.boot.id=B;
        f.prefs.edit().putString("permission_batch_v1",f.journal().put("provider","ROOT").toString()).commit();
        assertEquals(SetupPermissionBatch.Recovery.NONE,f.batch().recovery());assertFalse(f.batch().acknowledge(f.token));
    }
    @Test public void unrelatedOperationAndOrphanTokenStayReserved()throws Exception{
        Fixture f=new Fixture().record("ACTIVE",A);f.boot.id=B;
        f.h.setupTerminal(f.token);String other=f.h.begin(BackendHandoff.Provider.ADB);
        assertEquals(SetupPermissionBatch.Recovery.NONE,f.batch().recovery());assertFalse(f.batch().acknowledge(other));
        f.prefs.edit().remove("permission_batch_v1").commit();
        assertEquals(SetupPermissionBatch.Recovery.NONE,f.batch().recovery());assertEquals(other,f.h.snapshot().operation);
    }
    @Test public void preparedBatchAlsoRequiresRebootNotElapsedTime()throws Exception{
        Fixture f=new Fixture().record("PREPARED",A);assertFalse(f.batch().acknowledge(f.token));
        f.boot.id=B;assertTrue(f.batch().acknowledge(f.token));
    }
    @Test public void interruptedAcknowledgementResumesOnlyExplicitly()throws Exception{
        Fixture f=new Fixture().record("ABANDONED",A);f.boot.id=B;
        assertEquals(SetupPermissionBatch.Recovery.READY,f.batch().recovery());assertNotNull(f.h.snapshot().operation);
        assertTrue(f.batch().acknowledge(f.token));
    }
    @Test public void terminalEvidenceRetainsExistingRecovery()throws Exception{
        Fixture f=new Fixture().record("TERMINAL",null);
        f.batch().recoverTerminal();assertFalse(f.h.snapshot().needsReconciliation());assertFalse(f.h.snapshot().autoGrant);
    }
    @Test public void malformedPhaseIdentitySchemaAndTokenFailClosed()throws Exception{
        for(String field:new String[]{"phase","bootId","token","provider","type","version"}){
            Fixture f=new Fixture().record("ACTIVE",A);f.boot.id=B;
            JSONObject j=f.journal();j.put(field,field.equals("version")?2:"invalid");
            f.prefs.edit().putString("permission_batch_v1",j.toString()).commit();
            denied(()->f.batch().recovery());assertEquals(f.token,f.h.snapshot().operation);
        }
    }
    @Test public void newDispatchHasDurableAttributedTokenAndBootBeforeCommand()throws Exception{
        Fixture f=new Fixture();f.platform.add("android.permission.DUMP",34);int[] calls={0};
        BackendOperationConnection c=new BackendOperationConnection(){
            public BackendOperations.Reply execute(BackendOperations.Request request){
                calls[0]++;
                try{
                    JSONObject j=f.journal();assertEquals("IN_FLIGHT",j.getString("phase"));
                    assertEquals(A,j.getString("bootId"));assertEquals(f.h.snapshot().operation,j.getString("token"));
                }catch(Exception bad){throw new AssertionError(bad);}
                return new BackendOperations.Reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,true,null,new byte[0]);
            }
            public void close(){}
        };
        worker(()->f.batch().run(BackendHandoff.Provider.ADB,c));assertEquals(1,calls[0]);
        f.token=f.h.snapshot().operation;assertFalse(f.batch().acknowledge(f.token));f.boot.id=B;
        assertTrue(f.batch().acknowledge(f.token));assertEquals(1,calls[0]);
    }
    @Test public void commitFailurePoisonsUncommittedReadyState()throws Exception{
        Fixture f=new Fixture().record("ACTIVE",null);
        SharedPreferences failing=(SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
          new Class<?>[]{SharedPreferences.class},(proxy,m,args)->{
            if(m.getName().equals("hashCode"))return System.identityHashCode(proxy);
            if(m.getName().equals("equals"))return proxy==args[0];
            if(m.getName().equals("edit")){
                SharedPreferences.Editor e=f.prefs.edit();
                return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{SharedPreferences.Editor.class},
                  (ep,em,ea)->{if(em.getName().equals("commit")){e.commit();return false;}
                    Object value=em.invoke(e,ea);return value==e?ep:value;});
            }return m.invoke(f.prefs,args);
          });
        SetupPermissionBatch b=new SetupPermissionBatch(failing,f.h,f.platform,f.boot);
        denied(()->b.recovery());f.boot.id=B;
        denied(()->b.acknowledge(f.token));
        denied(()->new SetupPermissionBatch(failing,f.h,f.platform,f.boot).recoverTerminal());
        assertNotNull(f.h.snapshot().operation);
    }
    @Test public void kernelIdentityValidationRejectsTruncationAndNonCanonicalUuid(){
        assertEquals(A,SetupBootIdentity.valid(A));
        for(String value:new String[]{"",A+"\n","1-1-1-1-1","../../boot","invalid"})assertNull(SetupBootIdentity.valid(value));
        assertNull(SetupBootIdentity.valid(null));
    }
    @Test @Config(sdk={21,24}) public void api21And24RebootAcknowledgementNeedsNoNewPlatformApi()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",A);f.boot.id=B;
        assertTrue(f.batch().acknowledge(f.token));assertFalse(f.h.snapshot().autoGrant);
    }
    @Test public void productionGuardNeverTouchesInstallerOrCountdown()throws Exception{
        Context c=RuntimeEnvironment.getApplication();BackendHandoff h=BackendSetup.journal(c);h.select(BackendHandoff.Mode.ADB_HELPER);
        String token=h.begin(BackendHandoff.Provider.ADB);UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(c);
        UpdateRebootBarrier external=new UpdateRebootBarrier(new java.io.File(c.getNoBackupFilesDir(),"updater-barrier"));
        assertNotNull(external.reserveCountdown());
        assertEquals(SetupPermissionBatch.Recovery.NONE,BackendSetup.permissionRecovery(c));
        assertFalse(BackendSetup.acknowledgePermissionRecovery(c,token));assertEquals(token,h.snapshot().operation);
    }
    @Test public void productionRecoveryAndAckRequireIdleBarrierAndNoLiveRunner()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        Fixture f=new Fixture(c.getSharedPreferences("backend_setup",0));f.record("IN_FLIGHT",A);f.boot.id=B;
        assertEquals(SetupPermissionBatch.Recovery.READY,BackendSetup.permissionRecovery(c,f.boot));
        java.lang.reflect.Field field=SetupPermissionRunner.class.getDeclaredField("busy");field.setAccessible(true);
        java.util.concurrent.atomic.AtomicBoolean busy=(java.util.concurrent.atomic.AtomicBoolean)field.get(null);
        busy.set(true);
        try{
            assertEquals(SetupPermissionBatch.Recovery.NONE,BackendSetup.permissionRecovery(c,f.boot));
            assertFalse(BackendSetup.acknowledgePermissionRecovery(c,f.token,f.boot));
        }finally{busy.set(false);}
        UpdateRebootBarrier barrier=new UpdateRebootBarrier(new java.io.File(c.getNoBackupFilesDir(),"updater-barrier"));
        assertNotNull(barrier.reserveInstall("adb",c.getPackageName(),1));
        assertEquals(SetupPermissionBatch.Recovery.NONE,BackendSetup.permissionRecovery(c,f.boot));
        assertFalse(BackendSetup.acknowledgePermissionRecovery(c,f.token,f.boot));
        assertEquals(f.token,f.h.snapshot().operation);
    }
    @Test public void corruptBatchRendersUnavailableInsteadOfCrashingPermissionPage()throws Exception{
        Context c=RuntimeEnvironment.getApplication();Fixture f=new Fixture(c.getSharedPreferences("backend_setup",0));
        f.record("ACTIVE",A);f.prefs.edit().putString("permission_batch_v1","broken").commit();
        org.robolectric.android.controller.ActivityController<PermActivity> ctl=Robolectric.buildActivity(PermActivity.class).create().start().resume();
        assertTrue(contains(ctl.get().getWindow().getDecorView(),"Setup operation records are unavailable"));
        assertEquals(f.token,f.h.snapshot().operation);ctl.pause().stop().destroy();
    }
    boolean contains(android.view.View v,String text){
        if(v instanceof android.widget.TextView&&((android.widget.TextView)v).getText().toString().contains(text))return true;
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)v;
            for(int n=0;n<group.getChildCount();n++)if(contains(group.getChildAt(n),text))return true;}
        return false;
    }

    @Test public void positiveReadbackStillCannotProveRemoteCommandTerminal()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",A);f.platform.add("android.permission.DUMP",34);
        f.platform.granted.add("android.permission.DUMP");
        assertEquals(SetupPermissionInventory.State.GRANTED,SetupPermissionInventory.inspect(f.platform).get(0).state);
        assertFalse(f.batch().acknowledge(f.token));assertEquals(f.token,f.h.snapshot().operation);
    }
    @Test public void concurrentAcknowledgementsReleaseExactlyOnce()throws Exception{
        Fixture f=new Fixture().record("IN_FLIGHT",A);f.boot.id=B;
        java.util.concurrent.atomic.AtomicInteger count=new java.util.concurrent.atomic.AtomicInteger();
        Thread a=new Thread(()->{if(f.batch().acknowledge(f.token))count.incrementAndGet();});
        Thread b=new Thread(()->{if(f.batch().acknowledge(f.token))count.incrementAndGet();});
        a.start();b.start();a.join(3000);b.join(3000);assertFalse(a.isAlive());assertFalse(b.isAlive());
        assertEquals(1,count.get());assertFalse(f.h.snapshot().needsReconciliation());assertFalse(f.h.snapshot().autoGrant);
    }
    @Test public void preparedReceiptIsCommittedBeforeHandoffOwnsToken()throws Exception{
        Fixture f=new Fixture();f.platform.add("android.permission.DUMP",34);
        java.util.concurrent.atomic.AtomicInteger witnessed=new java.util.concurrent.atomic.AtomicInteger();
        SharedPreferences spy=(SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
          new Class<?>[]{SharedPreferences.class},(proxy,m,args)->{
            if(m.getName().equals("hashCode"))return System.identityHashCode(proxy);
            if(m.getName().equals("equals"))return proxy==args[0];
            if(m.getName().equals("edit")){
                SharedPreferences.Editor e=f.prefs.edit();
                return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{SharedPreferences.Editor.class},
                  (ep,em,ea)->{
                    if(em.getName().equals("putString")&&"backend_handoff_v1".equals(ea[0])){
                        JSONObject handoff=new JSONObject((String)ea[1]);
                        if(!handoff.isNull("operation")){
                            JSONObject batch=f.journal();assertEquals("PREPARED",batch.getString("phase"));
                            assertEquals(A,batch.getString("bootId"));assertEquals(handoff.getString("operation"),batch.getString("token"));
                            witnessed.incrementAndGet();
                        }
                    }
                    Object value=em.invoke(e,ea);return value==e?ep:value;});
            }return m.invoke(f.prefs,args);
          });
        BackendHandoff h=new BackendHandoff(spy);
        BackendOperationConnection c=new BackendOperationConnection(){
            public BackendOperations.Reply execute(BackendOperations.Request r){return new BackendOperations.Reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,true,null,new byte[0]);}
            public void close(){}
        };
        worker(()->new SetupPermissionBatch(spy,h,f.platform,f.boot).run(BackendHandoff.Provider.ADB,c));
        assertEquals(1,witnessed.get());assertNotNull(h.snapshot().operation);
    }

}
