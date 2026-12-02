package com.android.cts.kitsunebihome;
import android.content.Context;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=28)
public class ShizukuInstallRoutingRobolectricTest {
    Context c(){return RuntimeEnvironment.getApplication();}
    UpdateRebootBarrier barrier(){return UpdateRebootBarrier.forContext(c());}
    String reserve(){return barrier().reserveInstall("shizuku",c().getPackageName(),3);}
    @Test public void freshCannotClaimShizukuInstall(){assertNull(reserve());}
    @Test public void rootAndAdbModesCannotReserveShizuku(){
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);assertNull(reserve());
        BackendSetup.select(c(),BackendHandoff.Mode.ADB_HELPER);assertNull(reserve());
    }
    @Test public void normalReservationPinsShizukuNotAppAndSurvivesReload(){
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);String token=reserve();assertNotNull(token);
        assertEquals("shizuku",barrier().read().backend);
        assertEquals(BackendHandoff.Provider.SHIZUKU,BackendSetup.snapshot(c()).pinned);
        assertEquals(BackendHandoff.Choice.PENDING,BackendSetup.select(c(),BackendHandoff.Mode.ROOT));
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
        assertFalse(BackendSetup.canStart(c(),BackendHandoff.Provider.SHIZUKU));
        assertTrue(BackendSetup.matches(c(),BackendHandoff.Provider.SHIZUKU));
        assertFalse(barrier().finishInstall(UUID.randomUUID().toString()));
        assertEquals(token,BackendSetup.snapshot(c()).operation);
        assertTrue(barrier().finishInstall(token));
        assertEquals(BackendHandoff.Mode.ROOT,BackendSetup.snapshot(c()).effective);
    }
    @Test public void unknownInstallationCannotBeReleasedByRecovery(){
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);String token=reserve();assertNotNull(token);
        BackendSetup.select(c(),BackendHandoff.Mode.ADB_HELPER);
        assertEquals(UpdaterShellTransport.ReconcileStatus.UNKNOWN,UpdaterShellTransport.reconcile(c()));
        assertEquals(token,barrier().read().token);
        assertEquals(BackendHandoff.Provider.SHIZUKU,BackendSetup.snapshot(c()).pinned);
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
    }
    @Test public void shellJournalPreservesShizukuBackendIdentity()throws Exception{
        Properties p=new Properties();
        p.setProperty("schema","1");p.setProperty("token",UUID.randomUUID().toString());
        p.setProperty("backend","shizuku");p.setProperty("package","com.example.test");
        p.setProperty("version","3");p.setProperty("sha256",String.join("",Collections.nCopies(64,"a")));
        p.setProperty("size","128");p.setProperty("session","-1");
        p.setProperty("currentSignerSha256","["+String.join("",Collections.nCopies(64,"b"))+"]");
        UpdaterShellTransport.ShellRecord record=new UpdaterShellTransport.ShellRecord(p);
        assertEquals("shizuku",record.backend);assertFalse(record.terminalSuccess);
    }
}
