package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import android.os.Looper;
import org.json.*;
import java.util.*;

/** Worker-only setup batch. Own journal namespace and UUID, never an installer reservation.
 * An interrupted/in-flight batch remains pinned; negative readback cannot release it. */
final class SetupPermissionBatch {
    private static final String KEY="permission_batch_v1";
    enum Recovery { NONE, WAITING_FOR_REBOOT, BOOT_UNAVAILABLE, READY }
    private static final Map<SharedPreferences,Boolean> FAULTS=new WeakHashMap<>();
    private final SetupBootIdentity.Source boot;
    private String runBoot;
    private final SharedPreferences prefs;
    private final BackendHandoff handoff;
    private final SetupPermissionInventory.Platform platform;
    SetupPermissionBatch(SharedPreferences p,BackendHandoff h,SetupPermissionInventory.Platform a){
        this(p,h,a,SetupBootIdentity.KERNEL);
    }
    SetupPermissionBatch(SharedPreferences p,BackendHandoff h,SetupPermissionInventory.Platform a,SetupBootIdentity.Source b){
        if(p==null||h==null||a==null||b==null)throw new NullPointerException();
        prefs=p;handoff=h;platform=a;boot=b;
    }
    List<SetupPermissionInventory.Entry> run(BackendHandoff.Provider provider,BackendOperationConnection connection)throws Exception{
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Worker required");
        if(provider!=BackendHandoff.Provider.ROOT&&provider!=BackendHandoff.Provider.ADB
            &&provider!=BackendHandoff.Provider.SHIZUKU)throw new SecurityException("Setup provider required");
        if(connection==null)throw new NullPointerException();
        List<SetupPermissionInventory.Entry> before=SetupPermissionInventory.inspect(platform);
        final String token;
        synchronized(BackendSetup.LOCK){
            recoverTerminal();
            BackendHandoff.Snapshot s=handoff.snapshot();
            if(s.effective==BackendHandoff.Mode.LEGACY_UNSELECTED)throw new SecurityException("Explicit setup mode required");
            if(s.needsReconciliation()||s.pending())throw new IllegalStateException("Operation reconciliation required");
            runBoot=SetupBootIdentity.valid(boot.read());
            token=UUID.randomUUID().toString();
            // Attribute this token durably BEFORE begin, closing the old orphan-token crash gap.
            save(token,provider,"PREPARED",null);
            handoff.begin(provider,token);
            save(token,provider,"ACTIVE",null);
        }
        for(SetupPermissionInventory.Entry entry:before){
            if(entry.state!=SetupPermissionInventory.State.DENIED||entry.request==null)continue;
            synchronized(BackendSetup.LOCK){
                BackendHandoff.Snapshot s=handoff.snapshot();
                if(!token.equals(s.operation)||s.pinned!=provider)throw new IllegalStateException("Lost setup ownership");
                if(s.pending())break;
                // This durable marker precedes any possible mutation.
                save(token,provider,"IN_FLIGHT",entry.permission);
            }
            BackendOperations.Reply reply;
            try{reply=connection.execute(entry.request);}
            catch(RuntimeException unknown){return SetupPermissionInventory.inspect(platform);}
            if(reply==null||reply.requiresReconciliation()
                ||reply.dispatched&&reply.outcome!=BackendOperations.Outcome.COMPLETED){
                // Still IN_FLIGHT. No retry/fallback and no terminal inference from readback.
                return SetupPermissionInventory.inspect(platform);
            }
            // Read actual state after each command even on nonzero exit. Never trust exit==0 as a grant.
            SetupPermissionInventory.inspect(platform);
            synchronized(BackendSetup.LOCK){save(token,provider,"ACTIVE",entry.permission);}
        }
        List<SetupPermissionInventory.Entry> after=SetupPermissionInventory.inspect(platform);
        synchronized(BackendSetup.LOCK){
            save(token,provider,"TERMINAL",null);
            recoverTerminal();
        }
        return after;
    }
    /** Only persisted terminal evidence may clear a matching permission-batch token after death. */
    void recoverTerminal(){
        synchronized(BackendSetup.LOCK){
            JSONObject j=read();if(j==null)return;
            if(matches(j)&&"TERMINAL".equals(j.optString("phase")))
                handoff.setupTerminal(j.optString("token"));
        }
    }
    /** A different kernel boot proves old processes dead, NOT that their commands succeeded.
     * Legacy records are anchored now; they require a later full reboot, never an assumed one. */
    Recovery recovery(){
        synchronized(BackendSetup.LOCK){
            recoverTerminal();
            JSONObject j=read();if(j==null||!matches(j))return Recovery.NONE;
            String phase=j.optString("phase");
            if("TERMINAL".equals(phase)||"ACKNOWLEDGED".equals(phase))return Recovery.NONE;
            String now=SetupBootIdentity.valid(boot.read());
            String then=j.isNull("bootId")?null:SetupBootIdentity.valid(j.optString("bootId",null));
            if(now==null)return Recovery.BOOT_UNAVAILABLE;
            if(then==null){
                try{j.put("bootId",now);persist(j);}catch(JSONException bad){throw new IllegalStateException(bad);}
                return Recovery.WAITING_FOR_REBOOT;
            }
            return now.equals(then)?Recovery.WAITING_FOR_REBOOT:Recovery.READY;
        }
    }
    /** Explicit acknowledgement only. No grant inference, retry, fallback, or automatic resume. */
    boolean acknowledge(String expectedToken){
        synchronized(BackendSetup.LOCK){
            if(recovery()!=Recovery.READY)return false;
            JSONObject j=read();
            if(j==null||!matches(j)||!j.optString("token").equals(expectedToken))return false;
            try{
                j.put("phase","ABANDONED");j.put("reason","KERNEL_REBOOT");
                persist(j); // A crash here stays pinned until another explicit acknowledgement.
                handoff.setupAbandoned(expectedToken);
                j.put("phase","ACKNOWLEDGED");persist(j);
                return true;
            }catch(JSONException bad){throw new IllegalStateException(bad);}
        }
    }
    private boolean matches(JSONObject j){
        BackendHandoff.Snapshot s=handoff.snapshot();
        return j.optString("token").equals(s.operation)&&j.optString("provider").equals(s.pinned==null?"":s.pinned.name());
    }
    private JSONObject read(){
        if(FAULTS.containsKey(prefs))throw new IllegalStateException("Setup batch storage requires recovery");
        String raw=prefs.getString(KEY,null);if(raw==null)return null;
        try{
            JSONObject j=new JSONObject(raw);
            if(j.getInt("version")!=1||!"PERMISSION_BATCH".equals(j.getString("type")))
                throw new IllegalArgumentException("Wrong batch schema");
            String token=j.getString("token");
            if(!UUID.fromString(token).toString().equals(token))throw new IllegalArgumentException("Invalid token");
            BackendHandoff.Provider p=BackendHandoff.Provider.valueOf(j.getString("provider"));
            if(p!=BackendHandoff.Provider.ROOT&&p!=BackendHandoff.Provider.ADB&&p!=BackendHandoff.Provider.SHIZUKU)
                throw new IllegalArgumentException("Invalid batch provider");
            String phase=j.getString("phase");
            if(!Arrays.asList("PREPARED","ACTIVE","IN_FLIGHT","TERMINAL","ABANDONED","ACKNOWLEDGED").contains(phase))
                throw new IllegalArgumentException("Invalid batch phase");
            if(j.has("bootId")&&!j.isNull("bootId")&&SetupBootIdentity.valid(j.getString("bootId"))==null)
                throw new IllegalArgumentException("Invalid boot identity");
            return j;
        }catch(JSONException|IllegalArgumentException corrupt){throw new IllegalStateException("Setup batch recovery required",corrupt);}
    }
    private void persist(JSONObject j){
        if(FAULTS.containsKey(prefs))throw new IllegalStateException("Setup batch storage requires recovery");
        if(!prefs.edit().putString(KEY,j.toString()).commit()){
            // commit() may expose uncommitted TERMINAL/ABANDONED in memory. Never trust it.
            FAULTS.put(prefs,Boolean.TRUE);
            throw new IllegalStateException("Setup batch commit failed");
        }
    }
    private void save(String token,BackendHandoff.Provider p,String phase,String permission){
        try{
            JSONObject j=new JSONObject();j.put("version",1);j.put("type","PERMISSION_BATCH");
            j.put("token",token);j.put("provider",p.name());j.put("phase",phase);
            j.put("permission",permission==null?JSONObject.NULL:permission);
            j.put("bootId",runBoot==null?JSONObject.NULL:runBoot);
            persist(j);
        }catch(JSONException failure){throw new IllegalStateException(failure);}
    }
}
