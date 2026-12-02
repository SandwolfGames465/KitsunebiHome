package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.SystemClock;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Cached adapter. UI callbacks only enqueue; PackageManager, journals and scheduling stay on worker. */
final class UpdaterController implements UpdaterSettings.Controller {
    private final Context context;
    private final ExecutorService worker=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(16),new ThreadFactory(){public Thread newThread(Runnable r){
            Thread t=new Thread(r,"updater-controller");t.setDaemon(true);return t;}});
    private final AtomicBoolean refreshing=new AtomicBoolean(),checking=new AtomicBoolean();
    private volatile long refreshedAt;
    private volatile String message="Reading updater state";
    private volatile UpdaterSettings.Snapshot cached=new UpdaterSettings.Snapshot(
        Collections.<UpdaterSettings.AppRow>emptyList(),"Reading updater state",true,false,"app","Not checked");
    private static UpdaterController singleton;
    static synchronized UpdaterController get(Context c){
        if(singleton==null)singleton=new UpdaterController(c);
        return singleton;
    }
    UpdaterController(Context c){
        context=c.getApplicationContext()==null?c:c.getApplicationContext();
        // Entry repair is queued, never AtomicFile/JobScheduler work from Activity.onCreate.
        enqueue(new Action(){public void run(){UpdaterSchedule.reschedule(context);UpdaterAvailabilitySchedule.reschedule(context);}});
    }
    interface Action{void run()throws Exception;}
    private boolean enqueue(final Action action) {
        try{worker.execute(new Runnable(){public void run(){
            try{action.run();}catch(Exception|LinkageError failure){message="Updater request failed. "+safe(failure);}
            finally{load();}
        }});return true;}catch(RejectedExecutionException busy){message="Updater settings are busy. Try again";return false;}
    }
    public UpdaterSettings.Snapshot snapshot(){
        if(SystemClock.elapsedRealtime()-refreshedAt>=1000)refresh();
        return cached;
    }
    void refresh(){
        if(!refreshing.compareAndSet(false,true))return;
        try{worker.execute(new Runnable(){public void run(){try{load();}finally{refreshing.set(false);}}});}
        catch(RejectedExecutionException busy){refreshing.set(false);}
    }
    private void load(){
        try{
            UpdaterStore store=new UpdaterStore(context);store.ensureSelf(context.getPackageName());
            new UpdaterInstaller(context).reconcile();UpdaterShellTransport.reconcile(context);
            UpdaterAvailability.reconcileInstalled(context,store);
            UpdaterStore.State state=store.read();UpdateRebootBarrier.State barrier=UpdateRebootBarrier.forContext(context).read();
            List<UpdaterPending.Item> pending=new UpdaterPending(context).list();
            List<UpdaterSettings.AppRow> rows=new ArrayList<>();
            for(UpdaterStore.Entry entry:state.entries.values()){
                String label=entry.packageName,pins="",rowStatus=entry.status+"\n"+entry.availabilityStatus;boolean play=false;
                try{
                    UpdaterCandidate.Installed installed=UpdaterCandidate.installed(context,entry.packageName);
                    play="com.android.vending".equals(installed.installer);
                    Set<String> current=UpdaterCandidate.fingerprints(installed.signers);
                    Set<String> displayed=current;
                    StringBuilder text=new StringBuilder();
                    for(String pin:displayed){if(text.length()>0)text.append('\n');text.append(UpdaterSettings.displayFingerprint(pin));}
                    pins=text.toString();
                    ApplicationInfo app=context.getPackageManager().getApplicationInfo(entry.packageName,0);
                    label=String.valueOf(context.getPackageManager().getApplicationLabel(app));
                }catch(Exception missing){rowStatus="Installed app unavailable. No fresh install is allowed";}
                if(entry.packageName.equals(barrier.packageName)&&barrier.kind==UpdateRebootBarrier.Kind.INSTALL)
                    rowStatus="Waiting for approval or unknown installer result. Reservation remains busy";
                String source=entry.type==UpdaterStore.Type.GITHUB?entry.owner+"/"+entry.repo:entry.url;
                // PackageInstaller currently persists a notification PendingIntent, not an approval
                // App-owned downloaded candidates require an explicit per-item action.
                boolean canReview=false;
                for(UpdaterPending.Item item:pending)if(item.packageName.equals(entry.packageName)){
                    if(item.revision.equals(entry.revision)){
                        rowStatus+="\nPending update "+item.version+". Downloaded, not installed";
                        canReview=!barrier.busy()&&!BackendSetup.snapshot(context).needsReconciliation();
                    }else rowStatus+="\nDownloaded candidate has an outdated source. Update to replace it";
                }
                rows.add(new UpdaterSettings.AppRow(entry.packageName,label,source,rowStatus,pins,play,canReview));
            }
            String access="app".equals(state.backend)?"Android decides whether approval is needed":
                "adb".equals(state.backend)?"Uses only your existing authorized ADB loopback. No fallback":
                "Uses only existing confirmed root access. No root request or fallback";
            cached=new UpdaterSettings.Snapshot(rows,message+"\n"+UpdaterRunner.status,
                checking.get()||UpdaterRunner.running||barrier.busy(),state.nightlyEnabled?state.automaticUpdateMode:UpdaterAutomaticPolicy.Mode.OFF,state.backend,access);
            refreshedAt=SystemClock.elapsedRealtime();
        }catch(Exception|LinkageError failure){
            UpdaterSettings.Snapshot previous=cached;
            cached=new UpdaterSettings.Snapshot(previous.apps,"Updater state unavailable. No completion assumed",
                true,previous.automaticMode,previous.backend,previous.accessStatus);
            refreshedAt=SystemClock.elapsedRealtime();
        }
    }
    public void update(String pkg){start(pkg);}
    public void updateAll(){start(null);}
    private void start(final String pkg){
        if(!checking.compareAndSet(false,true))return;
        if(!enqueue(new Action(){public void run()throws Exception{
            boolean submitted=false;
            try {
            if(UpdateRebootBarrier.forContext(context).read().busy()){
                checking.set(false);message="Deferred. Another install or reboot is busy";return;
            }
            message="Checking updates";
            submitted=UpdaterRunner.submit(context,pkg,true,new Runnable(){public void run(){
                checking.set(false);message="Update check ended";refresh();
            }});
            if(!submitted)message="Updater already checking";
            }finally{if(!submitted)checking.set(false);}
        }}))checking.set(false);
    }
    public void add(final UpdaterSettings.SourceDraft draft){
        enqueue(new Action(){public void run()throws Exception{
            idle();UpdaterCandidate.Installed installed=UpdaterCandidate.installed(context,draft.packageName);
            if("com.android.vending".equals(installed.installer))throw new IOException("Play-installed app skipped");
            UpdaterCandidate.fingerprints(installed.signers); // Require readable CURRENT installed signer set; no manual APK pin.
            UpdaterStore.Entry entry;
            if(UpdaterSettings.GITHUB.equals(draft.type)){
                String[] parts=draft.location.split("/",-1);
                entry=UpdaterStore.Entry.github(draft.packageName,parts[0],parts[1],draft.assetRegex);
            }else if(UpdaterSettings.DIRECT.equals(draft.type))entry=UpdaterStore.Entry.direct(draft.packageName,draft.location);
            else if(UpdaterSettings.FDROID.equals(draft.type))entry=UpdaterStore.Entry.fdroid(draft.packageName,draft.location,draft.repositoryFingerprint);
            else throw new IOException("Unsupported source");
            new UpdaterStore(context).put(entry);message="Source saved";
        }});
    }
    public void setBackend(final String backend){enqueue(new Action(){public void run()throws Exception{
        idle();new UpdaterStore(context).setBackend(backend);message="Install method saved";
    }});}
    public void setNightly(final boolean enabled){enqueue(new Action(){public void run()throws Exception{
        UpdaterSchedule.setEnabled(context,enabled);message=enabled?"Nightly updates enabled":"Nightly updates off";
    }});}
    public void setAutomaticMode(final UpdaterAutomaticPolicy.Mode mode){enqueue(new Action(){public void run()throws Exception{
        UpdaterSchedule.setMode(context,mode);message="Automatic updates "+mode.label;
    }});}
    public void approve(final String pkg){enqueue(new Action(){public void run()throws Exception{
        idle();
        try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(context)){
            if(gate==null)throw new IOException("Update pass is busy");
            BackendHandoff.Snapshot mode=BackendSetup.snapshot(context);
            if(mode.pending()||mode.needsReconciliation())throw new IOException("Backend operation pending");
            UpdaterStore.Entry entry=new UpdaterStore(context).read().entries.get(pkg);
            if(entry==null)throw new IOException("Update source removed");
            UpdaterPending queue=new UpdaterPending(context);
            UpdaterPending.Item selected=null;
            for(UpdaterPending.Item item:queue.list())if(item.packageName.equals(pkg))selected=item;
            if(selected==null)throw new IOException("No downloaded candidate pending");
            try(UpdaterCandidate candidate=queue.verify(context,selected.id,entry.revision)){
                // No root/ADB fallback. This explicit action uses Android's standard session.
                new UpdaterInstaller(context).install(candidate);
            }
            queue.remove(selected.id);
            message="Handed to Android installer. Await its result or approval notification";
        }
    }});}
    private void idle()throws IOException{
        if(checking.get()||UpdaterRunner.running||UpdateRebootBarrier.forContext(context).read().busy())throw new IOException("Updater or reboot is busy");
    }
    private static String safe(Throwable t){String s=t.getMessage();return s==null?t.getClass().getSimpleName():s.substring(0,Math.min(s.length(),140));}
}
