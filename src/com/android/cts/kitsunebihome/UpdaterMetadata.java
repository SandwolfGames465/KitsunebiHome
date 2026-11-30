package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import java.io.*;
import java.util.*;

/** Shared audited source branch for metadata-only checks and the install runner.
 * Caller MUST own UpdaterRunner.PassGate. No candidate-byte fetch is exposed here.
 * GitHub cache/budget and F-Droid pin/timestamps stay in the same AtomicFile store.
 */
final class UpdaterMetadata {
    /** Reuse only a recent successfully accepted GitHub metadata result for an explicit/consented
     * install pass. Otherwise a 1 AM metadata check would consume the per-source throttle and
     * prevent the 2 AM installer from ever using that result. This issues NO new HTTP request,
     * does not change rate budgets and grants no download/install authorization. All APK and
     * current consent/network checks stay in UpdaterRunner. Failed attempts never refresh age.
     */
    static UpdaterSources.Candidate forInstall(Context c,UpdaterStore store,UpdaterStore.Entry e,
                                            boolean manual,UpdaterHttp.Transport http,long now)throws Exception{
        UpdaterStore.Entry fresh=store.read().entries.get(e.packageName);
        if(!UpdaterAvailability.same(fresh,e))throw new IOException("Source configuration changed");
        if(fresh.type==UpdaterStore.Type.GITHUB&&fresh.github.candidate!=null
            &&fresh.metadataSucceededAt>0&&fresh.metadataSucceededAt<=now&&now-fresh.metadataSucceededAt<=3*60*60*1000L
            &&(fresh.owner+"/"+fresh.repo+"\n"+fresh.regex).equals(fresh.github.sourceKey))return fresh.github.candidate;
        return check(c,store,fresh,manual,http,now);
    }
    /** Use only the already-audited bounded metadata adapters and persist rate/rollback history. */
    static UpdaterSources.Candidate check(Context c,final UpdaterStore store,final UpdaterStore.Entry e,
                                            boolean manual,UpdaterHttp.Transport http,long now)throws Exception{
        final UpdaterStore.State state=store.read();
        if(e.type==UpdaterStore.Type.GITHUB){
            boolean succeeded=false;
            try{
                UpdaterSources.Candidate result=new UpdaterSources(http,state.budget).github(e.owner,e.repo,e.regex,e.github,now,manual);
                succeeded=true;return result;
            }
            finally{final boolean success=succeeded;final long checked=now;store.edit(new UpdaterStore.Edit(){public void apply(UpdaterStore.State current){
                current.budget=state.budget;UpdaterStore.Entry fresh=current.entries.get(e.packageName);
                if(UpdaterAvailability.same(fresh,e)){
                    fresh.github=e.github;if(success)fresh.metadataSucceededAt=checked;
                }
            }});}
        }
        if(e.type!=UpdaterStore.Type.FDROID)throw new IOException("Direct APK has no metadata endpoint");
        Long prior=state.fdroidTimestamps.get(e.repositoryKey());
        File directory=new File(c.getNoBackupFilesDir(),"updater-metadata");
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Metadata directory unavailable");
        final UpdaterFdroidSource.Result result=new UpdaterFdroidSource(http).check(
            new UpdaterFdroidSource.Repository(e.url,e.approvedPin),e.packageName,Build.VERSION.SDK_INT,
            new HashSet<String>(Arrays.asList(Build.SUPPORTED_ABIS)),prior==null?0:prior,now,directory);
        store.edit(new UpdaterStore.Edit(){public void apply(UpdaterStore.State current){
            Long old=current.fdroidTimestamps.get(e.repositoryKey());
            current.fdroidTimestamps.put(e.repositoryKey(),Math.max(old==null?0:old,result.timestamp));
        }});
        return result.candidate;
    }
}
