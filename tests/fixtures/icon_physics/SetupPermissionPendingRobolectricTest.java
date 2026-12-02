package com.android.cts.kitsunebihome;
import android.content.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.UUID;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=28)
public class SetupPermissionPendingRobolectricTest {
    SharedPreferences prefs(){return RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(),0);}
    @Test public void explicitRequestSurvivesOperationReconciliationAndProcessRecreation(){
        SharedPreferences p=prefs();BackendHandoff h=new BackendHandoff(p);h.initialize(false);
        assertFalse(h.snapshot().autoGrant);h.select(BackendHandoff.Mode.ROOT);
        String token=h.begin(BackendHandoff.Provider.ROOT);
        h.select(BackendHandoff.Mode.ADB_HELPER);
        h=new BackendHandoff(p);assertTrue(h.snapshot().autoGrant);assertTrue(h.snapshot().pending());
        h.reconcile(token,BackendHandoff.Evidence.VERIFIED_TERMINAL);
        assertTrue(h.snapshot().autoGrant);assertEquals(BackendHandoff.Mode.ADB_HELPER,h.snapshot().effective);
    }
    @Test public void setupCompletionConsumesOnlyItsOwnModeRequest(){
        SharedPreferences p=prefs();BackendHandoff h=new BackendHandoff(p);h.initialize(false);
        h.select(BackendHandoff.Mode.ROOT);String token=h.begin(BackendHandoff.Provider.ROOT);
        h.setupTerminal(token);assertFalse(h.snapshot().autoGrant);
        h.select(BackendHandoff.Mode.ROOT);token=h.begin(BackendHandoff.Provider.ROOT);
        h.select(BackendHandoff.Mode.ADB_HELPER);h.setupTerminal(token);
        assertTrue(h.snapshot().autoGrant);assertEquals(BackendHandoff.Mode.ADB_HELPER,h.snapshot().effective);
    }
    @Test public void normalSelectionCancelsOnlyUndispatchedGrantRequest(){
        BackendHandoff h=new BackendHandoff(prefs());h.initialize(false);
        h.select(BackendHandoff.Mode.ROOT);String token=h.begin(BackendHandoff.Provider.ROOT);
        h.select(BackendHandoff.Mode.NORMAL);assertFalse(h.snapshot().autoGrant);
        assertEquals(token,h.snapshot().operation);
        h.setupTerminal(token);assertFalse(h.snapshot().autoGrant);
    }
    @Test public void terminalReceiptRecoveryConsumesRequestButInflightNeverDoes()throws Exception{
        SharedPreferences p=prefs();BackendHandoff h=new BackendHandoff(p);h.initialize(false);h.select(BackendHandoff.Mode.ROOT);
        String token=h.begin(BackendHandoff.Provider.ROOT);
        org.json.JSONObject j=new org.json.JSONObject();j.put("version",1);j.put("type","PERMISSION_BATCH");j.put("token",token);j.put("provider","ROOT");j.put("phase","IN_FLIGHT");
        p.edit().putString("permission_batch_v1",j.toString()).commit();
        SetupPermissionBatch batch=new SetupPermissionBatch(p,h,new SetupPermissionInventoryRobolectricTest.Platform());
        batch.recoverTerminal();assertTrue(h.snapshot().needsReconciliation());assertTrue(h.snapshot().autoGrant);
        j.put("phase","TERMINAL");p.edit().putString("permission_batch_v1",j.toString()).commit();
        batch.recoverTerminal();assertFalse(h.snapshot().needsReconciliation());assertFalse(h.snapshot().autoGrant);
    }
}
