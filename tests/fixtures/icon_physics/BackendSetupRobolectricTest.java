package com.android.cts.kitsunebihome;

import android.content.Context;
import java.io.File;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendSetupRobolectricTest {
    Context c(){return RuntimeEnvironment.getApplication();}
    UpdateRebootBarrier barrier(){return UpdateRebootBarrier.forContext(c());}
    UpdateRebootBarrier oldBarrier(){return new UpdateRebootBarrier(new File(c().getNoBackupFilesDir(),"updater-barrier"));}
    void legacy(){c().getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();}
    @Test public void freshInitializationPrecedesOldOnboardingMarker(){
        assertEquals(BackendHandoff.Mode.UNSELECTED,BackendSetup.snapshot(c()).effective);
        legacy();
        assertEquals(BackendHandoff.Mode.UNSELECTED,BackendSetup.snapshot(c()).effective);
        assertFalse(BackendSetup.snapshot(c()).answered);
    }
    @Test public void previousInstallKeepsAutomationUntilExplicitChoice(){
        legacy();
        assertEquals(BackendHandoff.Mode.LEGACY_UNSELECTED,BackendSetup.snapshot(c()).effective);
        assertTrue(BackendSetup.canStart(c(),BackendHandoff.Provider.ADB));
        assertTrue(BackendSetup.canStart(c(),BackendHandoff.Provider.ROOT));
        assertFalse(BackendSetup.snapshot(c()).answered);
    }
    @Test public void normalCannotProbeRootOrUseCachedRoot(){
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
        RebootAccess.root=true;RebootAccess.rootUntil=Long.MAX_VALUE;
        final int[] calls={0};final boolean[] callback={false};
        RebootAccess.Shell original=RebootAccess.shell;
        RebootAccess.shell=new RebootAccess.Shell(){public boolean run(boolean reboot){calls[0]++;return true;}};
        try{
            RebootAccess.probeRoot(c(),new RebootAccess.Result(){public void done(boolean ok){assertFalse(ok);callback[0]=true;}});
            assertTrue(callback[0]);assertEquals(0,calls[0]);
            assertFalse(RebootAccess.ready(c(),RebootAccess.ROOT));
            assertFalse(BackendSetup.matches(c(),BackendHandoff.Provider.ADB));
        }finally{RebootAccess.shell=original;RebootAccess.root=false;RebootAccess.rootUntil=0;}
    }
    @Test public void freshCannotReservePrivilegedWork(){
        assertNull(barrier().reserveInstall("root",c().getPackageName(),3));
        assertNull(barrier().reserveInstall("adb",c().getPackageName(),3));
        assertEquals(UpdateRebootBarrier.Kind.IDLE,barrier().read().kind);
    }
    @Test public void selectedRootOperationPinsExactReservationAndAppliesAfterTerminal(){
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);
        String token=barrier().reserveInstall("root",c().getPackageName(),3);
        assertNotNull(token);assertEquals(token,BackendSetup.snapshot(c()).operation);
        assertEquals(BackendHandoff.Choice.PENDING,BackendSetup.select(c(),BackendHandoff.Mode.NORMAL));
        assertEquals(BackendHandoff.Mode.ROOT,BackendSetup.snapshot(c()).effective);
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).requested);
        assertTrue(BackendSetup.matches(c(),BackendHandoff.Provider.ROOT));
        assertFalse(BackendSetup.canStart(c(),BackendHandoff.Provider.ROOT));
        assertNull(barrier().reserveInstall("root",c().getPackageName(),3));
        assertFalse(barrier().finishInstall(java.util.UUID.randomUUID().toString()));
        assertEquals(token,BackendSetup.snapshot(c()).operation);
        assertTrue(barrier().finishInstall(token));
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
        assertNull(BackendSetup.snapshot(c()).operation);
    }
    @Test public void oldInFlightInstallIsAdoptedBeforeModeSelection(){
        String token=oldBarrier().reserveInstall("root",c().getPackageName(),3);
        assertNotNull(token);
        assertEquals(BackendHandoff.Choice.PENDING,BackendSetup.select(c(),BackendHandoff.Mode.NORMAL));
        BackendHandoff.Snapshot s=BackendSetup.snapshot(c());
        assertEquals(BackendHandoff.Mode.LEGACY_UNSELECTED,s.effective);
        assertEquals(token,s.operation);assertEquals(BackendHandoff.Provider.ROOT,s.pinned);
        assertTrue(barrier().finishInstall(token));
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
    }
    @Test public void existingBusyReservationDoesNotCreateUnrelatedJournalToken(){
        legacy();String token=oldBarrier().reserveInstall("adb",c().getPackageName(),3);
        assertNull(barrier().reserveInstall("root",c().getPackageName(),4));
        assertNull(BackendSetup.snapshot(c()).operation);
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);
        assertEquals(token,BackendSetup.snapshot(c()).operation);
    }
    @Test public void normalAppInstallerIsPinnedWithoutClaimingShizuku(){
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
        String token=barrier().reserveInstall("app",c().getPackageName(),3);
        assertNotNull(token);assertEquals(BackendHandoff.Provider.APP,BackendSetup.snapshot(c()).pinned);
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
        assertTrue(barrier().finishInstall(token));
        assertEquals(BackendHandoff.Mode.ROOT,BackendSetup.snapshot(c()).effective);
    }
    @Test public void countdownPinsSelectedProviderAndCancelIsTerminal(){
        BackendSetup.select(c(),BackendHandoff.Mode.ADB_HELPER);
        RebootSchedule.prefs(c()).edit().putInt(RebootSchedule.BACKEND,RebootAccess.ADB).commit();
        String token=barrier().reserveCountdown();assertNotNull(token);
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
        assertEquals(BackendHandoff.Provider.ADB,BackendSetup.snapshot(c()).pinned);
        assertTrue(barrier().cancelCountdown(token));
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
    }
    @Test public void requestedModeSurvivesReconstructionWithoutTimeoutRelease(){
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);
        String token=barrier().reserveInstall("root",c().getPackageName(),3);
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
        BackendHandoff rebuilt=new BackendHandoff(c().getSharedPreferences("backend_setup",0));
        assertEquals(token,rebuilt.snapshot().operation);
        assertEquals(BackendHandoff.Mode.ROOT,rebuilt.snapshot().effective);
        assertEquals(BackendHandoff.Choice.ALREADY_PENDING,BackendSetup.select(c(),BackendHandoff.Mode.ADB_HELPER));
        assertEquals(BackendHandoff.Mode.NORMAL,rebuilt.snapshot().requested);
    }
    static final class ProcessDeath extends Error {}
    void crashAt(String point){
        UpdateRebootBarrier.crashPoint=where->{if(point.equals(where))throw new ProcessDeath();};
    }
    void interruptedReservation(String point){
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);
        crashAt(point);
        try{barrier().reserveInstall("root",c().getPackageName(),3);fail("missing crash");}
        catch(ProcessDeath expected){}
        finally{UpdateRebootBarrier.crashPoint=null;}
    }
    @Test public void deathAfterPrepareBeforeJournalIsRecoverableWithoutDispatch(){
        interruptedReservation("prepared");
        assertEquals(UpdateRebootBarrier.Kind.PREPARED,barrier().read().kind);
        assertNull(BackendSetup.snapshot(c()).operation);
        assertEquals(UpdateRebootBarrier.Kind.IDLE,barrier().read().kind);
        assertNotNull(barrier().reserveInstall("root",c().getPackageName(),4));
    }
    @Test public void deathAfterJournalBeforeActivationReleasesOnlyUndispatchedToken(){
        interruptedReservation("journal");
        BackendHandoff raw=new BackendHandoff(c().getSharedPreferences("backend_setup",0));
        assertNotNull(raw.snapshot().operation);
        raw.select(BackendHandoff.Mode.NORMAL);
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
        assertNull(raw.snapshot().operation);
        assertEquals(UpdateRebootBarrier.Kind.IDLE,barrier().read().kind);
    }
    @Test public void deathAfterActivationRemainsPinnedAndNeverUsesTimeoutAsCompletion(){
        interruptedReservation("active");
        String token=barrier().read().token;
        assertEquals(UpdateRebootBarrier.Kind.INSTALL,barrier().read().kind);
        assertEquals(token,BackendSetup.snapshot(c()).operation);
        assertEquals(BackendHandoff.Choice.PENDING,BackendSetup.select(c(),BackendHandoff.Mode.NORMAL));
        assertEquals(BackendHandoff.Mode.ROOT,BackendSetup.snapshot(c()).effective);
        assertFalse(BackendSetup.canStart(c(),BackendHandoff.Provider.ROOT));
    }
    @Test public void deathAfterVerifiedTerminalReceiptAppliesPendingModeOnReconstruction(){
        BackendSetup.select(c(),BackendHandoff.Mode.ROOT);
        String token=barrier().reserveInstall("root",c().getPackageName(),3);
        BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
        crashAt("terminal");
        try{barrier().finishInstall(token);fail("missing crash");}
        catch(ProcessDeath expected){}
        finally{UpdateRebootBarrier.crashPoint=null;}
        assertEquals(UpdateRebootBarrier.Kind.IDLE,barrier().read().kind);
        assertEquals(token,new BackendHandoff(c().getSharedPreferences("backend_setup",0)).snapshot().operation);
        assertEquals(BackendHandoff.Mode.NORMAL,BackendSetup.snapshot(c()).effective);
        assertNull(BackendSetup.snapshot(c()).operation);
    }
}
