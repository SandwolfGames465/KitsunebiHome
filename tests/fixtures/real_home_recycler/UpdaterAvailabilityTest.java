package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Looper;
import android.app.job.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Production AtomicFile/source/gate logic, all HTTP fake and APK URLs forbidden. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class UpdaterAvailabilityTest {
    static final String APP="org.example.app",OTHER="org.example.other";
    static final long NOW=1800000000000L;
    Context context;UpdaterStore store;Http http;Packages packages;
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();
        delete(context.getNoBackupFilesDir());context.getNoBackupFilesDir().mkdirs();
        store=new UpdaterStore(context);http=new Http();packages=new Packages();
        UpdaterAvailability.pending=false;
    }
    static void delete(File f){if(f.isDirectory()){File[] list=f.listFiles();if(list!=null)for(File p:list)delete(p);}f.delete();}
    static class Packages implements UpdaterAvailability.Packages {
        final Map<String,UpdaterAvailability.Installed> rows=new HashMap<>();
        boolean fail;
        public UpdaterAvailability.Installed read(String pkg)throws Exception{
            if(fail)throw new IOException("PM unavailable");
            UpdaterAvailability.Installed i=rows.get(pkg);
            return i==null?new UpdaterAvailability.Installed(1,"0.2",false):i;
        }
        void set(String pkg,long code,String name,boolean play){rows.put(pkg,new UpdaterAvailability.Installed(code,name,play));}
    }
    static class Http implements UpdaterHttp.Transport {
        int requests;boolean fail,notModified;String tag="v0.3";Runnable during;
        final List<String> urls=new ArrayList<>();Map<String,String> headers;
        public UpdaterHttp.Response get(String url,Map<String,String> request)throws IOException{
            if(!url.startsWith("https://api.github.com/")||!url.endsWith("/releases/latest"))
                throw new AssertionError("Metadata path attempted a candidate or untrusted URL "+url);
            requests++;urls.add(url);headers=new HashMap<>(request);
            if(during!=null){Runnable run=during;during=null;run.run();}
            if(fail)throw new IOException("Offline");
            String body="{\"draft\":false,\"prerelease\":false,\"tag_name\":\""+tag+"\",\"assets\":[{\"name\":\"app.apk\",\"state\":\"uploaded\",\"size\":12,\"browser_download_url\":\"https://example.org/NEVER_REQUEST.apk\"}]}";
            return new UpdaterHttp.Response(notModified?304:200,Collections.singletonMap("ETag","fixture"),
                new ByteArrayInputStream(body.getBytes("UTF-8")));
        }
    }
    UpdaterStore.Entry github(String pkg)throws Exception{
        UpdaterStore.Entry e=UpdaterStore.Entry.github(pkg,"example","repo","");store.put(e);return e;
    }
    UpdaterSources.Candidate candidate(long code,String name)throws Exception{
        return new UpdaterSources.Candidate("https://example.org/NEVER_REQUEST.apk","app.apk",name,code,12,null);
    }
    void worker(final RunnableWithException task)throws Exception{
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try{executor.submit(new Callable<Void>(){public Void call()throws Exception{task.run();return null;}}).get(15,TimeUnit.SECONDS);}
        finally{executor.shutdownNow();}
    }
    interface RunnableWithException{void run()throws Exception;}
    void check(final String only,final boolean manual,final long now)throws Exception{
        worker(()->UpdaterAvailability.run(context,only,manual,packages,http,now));
    }
    void pending(UpdaterStore.Entry e,long code,String name)throws Exception{
        UpdaterAvailability.record(store,e,true,candidate(code,name),"Pending fixture",NOW);
    }
    @Test public void offDefaultStillRunsBackgroundSelfMetadataOnly()throws Exception{
        // Fresh store is Off. No install opt-in or setup acknowledgement is written.
        check(context.getPackageName(),false,NOW);
        assertEquals(1,http.requests);assertTrue(UpdaterAvailability.pending);
        assertTrue(store.read().entries.get(context.getPackageName()).updatePending);
        assertFalse(new File(context.getNoBackupFilesDir(),"updater-downloads").exists());
        assertFalse(UpdateRebootBarrier.forContext(context).read().busy());
    }
    @Test public void manualChecksSelfAndTrackedAndKeepsAggregate()throws Exception{
        github(APP);check(null,true,NOW);
        assertEquals(2,http.requests);assertTrue(store.read().entries.get(APP).updatePending);
        assertTrue(store.read().entries.get(context.getPackageName()).updatePending);
    }
    @Test public void successForOneCurrentAppDoesNotClearAnotherPendingApp()throws Exception{
        github(APP);check(null,true,NOW);http.tag="v0.2";
        packages.set(APP,2,"0.3",false);check(APP,true,NOW+61000);
        assertFalse(store.read().entries.get(APP).updatePending);assertTrue(UpdaterAvailability.pending);
        packages.set(context.getPackageName(),2,"0.3",false);check(context.getPackageName(),true,NOW+122000);
        assertFalse(UpdaterAvailability.pending);
    }
    @Test public void persistedPendingSurvivesStoreRecreation()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,7,"7.0");
        UpdaterStore.State reloaded=new UpdaterStore(context).read();
        assertTrue(UpdaterAvailability.any(reloaded));assertEquals(7,reloaded.entries.get(APP).availableVersion);
        UpdaterAvailability.pending=false;UpdaterAvailability.publish(reloaded);assertTrue(UpdaterAvailability.pending);
    }
    @Test public void networkErrorsNeverClearKnownPending()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,7,"7.0");http.fail=true;check(APP,true,NOW);
        assertTrue(store.read().entries.get(APP).updatePending);
        assertTrue(store.read().entries.get(APP).availabilityStatus.contains("failed"));
        assertTrue(UpdaterAvailability.pending);
    }
    @Test public void packageManagerErrorsNeverClearKnownPending()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,7,"7.0");packages.fail=true;check(APP,true,NOW);
        assertEquals(0,http.requests);assertTrue(UpdaterAvailability.pending);
    }
    @Test public void directUrlMetadataIsUnsupportedAndNeverRequestsApk()throws Exception{
        store.put(UpdaterStore.Entry.direct(APP,"https://example.org/app.apk"));
        check(APP,true,NOW);assertEquals(0,http.requests);
        assertTrue(store.read().entries.get(APP).availabilityStatus.contains("no separate version metadata"));
        assertFalse(UpdaterAvailability.pending);
    }
    @Test public void directUrlUnknownPreservesPreviouslyKnownPending()throws Exception{
        UpdaterStore.Entry e=UpdaterStore.Entry.direct(APP,"https://example.org/app.apk");store.put(e);
        pending(e,7,"7.0");check(APP,false,NOW);
        assertEquals(0,http.requests);assertTrue(UpdaterAvailability.pending);
    }
    @Test public void playOriginAlwaysSkippedBeforeMetadataAndClearsOnlyItself()throws Exception{
        UpdaterStore.Entry a=github(APP),b=github(OTHER);pending(a,7,"7.0");pending(b,7,"7.0");
        packages.set(APP,1,"0.2",true);check(APP,true,NOW);
        assertEquals(0,http.requests);assertFalse(store.read().entries.get(APP).updatePending);
        assertTrue(store.read().entries.get(OTHER).updatePending);
    }
    @Test public void playOriginChangingDuringRequestCannotCreatePending()throws Exception{
        github(APP);http.during=()->packages.set(APP,1,"0.2",true);check(APP,true,NOW);
        assertEquals(1,http.requests);assertFalse(store.read().entries.get(APP).updatePending);
    }
    @Test public void sourceReplacementDuringRequestRejectsOldObservation()throws Exception{
        github(APP);http.during=()->{try{store.put(UpdaterStore.Entry.github(APP,"newowner","newrepo",""));}catch(Exception e){throw new AssertionError(e);}};
        check(APP,true,NOW);UpdaterStore.Entry e=store.read().entries.get(APP);
        assertEquals("newowner",e.owner);assertFalse(e.updatePending);assertNull(e.github.candidate);
    }
    @Test public void failureStillPersistsSharedGithubBudgetAndAttempt()throws Exception{
        github(APP);http.fail=true;check(APP,false,NOW);
        UpdaterStore.State s=store.read();assertEquals(1,s.budget.attempts.size());
        assertEquals(NOW,s.entries.get(APP).github.lastAttempt);
        check(APP,false,NOW+1000);assertEquals(1,http.requests);
    }
    @Test public void conditional304ReusesMetadataWithoutCandidateRequest()throws Exception{
        github(APP);check(APP,true,NOW);http.notModified=true;check(APP,true,NOW+61000);
        assertEquals(2,http.requests);assertEquals("fixture",http.headers.get("If-None-Match"));
        assertTrue(store.read().entries.get(APP).updatePending);
    }
    @Test public void manualChecksCannotBypassExistingRateLimit()throws Exception{
        github(APP);check(APP,true,NOW);check(APP,true,NOW+1);
        assertEquals(1,http.requests);assertTrue(UpdaterAvailability.pending);
    }
    @Test public void mainThreadCannotStartMetadataIo()throws Exception{
        assertSame(Looper.getMainLooper(),Looper.myLooper());
        try{UpdaterAvailability.run(context,null,true,packages,http,NOW);fail();}
        catch(IllegalStateException expected){}
        assertEquals(0,http.requests);
    }
    @Test public void passGateBlocksCheckAndRebootCountdownCannotInterleave()throws Exception{
        github(APP);
        try(UpdaterRunner.PassGate held=UpdaterRunner.PassGate.acquire(context)){
            assertNotNull(held);check(APP,true,NOW);assertEquals(0,http.requests);
        }
        check(APP,true,NOW);assertEquals(1,http.requests);
    }
    @Test public void countdownReservationDefersAllMetadata()throws Exception{
        github(APP);assertNotNull(UpdaterRunner.reserveCountdown(context,UpdateRebootBarrier.forContext(context)));
        check(APP,true,NOW);assertEquals(0,http.requests);
    }
    @Test public void inFlightMetadataOwnsWholePassGate()throws Exception{
        github(APP);http.during=()->assertNull(UpdaterRunner.reserveCountdown(context,UpdateRebootBarrier.forContext(context)));
        check(APP,true,NOW);assertEquals(1,http.requests);
    }
    @Test public void cancelledPassDoesNotIssueNetworkOrClearPending()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,7,"7.0");
        worker(()->{Thread.currentThread().interrupt();
            try{UpdaterAvailability.run(context,APP,true,packages,http,NOW);fail();}
            catch(InterruptedIOException expected){}finally{Thread.interrupted();}
        });assertEquals(0,http.requests);assertTrue(store.read().entries.get(APP).updatePending);
    }
    @Test public void unknownReleaseLabelIsHonestAndRetainsPending()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,7,"7.0");http.tag="sunflower-release";check(APP,true,NOW);
        assertTrue(store.read().entries.get(APP).availabilityStatus.contains("cannot be compared"));
        assertTrue(UpdaterAvailability.pending);
    }
    @Test public void backwardsLatestPointerCannotClearKnownHigherRelease()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,-1,"0.4");http.tag="v0.1";check(APP,true,NOW);
        assertTrue(UpdaterAvailability.pending);assertEquals("0.4",store.read().entries.get(APP).availableName);
    }
    @Test public void lowerButStillNewerMetadataDoesNotDowngradeKnownTarget()throws Exception{
        UpdaterStore.Entry e=github(APP);pending(e,-1,"0.4");check(APP,true,NOW);
        assertTrue(UpdaterAvailability.pending);assertEquals("0.4",store.read().entries.get(APP).availableName);
    }
    @Test public void installedReconciliationClearsOnlyMatchingKnownVersion()throws Exception{
        UpdaterStore.Entry a=github(APP),b=github(OTHER);pending(a,7,"7.0");pending(b,8,"8.0");
        packages.set(APP,7,"7.0",false);packages.set(OTHER,7,"7.0",false);
        UpdaterAvailability.reconcileInstalled(packages,store);
        assertFalse(store.read().entries.get(APP).updatePending);assertTrue(UpdaterAvailability.pending);
        packages.set(OTHER,8,"8.0",false);UpdaterAvailability.reconcileInstalled(packages,store);
        assertFalse(UpdaterAvailability.pending);
    }
    @Test public void nonPendingMetadataCannotClearUnrelatedPending()throws Exception{
        UpdaterStore.Entry a=github(APP),b=github(OTHER);pending(a,7,"7.0");
        UpdaterAvailability.record(store,b,false,candidate(1,"0.2"),"Current",NOW);
        assertTrue(UpdaterAvailability.pending);
    }
    @Test public void fdroidVersionCodeWinsOverNonComparableVersionName()throws Exception{
        assertTrue(UpdaterAvailability.compare(candidate(8,"sunflower"),new UpdaterAvailability.Installed(7,"99.0",false)));
        assertFalse(UpdaterAvailability.compare(candidate(7,"new-name"),new UpdaterAvailability.Installed(7,"old-name",false)));
    }
    @Test public void githubTagIsNeverParsedAsAndroidVersionCode()throws Exception{
        assertTrue(UpdaterAvailability.compare(candidate(-1,"v0.3"),new UpdaterAvailability.Installed(500,"0.2",false)));
        assertNull(UpdaterAvailability.compare(candidate(-1,"release-600"),new UpdaterAvailability.Installed(1,"0.2",false)));
    }
    @Test public void comparatorHasBoundedConservativeDottedVersionGrammar(){
        assertEquals(Integer.valueOf(1),UpdaterAvailability.releaseOrder("v0.10","0.9"));
        assertEquals(Integer.valueOf(0),UpdaterAvailability.releaseOrder("0.2.0","0.2"));
        assertEquals(Integer.valueOf(-1),UpdaterAvailability.releaseOrder("1.2","2.1"));
        for(String tag:new String[]{"nightly","v2-beta","2.0-rc1","20261130","release/0.3","0.3+meta",""})
            assertNull(tag,UpdaterAvailability.releaseOrder(tag,"0.2"));
        assertNull(UpdaterAvailability.releaseOrder(null,"0.2"));
    }
    @Test public void staleRevisionCannotClearAReplacementEntry()throws Exception{
        UpdaterStore.Entry old=github(APP),fresh=github(APP);pending(fresh,7,"7.0");
        UpdaterAvailability.record(store,old,false,null,"Stale",NOW);
        assertTrue(store.read().entries.get(APP).updatePending);
    }
    @Test public void separateSchedulingWorksOnFreshOffDefaultWithoutForceOrBatteryBypass()throws Exception{
        UpdaterAvailabilitySchedule.reschedule(context);
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        JobInfo found=null;for(JobInfo j:scheduler.getAllPendingJobs())if(j.getId()==UpdaterAvailabilitySchedule.ID)found=j;
        assertNotNull(found);assertEquals(JobInfo.NETWORK_TYPE_ANY,found.getNetworkType());
        assertFalse(found.isRequireCharging());assertEquals(JobInfo.DEFAULT_INITIAL_BACKOFF_MILLIS,found.getInitialBackoffMillis());
        assertNotEquals(UpdaterSchedule.ID,found.getId());
        assertEquals(UpdaterAvailabilityJob.class.getName(),found.getService().getClassName());
    }
    @Test public void metadataStateCannotAlterAutomaticInstallConsentOrBackend()throws Exception{
        UpdaterStore.Entry e=github(APP);String before=new String(java.nio.file.Files.readAllBytes(new File(context.getNoBackupFilesDir(),"updater-store.json").toPath()),"UTF-8");
        pending(e,7,"7.0");
        org.json.JSONObject a=new org.json.JSONObject(before),b=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(new File(context.getNoBackupFilesDir(),"updater-store.json").toPath()),"UTF-8"));
        a.remove("entries");b.remove("entries");assertEquals(a.toString(),b.toString());
        assertEquals("app",store.read().backend);
    }
    byte[] fixture(String name)throws Exception{return java.nio.file.Files.readAllBytes(new File(System.getProperty("availability.fixture"),name).toPath());}
    UpdaterHttp.Transport fdroid(final boolean corrupt){return (url,headers)->{
        if(!url.equals("https://example.org/repo/entry.jar")&&!url.equals("https://example.org/repo/index-v2.json"))
            throw new AssertionError("F-Droid metadata requested candidate "+url);
        try{
            byte[] bytes=fixture(url.endsWith("entry.jar")?"entry.jar":"index-v2.json");
            if(corrupt&&url.endsWith("index-v2.json"))bytes=new byte[]{1,2,3};
            return new UpdaterHttp.Response(200,Collections.emptyMap(),new ByteArrayInputStream(bytes));
        }catch(Exception e){throw new IOException(e);}
    };}
    @Test public void fdroidUsesPinnedSignedChainAndRealVersionCodeWithoutApk()throws Exception{
        String pin=new String(fixture("pin.txt"),"UTF-8").trim();
        store.put(UpdaterStore.Entry.fdroid(APP,"https://example.org/repo",pin));
        worker(()->UpdaterAvailability.run(context,APP,false,packages,fdroid(false),NOW));
        UpdaterStore.Entry e=store.read().entries.get(APP);assertTrue(e.updatePending);assertEquals(7,e.availableVersion);
        assertEquals(Long.valueOf(NOW),store.read().fdroidTimestamps.get(e.repositoryKey()));
        assertFalse(new File(context.getNoBackupFilesDir(),"updater-downloads").exists());
    }
    @Test public void fdroidHashFailureKeepsKnownPendingAndDoesNotAdvanceTimestamp()throws Exception{
        String pin=new String(fixture("pin.txt"),"UTF-8").trim();
        UpdaterStore.Entry e=UpdaterStore.Entry.fdroid(APP,"https://example.org/repo",pin);store.put(e);pending(e,7,"7.0");
        worker(()->UpdaterAvailability.run(context,APP,true,packages,fdroid(true),NOW));
        assertTrue(UpdaterAvailability.pending);assertTrue(store.read().fdroidTimestamps.isEmpty());
    }
    @Test public void fdroidWrongApprovedPinRejectsChainWithoutClearingPending()throws Exception{
        UpdaterStore.Entry e=UpdaterStore.Entry.fdroid(APP,"https://example.org/repo",String.join("",Collections.nCopies(64,"a")));store.put(e);pending(e,7,"7.0");
        worker(()->UpdaterAvailability.run(context,APP,true,packages,fdroid(false),NOW));
        assertTrue(UpdaterAvailability.pending);assertTrue(store.read().fdroidTimestamps.isEmpty());
    }
    @Test public void fdroidMonotonicTimestampCannotRollBackInAvailabilityPath()throws Exception{
        String pin=new String(fixture("pin.txt"),"UTF-8").trim();
        UpdaterStore.Entry e=UpdaterStore.Entry.fdroid(APP,"https://example.org/repo",pin);store.put(e);pending(e,7,"7.0");
        store.edit(s->s.fdroidTimestamps.put(e.repositoryKey(),NOW+1000));
        worker(()->UpdaterAvailability.run(context,APP,true,packages,fdroid(false),NOW));
        assertTrue(UpdaterAvailability.pending);assertEquals(Long.valueOf(NOW+1000),store.read().fdroidTimestamps.get(e.repositoryKey()));
    }

    @Test public void backgroundMetadataForSelfAndTrackedIsIndependentInAllFourModes()throws Exception{
        github(APP);int expected=0;long now=NOW;
        for(UpdaterAutomaticPolicy.Mode mode:UpdaterAutomaticPolicy.Mode.values()){
            store.setAutomaticMode(mode);check(null,false,now);expected+=2;now+=86400001L;
            assertEquals(mode.label,expected,http.requests);
            assertTrue(store.read().entries.get(APP).updatePending);
            assertTrue(store.read().entries.get(context.getPackageName()).updatePending);
            assertEquals(mode,store.read().automaticUpdateMode);
            assertFalse(UpdateRebootBarrier.forContext(context).read().busy());
        }
        assertEquals(4,UpdaterAutomaticPolicy.Mode.values().length);
        assertFalse(new File(context.getNoBackupFilesDir(),"updater-downloads").exists());
    }
    @Test public void manualMetadataForSelfAndTrackedIsIndependentInAllFourModes()throws Exception{
        github(APP);int expected=0;long now=NOW;
        for(UpdaterAutomaticPolicy.Mode mode:UpdaterAutomaticPolicy.Mode.values()){
            store.setAutomaticMode(mode);check(null,true,now);expected+=2;now+=61001L;
            assertEquals(mode.label,expected,http.requests);assertEquals(mode,store.read().automaticUpdateMode);
            assertTrue(UpdaterAvailability.pending);
        }
    }

    @Test public void oneAmMetadataCanBeUsedAtTwoAmWithoutDefeatingThrottleOrOffConsent()throws Exception{
        github(APP);check(APP,false,NOW);
        UpdaterStore.Entry e=store.read().entries.get(APP);assertEquals(NOW,e.metadataSucceededAt);
        worker(()->{
            try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(context)){
                assertNotNull(gate);
                assertNotNull(UpdaterMetadata.forInstall(context,store,e,false,http,NOW+3600000));
            }
        });
        assertEquals(1,http.requests);assertFalse(store.read().nightlyEnabled);
        assertEquals(UpdaterAutomaticPolicy.Mode.OFF,store.read().automaticUpdateMode);
        assertEquals(1,store.read().budget.attempts.size());
        assertEquals(NOW,new UpdaterStore(context).read().entries.get(APP).metadataSucceededAt);
    }
    @Test public void manualCheckThenUpdateCanReuseJustAcceptedMetadataWithoutSecondRequest()throws Exception{
        github(APP);check(APP,true,NOW);UpdaterStore.Entry e=store.read().entries.get(APP);
        worker(()->{
            try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(context)){
                assertNotNull(gate);assertNotNull(UpdaterMetadata.forInstall(context,store,e,true,http,NOW+1));
            }
        });assertEquals(1,http.requests);
    }
    @Test public void failedAttemptCannotExtendSuccessfulMetadataCacheLifetime()throws Exception{
        github(APP);check(APP,true,NOW);http.fail=true;check(APP,true,NOW+61001);
        UpdaterStore.Entry e=store.read().entries.get(APP);assertEquals(NOW,e.metadataSucceededAt);
        worker(()->{
            try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(context)){
                assertNotNull(gate);
                try{UpdaterMetadata.forInstall(context,store,e,false,http,NOW+3*3600000+1);fail("Stale cache reused");}
                catch(IOException expected){}
            }
        });assertEquals(NOW,store.read().entries.get(APP).metadataSucceededAt);
    }
    @Test public void changedRevisionCannotReusePreviouslyAcceptedMetadata()throws Exception{
        UpdaterStore.Entry old=github(APP);check(APP,true,NOW);github(APP);
        worker(()->{
            try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(context)){
                assertNotNull(gate);
                try{UpdaterMetadata.forInstall(context,store,old,true,http,NOW+1);fail("Replaced source used");}
                catch(IOException expected){}
            }
        });assertEquals(1,http.requests);
    }

}
