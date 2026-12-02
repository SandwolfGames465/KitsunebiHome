package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import android.os.Looper;
import java.io.*;
import java.nio.channels.FileLock;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;

/** One serial background pass. Busy means defer, not queue an installer behind another installer. */
final class UpdaterRunner {
    private static final ReentrantLock RUN_GATE=new ReentrantLock();
    /** Whole-pass interlock. Gate BEFORE opening any fd for this stable inode.
     * POSIX closing even a losing local contender fd can drop our process-wide OS lock.
     * Never unlink the inode, wait, expire a pass, or infer an install is terminal here.
     */
    static final class PassGate implements Closeable {
        private final RandomAccessFile fd;
        private final FileLock held;
        private boolean closed;
        private PassGate(RandomAccessFile fd,FileLock held){this.fd=fd;this.held=held;}
        static PassGate acquire(Context c) {
            if(RUN_GATE.isHeldByCurrentThread()||!RUN_GATE.tryLock())return null;
            RandomAccessFile fd=null;FileLock held=null;boolean owned=false;
            try {
                File directory=c.getNoBackupFilesDir();
                if(!directory.isDirectory()&&!directory.mkdirs())return null;
                fd=new RandomAccessFile(new File(directory,"updater-run.lock"),"rw");
                held=fd.getChannel().tryLock();
                if(held==null)return null;
                PassGate gate=new PassGate(fd,held);owned=true;return gate;
            }catch(IOException|RuntimeException unavailable){return null;}
            finally {
                if(!owned){
                    try {if(held!=null)held.release();}catch(IOException ignored){}
                    try {if(fd!=null)fd.close();}catch(IOException ignored){}
                    finally {RUN_GATE.unlock();}
                }
            }
        }
        public void close()throws IOException {
            if(closed)return;
            if(!RUN_GATE.isHeldByCurrentThread())throw new IllegalStateException("Pass gate owner changed");
            closed=true;
            try {try{held.release();}finally{fd.close();}}
            finally {RUN_GATE.unlock();}
        }
    }
    /** Same interlock as the entire check/download/verify pass, held through reservation.
     * Once countdown wins, the durable barrier blocks a subsequently starting updater.
     */
    static String reserveCountdown(Context c,UpdateRebootBarrier barrier) {
        if(barrier==null)return null;
        try(PassGate gate=PassGate.acquire(c)){
            return gate==null?null:barrier.reserveCountdown();
        }catch(IOException|RuntimeException unavailable){return null;}
    }
    private static final ExecutorService WORKER=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
        new SynchronousQueue<Runnable>(),new ThreadFactory(){public Thread newThread(Runnable r){
            Thread t=new Thread(r,"updater-runner");t.setDaemon(true);return t;}});
    static volatile String status="Not checked";
    static volatile boolean running;
    interface Verified extends Closeable {void recheck()throws Exception;}
    interface Dependencies {
        long now();
        default UpdaterAutomaticPolicy.Connection network(Context c){return UpdaterAutomaticPolicy.network(c);}
        boolean play(String pkg)throws Exception;
        void recover()throws Exception;
        boolean busy();
        Verified verify(File file,UpdaterStore.Entry entry,UpdaterSources.Candidate source)throws Exception;
        String install(Verified candidate,String backend)throws Exception;
        default void metadata(UpdaterStore store,UpdaterStore.Entry entry,UpdaterSources.Candidate source,Context c,long now)throws Exception {}

    }
    static boolean submit(final Context context,final String packageName,final boolean manual,final Runnable finished) {
        final Context app=context.getApplicationContext()==null?context:context.getApplicationContext();
        try{WORKER.execute(new Runnable(){public void run(){
            try{UpdaterRunner.run(app,packageName,manual,new Production(app),new UpdaterHttp.HttpsTransport());}
            catch(Exception|LinkageError e){status="Updater unavailable. No completion assumed";}
            finally{if(finished!=null)finished.run();}
        }});return true;}catch(RejectedExecutionException busy){status="Updater already checking";return false;}
    }
    static void runDefault(Context context,String only,boolean manual)throws Exception {
        run(context,only,manual,new Production(context),new UpdaterHttp.HttpsTransport());
    }
    /** Worker-only, injectable for offline tests. Never invokes network/installer from the main thread. */
    static void run(Context c,String only,boolean manual,Dependencies deps,UpdaterHttp.Transport http)throws Exception {
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Updater needs a worker");
        try(PassGate gate=PassGate.acquire(c)){
            if(gate==null){status="Updater pass or countdown reservation is busy";return;}
            running=true;
            try{
                deps.recover();
                if(UpdateRebootBarrier.forContext(c).read().busy()){
                    status="Deferred. Another install or reboot is busy";return;
                }
                UpdaterStore store=new UpdaterStore(c);store.ensureSelf(c.getPackageName());
                UpdaterStore.State initial=store.read();
                for(UpdaterStore.Entry entry:initial.entries.values()){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Updater cancelled");
                    if(only!=null&&!only.equals(entry.packageName))continue;
                    if(!manual&&!store.nightlyEnabled())break;
                    check(c,store,entry,manual,deps,http);
                    if(deps.busy())break;
                }
            }finally{running=false;}
        }
    }
    private static void check(Context c,final UpdaterStore store,final UpdaterStore.Entry entry,boolean manual,
                              Dependencies deps,UpdaterHttp.Transport http)throws Exception {
        final long now=deps.now();
        try{
            if(deps.play(entry.packageName)){record(store,entry,"Skipped. Installed by Play",now);return;}
            if(deps.busy()){record(store,entry,"Deferred. Another install or reboot is busy",now);return;}
            final UpdaterStore.State state=store.read();
            final UpdaterSources sources=new UpdaterSources(http,state.budget);
            UpdaterSources.Candidate source;
            File directory=new File(c.getNoBackupFilesDir(),"updater-downloads");
            if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Private downloads unavailable");
            if(entry.type==UpdaterStore.Type.DIRECT)source=sources.direct(entry.url);
            else source=UpdaterMetadata.forInstall(c,store,entry,manual,http,now);
            if(deps.play(entry.packageName)){record(store,entry,"Skipped. Installed by Play",now);return;}
            // Observing source metadata never grants permission to download or install.
            deps.metadata(store,entry,source,c,now);
            if(deps.busy()){record(store,entry,"Deferred. Another install or reboot is busy",now);return;}
            if(!manual&&!automaticAllowed(c,store,entry,deps)){
                record(store,entry,"Deferred. Automatic updates off or network not allowed",now);return;
            }
            File download=sources.download(source,directory);
            try(Verified candidate=deps.verify(download,entry,source)){
                UpdaterStore.State fresh=store.read();
                if(!same(fresh.entries.get(entry.packageName),entry)||(!manual&&!fresh.nightlyEnabled)){
                    record(store,entry,"Deferred. Settings changed",now);return;
                }
                // Exact current signers, installed version and Play origin checked again by candidate
                // and each typed backend. Only backend durable reservation authorizes dispatch.
                candidate.recheck();
                if(deps.play(entry.packageName)){record(store,entry,"Skipped. Installed by Play",now);return;}
                if(deps.busy()){record(store,entry,"Deferred. Another install or reboot is busy",now);return;}
                record(store,entry,"Verifying installer result. Completion is not assumed",now);
                if(!manual&&!automaticAllowed(c,store,entry,deps)){
                    record(store,entry,"Deferred. Automatic updates off or network not allowed",now);return;
                }
                String result=deps.install(candidate,fresh.backend);
                record(store,entry,result,now);
            }finally{if(download.exists()&&!download.delete())status="Private download cleanup failed";}
        }catch(Exception failure){
            record(store,entry,deps.busy()?"Unknown or waiting for approval. Installer remains busy":
                "Check failed. "+safeMessage(failure),now);
        }
    }
    private static boolean automaticAllowed(Context c,UpdaterStore store,UpdaterStore.Entry entry,Dependencies deps)throws Exception {
        if(Thread.currentThread().isInterrupted())return false;
        UpdaterAutomaticPolicy.Connection connection=deps.network(c);
        UpdaterStore.State current=store.read();
        return same(current.entries.get(entry.packageName),entry)
            &&UpdaterAutomaticPolicy.allowed(c,current,entry.packageName,connection);
    }
    private static String safeMessage(Exception e){String m=e.getMessage();return m==null?e.getClass().getSimpleName():m.substring(0,Math.min(m.length(),180));}
    private static boolean same(UpdaterStore.Entry a,UpdaterStore.Entry b){return a!=null&&a.revision.equals(b.revision);}
    private static void record(UpdaterStore store,final UpdaterStore.Entry entry,final String text,final long now)throws Exception{
        status=text;store.edit(new UpdaterStore.Edit(){public void apply(UpdaterStore.State s){
            UpdaterStore.Entry current=s.entries.get(entry.packageName);
            if(same(current,entry)){current.status=text;current.checkedAt=now;}
        }});
    }
    private static final class Owned implements Verified {
        final UpdaterCandidate candidate;final Context context;final String revision;
        Owned(Context c,UpdaterCandidate v,String r){context=c;candidate=v;revision=r;}
        public void recheck()throws Exception{candidate.recheckInstalled(context);}
        public void close()throws IOException{candidate.close();}
    }
    private static final class Production implements Dependencies {
        final Context context;
        Production(Context c){context=c;}
        public long now(){return System.currentTimeMillis();}
        public void metadata(UpdaterStore store,UpdaterStore.Entry entry,UpdaterSources.Candidate source,Context c,long now)throws Exception {
            UpdaterAvailability.observed(store,entry,source,c,now);
        }
        public boolean play(String pkg)throws Exception{return "com.android.vending".equals(UpdaterCandidate.installed(context,pkg).installer);}
        public void recover(){new UpdaterInstaller(context).reconcile();UpdaterShellTransport.reconcile(context);}
        public boolean busy(){return UpdateRebootBarrier.forContext(context).read().busy();}
        public Verified verify(File file,UpdaterStore.Entry e,UpdaterSources.Candidate source)throws Exception{
            try(InputStream in=new FileInputStream(file)){
                return new Owned(context,UpdaterCandidate.verify(context,in,e.packageName,source.size,source.sha256),e.revision);
            }
        }
        public String install(Verified verified,String backend)throws Exception {
            Owned owned=(Owned)verified;
            // Normal never dispatches a standard installer from an automatic/download pass.
            // Explicit per-item review owns the later app-installer handoff.
            BackendHandoff.Snapshot mode=BackendSetup.snapshot(context);
            if(mode.pending()||mode.needsReconciliation())return "Deferred. Backend operation pending";
            if(mode.effective==BackendHandoff.Mode.NORMAL){
                // Existing explicit authorization only. No dialog, su/ADB fallback, or retry.
                UpdaterShell.Backend authorized=ShizukuInstallConnections.openAuthorized(context);
                if(authorized!=null)return silentResult(UpdaterShellTransport.installAuthorized(context,owned.candidate,authorized));
                new UpdaterPending(context).enqueue(owned.candidate,owned.revision,now());
                return "Downloaded. Pending explicit Android installer review";
            }
            int capability="adb".equals(backend)?RebootAccess.ADB:
                ("root".equals(backend)?RebootAccess.ROOT:RebootAccess.NONE);
            if(capability!=RebootAccess.NONE){
                UpdaterShell.Status result=UpdaterShellTransport.install(context,owned.candidate,capability,"root".equals(backend));
                // Shell may have consumed the single-use stream even before a failed reservation.
                // Never retry/fallback that candidate, and never start a second backend after uncertainty.
                return silentResult(result);
            }
            new UpdaterInstaller(context).install(owned.candidate);
            return "Waiting for approval or installer result. Reservation remains busy";
        }
        private static String silentResult(UpdaterShell.Status result){
            switch(result){
                case SUCCESS:return "Installed. Confirmed by installer";
                case BUSY:return "Deferred. Another install or reboot is busy";
                case UNKNOWN:return "Unknown. Installer remains busy";
                case NOT_SUPPORTED:return "Selected silent backend unavailable. Choose Android installer to retry";
                default:return "Installer refused. No completion assumed";
            }
        }

    }
}
