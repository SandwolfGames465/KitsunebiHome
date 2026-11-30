package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import java.io.*;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Metadata only. This class has NO candidate-byte, verifier or installer capability.
 * Every install-consent mode, including Off, permits this independent check.
 * Metadata availability is not proof of APK identity, signatures or installability.
 */
final class UpdaterAvailability {
    static volatile boolean pending;
    static volatile String status="Not checked";
    private static final AtomicLong refreshVersion=new AtomicLong();
    private static final AtomicBoolean started=new AtomicBoolean();
    private static final AtomicBoolean queued=new AtomicBoolean(), refreshQueued=new AtomicBoolean();
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor(new ThreadFactory(){
        public Thread newThread(Runnable r){Thread t=new Thread(r,"updater-availability");t.setDaemon(true);return t;}
    });
    static final class Installed {
        final long version;
        final String name;
        final boolean play;
        Installed(long v,String n,boolean p){version=v;name=n;play=p;}
    }
    interface Packages {Installed read(String pkg)throws Exception;}
    static Packages packages(final Context c){return new Packages(){public Installed read(String pkg)throws Exception{
        UpdaterCandidate.Installed installed=UpdaterCandidate.installed(c,pkg);
        PackageInfo info=c.getPackageManager().getPackageInfo(pkg,0);
        return new Installed(installed.version,info.versionName,"com.android.vending".equals(installed.installer));
    }};}
    static boolean any(UpdaterStore.State state){
        for(UpdaterStore.Entry e:state.entries.values())if(e.updatePending)return true;
        return false;
    }
    static void publish(UpdaterStore.State state){pending=any(state);UpdaterBadge.changed();}
    /** Cached UI read, never disk/network/PM on main. Errors retain previous known pending. */
    static void refresh(final Context c){
        refreshVersion.incrementAndGet();
        if(!refreshQueued.compareAndSet(false,true))return;
        WORKER.execute(new Runnable(){public void run(){long version=refreshVersion.get();try{
            UpdaterStore store=new UpdaterStore(c);
            reconcileInstalled(c,store);
        }catch(Exception unavailable){status="Availability unavailable. Known updates retained";}
        finally{
            refreshQueued.set(false);
            if(refreshVersion.get()!=version)refresh(c);
        }}});
    }
    static void start(final Context context){
        if(!started.compareAndSet(false,true))return;
        final Context c=context.getApplicationContext()==null?context:context.getApplicationContext();
        WORKER.execute(new Runnable(){public void run(){UpdaterAvailabilitySchedule.reschedule(c);}});
    }
    static boolean submit(final Context context,final String only,final boolean manual){
        if(!queued.compareAndSet(false,true))return false;
        final Context c=context.getApplicationContext()==null?context:context.getApplicationContext();
        WORKER.execute(new Runnable(){public void run(){
            try{UpdaterAvailability.run(c,only,manual,packages(c),new UpdaterHttp.HttpsTransport(),System.currentTimeMillis());}
            catch(Exception|LinkageError unavailable){status="Availability check deferred. Known updates retained";}
            finally{queued.set(false);}
        }});return true;
    }
    static void run(Context c,String only,boolean manual,Packages packages,UpdaterHttp.Transport http,long now)throws Exception{
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Availability needs a worker");
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Check cancelled");
        try(UpdaterRunner.PassGate gate=UpdaterRunner.PassGate.acquire(c)){
            if(gate==null){status="Availability deferred. Updater is busy";return;}
            if(UpdateRebootBarrier.forContext(c).read().busy()){status="Availability deferred. Install or reboot is busy";return;}
            UpdaterStore store=new UpdaterStore(c);store.ensureSelf(c.getPackageName());
            reconcileInstalled(packages,store);
            for(UpdaterStore.Entry e:store.entries()){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Check cancelled");
                if(only!=null&&!only.equals(e.packageName))continue;
                check(c,store,e,manual,packages,http,now);
            }
            publish(store.read());status=pending?"Updates available. APK verification still required":"Metadata check complete";
        }
    }
    static void check(Context c,final UpdaterStore store,final UpdaterStore.Entry e,boolean manual,
                      Packages packages,UpdaterHttp.Transport http,final long now)throws Exception{
        try{
            Installed installed=packages.read(e.packageName);
            if(installed.play){record(store,e,false,null,"Skipped. Installed by Play",now);return;}
            if(e.type==UpdaterStore.Type.DIRECT){
                record(store,e,null,null,"Direct APK has no separate version metadata. Use Update to download and verify explicitly",now);return;
            }
            final UpdaterSources.Candidate candidate=UpdaterMetadata.check(c,store,e,manual,http,now);
            // Source/installed state can change while metadata is in flight.
            installed=packages.read(e.packageName);
            if(installed.play){record(store,e,false,null,"Skipped. Installed by Play",now);return;}
            Boolean available=compare(candidate,installed);
            // Do not discard a previously observed higher release just because latest was retagged
            // or a source rolls its latest pointer backwards. Only installed state settles that.
            if(Boolean.FALSE.equals(available)&&e.updatePending&&!settled(e,installed))available=null;
            record(store,e,available,candidate,available==null
                ?"Release version cannot be compared without an APK. Known pending state retained"
                :available?"Potential newer release in metadata. APK not downloaded or verified":"No newer release in metadata",now);
        }catch(Exception failure){
            record(store,e,null,null,"Metadata check failed. Known pending state retained",now);
        }
    }
    static Boolean compare(UpdaterSources.Candidate candidate,Installed installed){
        if(candidate.versionCode>=0)return candidate.versionCode>installed.version;
        Integer order=releaseOrder(candidate.versionName,installed.name);
        return order==null?null:order>0;
    }
    /** GitHub tags are advisory release labels, NEVER Android versionCode or trust evidence.
     * Only plain numeric dotted versions (optional v prefix) are comparable; no filename guesses.
     */
    static Integer releaseOrder(String a,String b){
        if(a==null||b==null||a.length()>128||b.length()>128)return null;
        if(!a.matches("[vV]?[0-9]+(\\.[0-9]+){1,7}")||!b.matches("[vV]?[0-9]+(\\.[0-9]+){1,7}"))return null;
        String[] aa=a.replaceFirst("^[vV]","").split("\\.");
        String[] bb=b.replaceFirst("^[vV]","").split("\\.");
        for(int i=0;i<Math.max(aa.length,bb.length);i++){
            int order=new BigInteger(i<aa.length?aa[i]:"0").compareTo(new BigInteger(i<bb.length?bb[i]:"0"));
            if(order!=0)return order;
        }
        return 0;
    }
    static boolean same(UpdaterStore.Entry a,UpdaterStore.Entry b){return a!=null&&a.revision.equals(b.revision);}
    /** Null means unknown, never clear previously known pending because a source failed. */
    static void record(UpdaterStore store,final UpdaterStore.Entry e,final Boolean available,
                       final UpdaterSources.Candidate candidate,final String text,final long now)throws Exception{
        store.edit(new UpdaterStore.Edit(){public void apply(UpdaterStore.State state){
            UpdaterStore.Entry fresh=state.entries.get(e.packageName);
            if(!same(fresh,e))return;
            if(available!=null)fresh.updatePending=available;
            if(available!=null&&candidate!=null){
                boolean replace=!fresh.updatePending||fresh.availableName.isEmpty();
                if(fresh.availableVersion>=0&&candidate.versionCode>=fresh.availableVersion)replace=true;
                Integer order=releaseOrder(candidate.versionName,fresh.availableName);
                if(fresh.availableVersion<0&&order!=null&&order>=0)replace=true;
                if(replace){
                    fresh.availableVersion=candidate.versionCode;
                    String name=candidate.versionName==null?"":candidate.versionName;
                    fresh.availableName=name.length()>128?name.substring(0,128):name;
                }
            }
            fresh.availabilityStatus=text;fresh.availabilityCheckedAt=now;
        }});
        publish(store.read());
    }
    /** Called by ordinary install runner as well, including successful manual checks with Off.
     * A failed or unknown install does not clear. Installed-package observations settle it later.
     */
    static void observed(UpdaterStore store,UpdaterStore.Entry e,UpdaterSources.Candidate candidate,
                         Context c,long now)throws Exception{
        Installed installed=packages(c).read(e.packageName);
        Boolean available=installed.play?false:compare(candidate,installed);
        if(Boolean.FALSE.equals(available)&&e.updatePending&&!settled(e,installed))available=null;
        record(store,e,available,candidate,
            "Metadata observed. APK verification remains separate",now);
    }
    static boolean settled(UpdaterStore.Entry e,Installed installed){
        if(installed.play)return true;
        if(e.availableVersion>=0)return installed.version>=e.availableVersion;
        Integer order=releaseOrder(e.availableName,installed.name);return order!=null&&order<=0;
    }
    static void reconcileInstalled(Context c,UpdaterStore store)throws Exception{reconcileInstalled(packages(c),store);}
    static void reconcileInstalled(Packages packages,UpdaterStore store)throws Exception{
        for(UpdaterStore.Entry e:store.entries()){
            if(!e.updatePending)continue;
            try{
                Installed installed=packages.read(e.packageName);
                if(settled(e,installed))record(store,e,false,null,installed.play?"Skipped. Installed by Play":"Installed version is current",System.currentTimeMillis());
            }catch(Exception unavailable){/* Unknown installed state cannot clear another app's badge. */}
        }
        publish(store.read());
    }
}
