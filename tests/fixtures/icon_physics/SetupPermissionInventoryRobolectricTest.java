package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.*;
import android.os.Parcel;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=28)
public class SetupPermissionInventoryRobolectricTest {
    static class Platform implements SetupPermissionInventory.Platform {
        Map<String,Integer> levels=new LinkedHashMap<>();
        Set<String> granted=new HashSet<>();boolean broken;int sdk=36,reads;
        public String[] requested(){return levels.keySet().toArray(new String[0]);}
        public int protection(String p){return levels.get(p);}
        public int sdk(){return sdk;}
        public SetupPermissionInventory.State permission(String p){
            reads++;if(broken)throw new SecurityException();
            return granted.contains(p)?SetupPermissionInventory.State.GRANTED:SetupPermissionInventory.State.DENIED;
        }
        public SetupPermissionInventory.State special(BackendOperations.AppOp op){return permission(op.name());}
        Platform add(String p,int level){levels.put(p,level);return this;}
    }
    @Test public void includesEveryRequestedPermissionWithoutInventingGrants()throws Exception{
        Platform p=new Platform().add("android.permission.INTERNET",0).add("android.permission.REBOOT",2)
            .add("android.permission.DUMP",34).add("android.permission.READ_PHONE_STATE",1)
            .add("moe.shizuku.manager.permission.API_V23",1).add("custom.unknown",2);
        List<SetupPermissionInventory.Entry> r=SetupPermissionInventory.inspect(p);
        assertEquals(6,r.size());for(SetupPermissionInventory.Entry e:r)assertEquals(SetupPermissionInventory.State.DENIED,e.state);
        assertNull(r.get(0).request);assertNull(r.get(1).request);assertNotNull(r.get(2).request);
        assertNotNull(r.get(3).request);assertNull(r.get(4).request);assertNull(r.get(5).request);
        assertEquals(SetupPermissionInventory.Grantability.MANAGER_AUTHORIZATION,r.get(4).grantability);
    }
    @Test public void specialAccessNeverUsesPermissionGrantBit()throws Exception{
        Platform p=new Platform().add("android.permission.SCHEDULE_EXACT_ALARM",2);
        p.granted.add("android.permission.SCHEDULE_EXACT_ALARM");
        SetupPermissionInventory.Entry e=SetupPermissionInventory.inspect(p).get(0);
        assertEquals(SetupPermissionInventory.State.DENIED,e.state);
        assertEquals(BackendOperations.AppOp.SCHEDULE_EXACT_ALARM,e.request.appOp);
        p.granted.add("SCHEDULE_EXACT_ALARM");
        assertEquals(SetupPermissionInventory.State.GRANTED,SetupPermissionInventory.inspect(p).get(0).state);
    }
    @Test public void failedReadbackIsNotDenialOrGrant()throws Exception{
        Platform p=new Platform().add("android.permission.DUMP",34);p.broken=true;
        SetupPermissionInventory.Entry e=SetupPermissionInventory.inspect(p).get(0);
        assertEquals(SetupPermissionInventory.State.READBACK_FAILED,e.state);assertNull(e.request);
    }
    @Test public void obsoleteStorageNeverDispatches()throws Exception{
        Platform p=new Platform().add("android.permission.READ_EXTERNAL_STORAGE",1).add("android.permission.WRITE_EXTERNAL_STORAGE",1);
        for(SetupPermissionInventory.Entry e:SetupPermissionInventory.inspect(p)){
            assertEquals(SetupPermissionInventory.State.UNSUPPORTED,e.state);assertNull(e.request);
        }
    }
    @Test public void stableWireIdsIncludeOnlyAppendedAlarm()throws Exception{
        BackendOperations.AppOp[] ops=BackendOperations.AppOp.values();
        for(int i=0;i<ops.length;i++){
            Parcel p=Parcel.obtain();try{
                BackendOperationWire.writeRequest(p,BackendOperations.allow(ops[i]));p.setDataPosition(0);
                p.enforceInterface(BackendOperationWire.DESCRIPTOR);assertEquals(1,p.readInt());
                assertEquals(2,p.readInt());assertEquals(i+1,p.readInt());
            }finally{p.recycle();}
        }
    }
    <T>T worker(Callable<T> work)throws Exception{
        FutureTask<T> f=new FutureTask<>(work);new Thread(f).start();return f.get(5,TimeUnit.SECONDS);
    }
    BackendHandoff handoff(SharedPreferences prefs){
        BackendHandoff h=new BackendHandoff(prefs);h.initialize(false);h.select(BackendHandoff.Mode.ROOT);return h;
    }
    @Test public void commandSuccessDoesNotFakeGrantAndBatchReleasesOnlyTerminal()throws Exception{
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(),0);
        BackendHandoff h=handoff(prefs);Platform p=new Platform().add("android.permission.DUMP",34);
        SetupPermissionBatch batch=new SetupPermissionBatch(prefs,h,p);
        BackendOperationConnection c=new BackendOperationConnection(){
            public BackendOperations.Reply execute(BackendOperations.Request r){assertNotNull(h.snapshot().operation);return new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[0]);}
            public void close(){}
        };
        assertEquals(SetupPermissionInventory.State.DENIED,worker(()->batch.run(BackendHandoff.Provider.ROOT,c)).get(0).state);
        assertFalse(h.snapshot().needsReconciliation());assertTrue(p.reads>=3);
        assertTrue(prefs.getString("permission_batch_v1","").contains("PERMISSION_BATCH"));
    }
    @Test public void unknownBatchPinsOriginalModeAndNeverRetries()throws Exception{
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(),0);
        BackendHandoff h=handoff(prefs);Platform p=new Platform().add("android.permission.DUMP",34).add("android.permission.READ_PHONE_STATE",1);
        final int[] count={0};
        BackendOperationConnection c=new BackendOperationConnection(){
            public BackendOperations.Reply execute(BackendOperations.Request r){
                count[0]++;h.select(BackendHandoff.Mode.NORMAL);
                return new BackendOperations.Reply(BackendOperations.Outcome.TIMED_OUT_UNKNOWN,true,null,new byte[0]);
            }
            public void close(){}
        };
        worker(()->new SetupPermissionBatch(prefs,h,p).run(BackendHandoff.Provider.ROOT,c));
        assertEquals(1,count[0]);assertTrue(h.snapshot().pending());
        new SetupPermissionBatch(prefs,h,p).recoverTerminal();
        assertTrue(h.snapshot().needsReconciliation());assertEquals(BackendHandoff.Mode.ROOT,h.snapshot().effective);
    }
    @Test public void pendingChoiceStopsRemainingCommandsAfterTerminalReply()throws Exception{
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(),0);
        BackendHandoff h=handoff(prefs);Platform p=new Platform().add("android.permission.DUMP",34).add("android.permission.READ_PHONE_STATE",1);
        final int[] count={0};
        BackendOperationConnection c=new BackendOperationConnection(){
            public BackendOperations.Reply execute(BackendOperations.Request r){
                count[0]++;h.select(BackendHandoff.Mode.NORMAL);
                return new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,new byte[0]);
            }
            public void close(){}
        };
        worker(()->new SetupPermissionBatch(prefs,h,p).run(BackendHandoff.Provider.ROOT,c));
        assertEquals(1,count[0]);assertFalse(h.snapshot().needsReconciliation());
        assertEquals(BackendHandoff.Mode.NORMAL,h.snapshot().effective);
    }
}
