package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Looper;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Offline orchestration only. No APK install, root/ADB request, reboot or device mutation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE)
public class UpdaterOrchestrationTest {
    Context context;UpdaterStore store;
    static final String PKG="org.example.updateme";
    @Before public void setup()throws Exception {
        context=RuntimeEnvironment.getApplication();
        delete(context.getNoBackupFilesDir());context.getNoBackupFilesDir().mkdirs();
  // Existing installer tests model an upgraded installation, not unanswered fresh setup.
  context.getSharedPreferences("backend_setup",0).edit().clear().commit();
  context.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();
        RebootSchedule.prefs(context).edit().putInt(RebootSchedule.BACKEND,RebootAccess.ROOT).commit();
        store=new UpdaterStore(context);
    }
    static void delete(File f){if(f.isDirectory()){File[] files=f.listFiles();if(files!=null)for(File c:files)delete(c);}f.delete();}
    static class Fake implements UpdaterRunner.Dependencies {
        boolean play,busy,afterVerifyBusy;int installs,verifies,rechecks,closed;
        public long now(){return 1800000000000L;}
        public boolean play(String pkg){return play;}
        public void recover(){}
        public boolean busy(){return busy;}
        public UpdaterRunner.Verified verify(File f,UpdaterStore.Entry e,UpdaterSources.Candidate c)throws Exception {
            assertTrue(f.exists());verifies++;if(afterVerifyBusy)busy=true;
            return new UpdaterRunner.Verified(){
                public void recheck(){rechecks++;}
                public void close(){closed++;}
            };
        }
        public String install(UpdaterRunner.Verified v,String backend){installs++;return "Fake confirmed";}
    }
    static class Http implements UpdaterHttp.Transport {
        int requests;boolean fail;String metadata;Map<String,String> lastHeaders;
        public UpdaterHttp.Response get(String url,Map<String,String> headers)throws IOException {
            requests++;lastHeaders=new HashMap<>(headers);
            if(fail)throw new IOException("offline");
            String body=url.contains("api.github.com")?metadata:"fake APK bytes";
            return new UpdaterHttp.Response(200,Collections.singletonMap("ETag","etag-1"),
                new ByteArrayInputStream(body.getBytes("UTF-8")));
        }
    }
    void run(final Fake fake,final Http http)throws Exception {
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try{executor.submit(new Callable<Void>(){public Void call()throws Exception{
            UpdaterRunner.run(context,PKG,true,fake,http);return null;
        }}).get(10,TimeUnit.SECONDS);}finally{executor.shutdownNow();}
    }
    void direct()throws Exception{store.put(UpdaterStore.Entry.direct(PKG,"https://example.org/app.apk"));}
    @Test public void defaultsOffAndSelfSourceStable()throws Exception {
        assertFalse(store.nightlyEnabled());store.ensureSelf(context.getPackageName());
        UpdaterStore.Entry e=store.entries().get(0);assertEquals("SandwolfGames465",e.owner);
        assertEquals("KitsunebiHome",e.repo);String revision=e.revision;
        store.ensureSelf(context.getPackageName());assertEquals(revision,store.entries().get(0).revision);
    }
    @Test public void directIsVerifiedAndPrivateFileDeleted()throws Exception {
        direct();Fake fake=new Fake();Http http=new Http();run(fake,http);
        assertEquals(1,http.requests);assertEquals(1,fake.verifies);assertEquals(1,fake.rechecks);
        assertEquals(1,fake.installs);assertEquals(1,fake.closed);
        assertEquals(0,new File(context.getNoBackupFilesDir(),"updater-downloads").list().length);
        assertEquals("Fake confirmed",store.read().entries.get(PKG).status);
    }
    @Test public void playAlwaysSkipsBeforeNetwork()throws Exception {
        direct();Fake fake=new Fake();fake.play=true;Http http=new Http();run(fake,http);
        assertEquals(0,http.requests);assertEquals(0,fake.installs);
        assertTrue(store.read().entries.get(PKG).status.contains("Play"));
    }
    @Test public void busyDefersWithoutDownloadOrQueue()throws Exception {
        direct();Fake fake=new Fake();fake.busy=true;Http http=new Http();run(fake,http);
        assertEquals(0,http.requests);assertEquals(0,fake.installs);
        assertTrue(store.read().entries.get(PKG).status.contains("Deferred"));
    }
    @Test public void busyAfterVerifyNeverDispatchesAndClosesCandidate()throws Exception {
        direct();Fake fake=new Fake();fake.afterVerifyBusy=true;Http http=new Http();run(fake,http);
        assertEquals(1,fake.verifies);assertEquals(0,fake.installs);assertEquals(1,fake.closed);
        assertEquals(0,new File(context.getNoBackupFilesDir(),"updater-downloads").list().length);
    }
    @Test public void githubExceptionPersistsSharedBudgetAndAttempt()throws Exception {
        store.put(UpdaterStore.Entry.github(PKG,"example","repo",""));
        Fake fake=new Fake();Http http=new Http();http.fail=true;run(fake,http);
        UpdaterStore.State read=new UpdaterStore(context).read();
        assertEquals(1,read.budget.attempts.size());
        assertEquals(fake.now(),read.entries.get(PKG).github.lastAttempt);
        assertTrue(read.entries.get(PKG).github.nextBackgroundAt>fake.now());
        run(fake,http);assertEquals(1,http.requests);
        assertEquals(1,new UpdaterStore(context).read().budget.attempts.size());
    }
    @Test public void cacheCandidateAndEtagRoundTrip()throws Exception {
        store.put(UpdaterStore.Entry.github(PKG,"example","repo",""));
        store.edit(new UpdaterStore.Edit(){public void apply(UpdaterStore.State s)throws Exception{
            UpdaterSources.GithubCache g=s.entries.get(PKG).github;
            g.sourceKey="example/repo\n";g.etag="test-etag";g.lastAttempt=7;g.nextBackgroundAt=11;g.retryAt=13;
            g.candidate=new UpdaterSources.Candidate("https://example.org/latest.apk","latest.apk","v2",-1,20,null);
            s.budget.attempts.add(7L);s.budget.blockedUntil=21;
        }});
        UpdaterStore.State s=new UpdaterStore(context).read();UpdaterSources.GithubCache g=s.entries.get(PKG).github;
        assertEquals("test-etag",g.etag);assertEquals(7,g.lastAttempt);assertEquals(11,g.nextBackgroundAt);
        assertEquals(13,g.retryAt);assertEquals("latest.apk",g.candidate.name);assertEquals(21,s.budget.blockedUntil);
    }
    @Test public void sourceReplacementResetsCacheButNotBudgetOrRollback()throws Exception {
        store.put(UpdaterStore.Entry.github(PKG,"example","repo",""));
        store.edit(new UpdaterStore.Edit(){public void apply(UpdaterStore.State s){
            s.budget.attempts.add(10L);s.budget.blockedUntil=30;
            s.fdroidTimestamps.put("https://repo.example/repo\npin",100L);
            s.entries.get(PKG).github.etag="old";
        }});
        store.put(UpdaterStore.Entry.github(PKG,"example","other",""));
        UpdaterStore.State s=store.read();assertNull(s.entries.get(PKG).github.etag);
        assertEquals(30,s.budget.blockedUntil);assertEquals(Long.valueOf(100),s.fdroidTimestamps.get("https://repo.example/repo\npin"));
        store.remove(PKG);assertEquals(1,store.read().fdroidTimestamps.size());
    }
    @Test public void pinRequiresApprovalAndSurvivesRestart()throws Exception {
        try{UpdaterStore.Entry.fdroid(PKG,"https://example.org/repo",null);fail();}catch(IOException expected){}
        String pin="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        store.put(UpdaterStore.Entry.fdroid(PKG,"https://example.org/repo/index-v2.json",pin));
        UpdaterStore.Entry e=new UpdaterStore(context).read().entries.get(PKG);
        assertEquals(pin,e.approvedPin);assertEquals("https://example.org/repo",e.url);
    }
    @Test public void corruptionNeverResetsBudget()throws Exception {
        try(FileOutputStream out=new FileOutputStream(new File(context.getNoBackupFilesDir(),"updater-store.json"))){
            out.write("{broken".getBytes("UTF-8"));
        }
        try{store.read();fail("corruption accepted");}catch(Exception expected){}
    }
    @Test public void nextUsesLocalCalendarAndSkipsDstGap()throws Exception {
        TimeZone zone=TimeZone.getTimeZone("America/New_York");
        GregorianCalendar before=new GregorianCalendar(zone);before.clear();before.set(2027,Calendar.MARCH,13,12,0);
        GregorianCalendar after=new GregorianCalendar(zone);after.setTimeInMillis(UpdaterSchedule.next(before.getTimeInMillis(),zone));
        assertEquals(15,after.get(Calendar.DAY_OF_MONTH));assertEquals(2,after.get(Calendar.HOUR_OF_DAY));
        assertEquals(0,after.get(Calendar.MINUTE));
    }
    @Test public void nextAfterOccurrenceNeverReturnsSameDay()throws Exception {
        TimeZone zone=TimeZone.getTimeZone("UTC");GregorianCalendar before=new GregorianCalendar(zone);
        before.clear();before.set(2027,Calendar.JANUARY,2,2,0);
        GregorianCalendar after=new GregorianCalendar(zone);after.setTimeInMillis(UpdaterSchedule.next(before.getTimeInMillis(),zone));
        assertEquals(3,after.get(Calendar.DAY_OF_MONTH));assertEquals(2,after.get(Calendar.HOUR_OF_DAY));
    }
    @Test public void mainThreadIsRefusedBeforeAnyNetwork()throws Exception {
        direct();Http http=new Http();
        assertEquals(Looper.getMainLooper(),Looper.myLooper());
        try{UpdaterRunner.run(context,PKG,true,new Fake(),http);fail();}catch(IllegalStateException expected){}
        assertEquals(0,http.requests);
    }
    static void await(CountDownLatch latch)throws IOException {
        try{if(!latch.await(10,TimeUnit.SECONDS))throw new IOException("test latch timeout");}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("interrupted");}
    }
    void blockedPass(final String phase)throws Exception {
        if("metadata".equals(phase))store.put(UpdaterStore.Entry.github(PKG,"example","repo",""));
        else direct();
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        final Fake fake=new Fake(){
            boolean blocked;
            void block()throws IOException{if(!blocked){blocked=true;entered.countDown();await(release);}}
            @Override public boolean busy(){
                if("gap".equals(phase)&&installs>0)try{block();}catch(IOException e){throw new RuntimeException(e);}
                return super.busy();
            }
            @Override public UpdaterRunner.Verified verify(File file,UpdaterStore.Entry entry,UpdaterSources.Candidate source)throws Exception{
                if("verification".equals(phase))block();
                final UpdaterRunner.Verified value=super.verify(file,entry,source);
                return new UpdaterRunner.Verified(){
                    public void recheck()throws Exception{if("recheck".equals(phase))block();value.recheck();}
                    public void close()throws IOException{value.close();}
                };
            }
        };
        final Http http=new Http(){
            @Override public UpdaterHttp.Response get(String url,Map<String,String> headers)throws IOException{
                if("metadata".equals(phase)||"download".equals(phase)){
                    entered.countDown();await(release);
                    if("metadata".equals(phase))throw new IOException("offline metadata after release");
                }
                return super.get(url,headers);
            }
        };
        ExecutorService executor=Executors.newSingleThreadExecutor();
        Future<?> pass=executor.submit(new Callable<Void>(){public Void call()throws Exception{
            UpdaterRunner.run(context,PKG,true,fake,http);return null;
        }});
        UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(context);
        try{
            assertTrue("phase not reached "+phase,entered.await(10,TimeUnit.SECONDS));
            assertNull("countdown raced "+phase,UpdaterRunner.reserveCountdown(context,barrier));
            assertEquals(UpdateRebootBarrier.Kind.IDLE,barrier.read().kind);
        }finally{release.countDown();try{pass.get(10,TimeUnit.SECONDS);}finally{executor.shutdownNow();}}
        String token=UpdaterRunner.reserveCountdown(context,barrier);
        assertNotNull("pass did not release gate "+phase,token);assertTrue(barrier.cancelCountdown(token));
    }
    @Test public void metadataPassBlocksCountdown()throws Exception{blockedPass("metadata");}
    @Test public void downloadPassBlocksCountdown()throws Exception{blockedPass("download");}
    @Test public void verificationPassBlocksCountdown()throws Exception{blockedPass("verification");}
    @Test public void finalRecheckPassBlocksCountdown()throws Exception{blockedPass("recheck");}
    @Test public void betweenEntryGapBlocksCountdown()throws Exception{blockedPass("gap");}
    @Test public void countdownWinningFirstPreventsAnyMetadataOrDownload()throws Exception{
        store.put(UpdaterStore.Entry.github(PKG,"example","repo",""));
        UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(context);
        String token=UpdaterRunner.reserveCountdown(context,barrier);assertNotNull(token);
        Fake fake=new Fake();Http http=new Http();run(fake,http);
        assertEquals(0,http.requests);assertEquals(0,fake.verifies);assertEquals(0,fake.installs);
        assertEquals(UpdateRebootBarrier.Kind.COUNTDOWN,barrier.read().kind);
        assertTrue(barrier.cancelCountdown(token));
    }
    File passLock(){return new File(context.getNoBackupFilesDir(),"updater-run.lock");}
    String pythonProbe()throws Exception{
        String script="import fcntl,sys\nf=open(sys.argv[1],'a+b')\ntry:\n fcntl.lockf(f,fcntl.LOCK_EX|fcntl.LOCK_NB);print('free')\nexcept BlockingIOError:\n print('held')\n";
        java.lang.Process process=new ProcessBuilder("python3","-c",script,passLock().getAbsolutePath()).redirectErrorStream(true).start();
        try{
            assertTrue(process.waitFor(5,TimeUnit.SECONDS));
            BufferedReader out=new BufferedReader(new InputStreamReader(process.getInputStream(),"UTF-8"));
            String answer=out.readLine();assertEquals(0,process.exitValue());return answer;
        }finally{process.destroy();}
    }
    @Test public void localContendersNeverOpenAndCloseAnFdThatDropsPassOsLock()throws Exception{
        final UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(context);
        ExecutorService contender=Executors.newSingleThreadExecutor();
        try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(context)){
            assertNotNull(gate);assertNull(UpdaterRunner.PassGate.acquire(context));
            assertEquals("held",pythonProbe());
            contender.submit(new Callable<Void>(){public Void call()throws Exception{
                for(int i=0;i<30;i++){
                    assertNull(UpdaterRunner.PassGate.acquire(context));
                    assertNull(UpdaterRunner.reserveCountdown(context,barrier));
                }
                return null;
            }}).get(5,TimeUnit.SECONDS);
            assertEquals("held",pythonProbe());
        }finally{contender.shutdownNow();}
        assertEquals("free",pythonProbe());
    }
    @Test public void externalProcessCrashReleasesPassButUnknownInstallRemainsBusy()throws Exception{
        String script="import fcntl,sys\nf=open(sys.argv[1],'a+b')\nfcntl.lockf(f,fcntl.LOCK_EX)\nprint('held',flush=True)\nsys.stdin.read()\n";
        java.lang.Process process=new ProcessBuilder("python3","-c",script,passLock().getAbsolutePath()).redirectErrorStream(true).start();
        try{
            assertEquals("held",new BufferedReader(new InputStreamReader(process.getInputStream(),"UTF-8")).readLine());
            assertNull(UpdaterRunner.PassGate.acquire(context));
            assertNull(UpdaterRunner.reserveCountdown(context,UpdateRebootBarrier.forContext(context)));
            assertEquals("held",pythonProbe());
        }finally{process.destroy();assertTrue(process.waitFor(5,TimeUnit.SECONDS));}
        // OS lock death by itself permits a new pre-install pass, never durable install recovery.
        direct();Fake fake=new Fake();Http http=new Http();run(fake,http);
        assertEquals(1,http.requests);assertEquals(1,fake.installs);
        UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(context);
        String install=barrier.reserveInstall("app",PKG,2);assertNotNull(install);
        assertNull(UpdaterRunner.reserveCountdown(context,barrier));
        Fake blocked=new Fake();Http untouched=new Http();run(blocked,untouched);
        assertEquals(0,untouched.requests);assertEquals(0,blocked.installs);
        assertEquals(UpdateRebootBarrier.Kind.INSTALL,barrier.read().kind);
        assertEquals(install,barrier.read().token);
    }

}
