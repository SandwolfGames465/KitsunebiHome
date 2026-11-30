package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.*;
import android.app.job.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static com.android.cts.kitsunebihome.UpdaterAutomaticPolicy.Mode.*;
import static com.android.cts.kitsunebihome.UpdaterAutomaticPolicy.Connection.*;

/** Offline policy/real-store/real-runner only, no APK installer or network connection. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE)
public class UpdaterAutomaticPolicyTest {
    Context app;UpdaterStore store;
    static final String OTHER="org.example.tracked";
    @Before public void before()throws Exception {
        app=RuntimeEnvironment.getApplication();
        delete(app.getNoBackupFilesDir());app.getNoBackupFilesDir().mkdirs();store=new UpdaterStore(app);
    }
    static void delete(File f){if(f.isDirectory()){File[] fs=f.listFiles();if(fs!=null)for(File c:fs)delete(c);}f.delete();}
    static class Fake implements UpdaterRunner.Dependencies {
        UpdaterAutomaticPolicy.Connection connection=UNMETERED;
        int downloads,verifies,installs,closed,networkReads;
        Runnable recheck;
        public long now(){return 1800000000000L;}
        public boolean play(String p){return false;}
        public void recover(){}
        public boolean busy(){return false;}
        public UpdaterAutomaticPolicy.Connection network(Context c){networkReads++;return connection;}
        public UpdaterRunner.Verified verify(File f,UpdaterStore.Entry e,UpdaterSources.Candidate src){
            verifies++;
            return new UpdaterRunner.Verified(){
                public void recheck(){if(recheck!=null)recheck.run();}
                public void close(){closed++;}
            };
        }
        public String install(UpdaterRunner.Verified c,String backend){installs++;return "Fake confirmed";}
    }
    static class Http implements UpdaterHttp.Transport {
        int metadata,apks;Runnable afterMetadata;
        public UpdaterHttp.Response get(String url,Map<String,String> headers)throws IOException {
            String body;
            if(url.contains("api.github.com")) {
                metadata++;if(afterMetadata!=null)afterMetadata.run();
                body="{\"draft\":false,\"prerelease\":false,\"tag_name\":\"v2\",\"assets\":[{\"name\":\"app.apk\",\"state\":\"uploaded\",\"browser_download_url\":\"https://example.org/app.apk\",\"size\":3}]}";
            }else{apks++;body="apk";}
            return new UpdaterHttp.Response(200,Collections.<String,String>emptyMap(),
                new ByteArrayInputStream(body.getBytes("UTF-8")));
        }
    }
    void pass(final String pkg,final boolean manual,final Fake f,final Http h)throws Exception {
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try{worker.submit(new Callable<Void>(){public Void call()throws Exception{
            UpdaterRunner.run(app,pkg,manual,f,h);return null;
        }}).get(10,TimeUnit.SECONDS);}finally{worker.shutdownNow();}
    }
    void direct(String pkg)throws Exception {store.put(UpdaterStore.Entry.direct(pkg,"https://example.org/app.apk"));}
    @Test public void exactFourLabelsAndTruthTable() {
        assertArrayEquals(new String[]{"Off","Over Wi-Fi only","Over any network","Limited cell data"},
            Arrays.stream(UpdaterAutomaticPolicy.Mode.values()).map(m->m.label).toArray(String[]::new));
        for(UpdaterAutomaticPolicy.Mode m:UpdaterAutomaticPolicy.Mode.values()) {
            for(UpdaterAutomaticPolicy.Connection n:UpdaterAutomaticPolicy.Connection.values()) {
                for(boolean self:new boolean[]{false,true}) {
                    boolean expected=n!=UNKNOWN&&m!=OFF&&(n==UNMETERED||m==ANY_NETWORK||(m==LIMITED_CELL&&self));
                    assertEquals(m+" "+n+" "+self,expected,UpdaterAutomaticPolicy.allows(m,n,self));
                }
            }
        }
    }
    NetworkCapabilities caps(int transport,boolean unmetered) {
        NetworkCapabilities caps=ShadowNetworkCapabilities.newInstance();
        caps.addTransportType(transport).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        if(unmetered)caps.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        else caps.removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        return caps;
    }
    @Test public void capabilitiesNotTransportNamesClassifyWifiEthernetCell() {
        for(int transport:new int[]{NetworkCapabilities.TRANSPORT_WIFI,NetworkCapabilities.TRANSPORT_ETHERNET,NetworkCapabilities.TRANSPORT_CELLULAR}) {
            assertEquals(UNMETERED,UpdaterAutomaticPolicy.capabilities(caps(transport,true)));
            assertEquals(METERED,UpdaterAutomaticPolicy.capabilities(caps(transport,false)));
        }
        assertEquals(UNKNOWN,UpdaterAutomaticPolicy.capabilities(null));
        assertEquals(UNKNOWN,UpdaterAutomaticPolicy.capabilities(caps(NetworkCapabilities.TRANSPORT_WIFI,true)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)));
    }
    @Test public void productionConnectivityLookupUsesActiveCapabilities() {
        ConnectivityManager cm=(ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);
        ShadowConnectivityManager shadow=Shadows.shadowOf(cm);
        for(int type:new int[]{ConnectivityManager.TYPE_WIFI,ConnectivityManager.TYPE_ETHERNET,ConnectivityManager.TYPE_MOBILE}) {
            shadow.clearAllNetworks();
            Network n=ShadowNetwork.newInstance(type);
            NetworkInfo info=ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,type,0,true,true);
            shadow.addNetwork(n,info);shadow.setActiveNetworkInfo(info);
            shadow.setNetworkCapabilities(n,caps(NetworkCapabilities.TRANSPORT_WIFI,true));
            assertEquals(UNMETERED,UpdaterAutomaticPolicy.network(app));
            shadow.setNetworkCapabilities(n,caps(NetworkCapabilities.TRANSPORT_WIFI,false));
            assertEquals(METERED,UpdaterAutomaticPolicy.network(app));
        }
        shadow.setActiveNetworkInfo(null);
        assertEquals(UNKNOWN,UpdaterAutomaticPolicy.network(app));
    }
    @Test public void modesRoundTripWithDurableAcknowledgementAndDoNotChangeBackend()throws Exception {
        store.setBackend("adb");
        for(UpdaterAutomaticPolicy.Mode m:UpdaterAutomaticPolicy.Mode.values()) {
            store.setAutomaticMode(m);UpdaterStore.State fresh=new UpdaterStore(app).read();
            assertEquals(m,fresh.automaticUpdateMode);assertTrue(fresh.automaticUpdatesAcknowledged);
            assertEquals(m!=OFF,fresh.nightlyEnabled);assertEquals("adb",fresh.backend);
        }
    }
    @Test public void freshStoreHasNoConsentAndCannotAutoInstall()throws Exception {
        UpdaterStore.State s=store.read();assertFalse(s.automaticUpdatesAcknowledged);
        assertEquals(OFF,s.automaticUpdateMode);assertFalse(s.nightlyEnabled);
        for(UpdaterAutomaticPolicy.Mode m:UpdaterAutomaticPolicy.Mode.values()){
            s.automaticUpdateMode=m;assertFalse(UpdaterAutomaticPolicy.allowed(app,s,app.getPackageName(),UNMETERED));
        }
    }
    void legacy(boolean ack)throws Exception {
        store.setBackend("app");
        File file=new File(app.getNoBackupFilesDir(),"updater-store.json");
        JSONObject j=new JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()),"UTF-8"));
        j.put("nightly",true);j.remove("automaticUpdateMode");j.remove("automaticUpdatesAcknowledged");
        if(ack)j.put("automaticUpdatesAcknowledged",true);
        java.nio.file.Files.write(file.toPath(),j.toString().getBytes("UTF-8"));
    }
    @Test public void ambiguousLegacyTrueRequiresSetupAndNeverBecomesAnyNetwork()throws Exception {
        legacy(false);UpdaterStore.State state=new UpdaterStore(app).read();
        assertFalse(state.automaticUpdatesAcknowledged);assertFalse(state.nightlyEnabled);
        assertEquals(WIFI_ONLY,state.automaticUpdateMode);
        assertFalse(UpdaterAutomaticPolicy.allowed(app,state,app.getPackageName(),METERED));
        assertFalse(UpdaterAutomaticPolicy.allowed(app,state,app.getPackageName(),UNMETERED));
    }
    @Test public void previouslyAcknowledgedLegacyTruePreservedWithoutScopeExpansion()throws Exception {
        legacy(true);UpdaterStore.State state=new UpdaterStore(app).read();
        assertTrue(state.automaticUpdatesAcknowledged);assertTrue(state.nightlyEnabled);
        assertEquals(WIFI_ONLY,state.automaticUpdateMode);
        assertFalse(UpdaterAutomaticPolicy.allowed(app,state,app.getPackageName(),METERED));
        assertTrue(UpdaterAutomaticPolicy.allowed(app,state,OTHER,UNMETERED));
    }
    @Test public void allModesGateRealRunnerSelfAndTrackedAtBothBoundaries()throws Exception {
        for(String pkg:new String[]{app.getPackageName(),OTHER}) {
            direct(pkg);
            for(UpdaterAutomaticPolicy.Mode m:UpdaterAutomaticPolicy.Mode.values()) {
                for(UpdaterAutomaticPolicy.Connection n:UpdaterAutomaticPolicy.Connection.values()) {
                    store.setAutomaticMode(m);Fake f=new Fake();f.connection=n;Http h=new Http();
                    pass(pkg,false,f,h);
                    boolean expected=UpdaterAutomaticPolicy.allows(m,n,pkg.equals(app.getPackageName()));
                    assertEquals(m+" "+n+" "+pkg,expected?1:0,h.apks);
                    assertEquals(expected?1:0,f.installs);
                    if(expected)assertEquals(2,f.networkReads);
                }
            }
        }
    }
    void github()throws Exception{store.put(UpdaterStore.Entry.github(OTHER,"example","repo",""));}
    @Test public void modeTurnedOffDuringMetadataPreventsApkDownload()throws Exception {
        github();store.setAutomaticMode(ANY_NETWORK);Fake f=new Fake();Http h=new Http();
        h.afterMetadata=()->{try{store.setAutomaticMode(OFF);}catch(Exception e){throw new RuntimeException(e);}};
        pass(OTHER,false,f,h);assertEquals(1,h.metadata);assertEquals(0,h.apks);assertEquals(0,f.installs);
    }
    @Test public void meteredNetworkArrivingDuringMetadataPreventsWifiOnlyApkDownload()throws Exception {
        github();store.setAutomaticMode(WIFI_ONLY);Fake f=new Fake();Http h=new Http();
        h.afterMetadata=()->f.connection=METERED;
        pass(OTHER,false,f,h);assertEquals(1,h.metadata);assertEquals(0,h.apks);assertEquals(0,f.installs);
    }
    @Test public void offDuringFinalCandidateRecheckPreventsInstallAndClosesBytes()throws Exception {
        direct(OTHER);store.setAutomaticMode(ANY_NETWORK);Fake f=new Fake();Http h=new Http();
        f.recheck=()->{try{store.setAutomaticMode(OFF);}catch(Exception e){throw new RuntimeException(e);}};
        pass(OTHER,false,f,h);assertEquals(1,h.apks);assertEquals(0,f.installs);assertEquals(1,f.closed);
    }
    @Test public void networkChangesAtFinalRecheckAreEnforced()throws Exception {
        for(UpdaterAutomaticPolicy.Connection after:new UpdaterAutomaticPolicy.Connection[]{METERED,UNKNOWN}) {
            direct(OTHER);store.setAutomaticMode(WIFI_ONLY);Fake f=new Fake();Http h=new Http();
            f.recheck=()->f.connection=after;
            pass(OTHER,false,f,h);assertEquals(1,h.apks);assertEquals(0,f.installs);assertEquals(1,f.closed);
        }
    }
    @Test public void changingAnyToLimitedAtFinalRecheckBlocksTrackedNotSelf()throws Exception {
        for(String pkg:new String[]{OTHER,app.getPackageName()}) {
            direct(pkg);store.setAutomaticMode(ANY_NETWORK);Fake f=new Fake();f.connection=METERED;Http h=new Http();
            f.recheck=()->{try{store.setAutomaticMode(LIMITED_CELL);}catch(Exception e){throw new RuntimeException(e);}};
            pass(pkg,false,f,h);assertEquals(1,h.apks);assertEquals(pkg.equals(OTHER)?0:1,f.installs);
        }
    }
    @Test public void manualExplicitInstallIgnoresAutomaticModeAndUnknownNetwork()throws Exception {
        direct(OTHER);
        for(UpdaterAutomaticPolicy.Mode m:UpdaterAutomaticPolicy.Mode.values()) {
            store.setAutomaticMode(m);Fake f=new Fake();f.connection=UNKNOWN;Http h=new Http();
            pass(OTHER,true,f,h);assertEquals(1,h.apks);assertEquals(1,f.installs);assertEquals(0,f.networkReads);
        }
    }
    @Test public void offCancelsAutomaticJobWithoutChangingRebootChoice()throws Exception {
        assertFalse(RebootSchedule.prefs(app).getBoolean(RebootSchedule.ENABLED,false));
        RebootSchedule.prefs(app).edit().putBoolean(RebootSchedule.ENABLED,true).commit();
        UpdaterSchedule.setMode(app,ANY_NETWORK);
        JobScheduler jobs=(JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        assertTrue(jobs.getAllPendingJobs().stream().anyMatch(j->j.getId()==UpdaterSchedule.ID));
        UpdaterSchedule.setMode(app,OFF);
        assertFalse(jobs.getAllPendingJobs().stream().anyMatch(j->j.getId()==UpdaterSchedule.ID));
        assertTrue(RebootSchedule.prefs(app).getBoolean(RebootSchedule.ENABLED,false));
        RebootSchedule.prefs(app).edit().remove(RebootSchedule.ENABLED).commit();
    }
}
