package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import android.os.Looper;
import org.json.*;
import java.util.*;

/** Worker-only setup batch. Own journal namespace and UUID, never an installer reservation.
 * An interrupted/in-flight batch remains pinned; negative readback cannot release it. */
final class SetupPermissionBatch {
    private static final String KEY="permission_batch_v1";
    private final SharedPreferences prefs;
    private final BackendHandoff handoff;
    private final SetupPermissionInventory.Platform platform;
    SetupPermissionBatch(SharedPreferences p,BackendHandoff h,SetupPermissionInventory.Platform a){
        if(p==null||h==null||a==null)throw new NullPointerException();
        prefs=p;handoff=h;platform=a;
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
            token=handoff.begin(provider);
            // A crash before this receipt strands the handoff, safely blocking rather than redispatching.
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
            String raw=prefs.getString(KEY,null);if(raw==null)return;
            try{
                JSONObject j=new JSONObject(raw);
                if(j.getInt("version")!=1||!j.getString("type").equals("PERMISSION_BATCH"))
                    throw new IllegalArgumentException("Wrong batch schema");
                String token=j.getString("token");UUID.fromString(token);
                BackendHandoff.Provider p=BackendHandoff.Provider.valueOf(j.getString("provider"));
                BackendHandoff.Snapshot s=handoff.snapshot();
                if("TERMINAL".equals(j.getString("phase"))&&token.equals(s.operation)&&s.pinned==p)
                    handoff.reconcile(token,BackendHandoff.Evidence.VERIFIED_TERMINAL);
            }catch(JSONException|IllegalArgumentException corrupt){throw new IllegalStateException("Setup batch recovery required",corrupt);}
        }
    }
    private void save(String token,BackendHandoff.Provider p,String phase,String permission){
        try{
            JSONObject j=new JSONObject();j.put("version",1);j.put("type","PERMISSION_BATCH");
            j.put("token",token);j.put("provider",p.name());j.put("phase",phase);
            j.put("permission",permission==null?JSONObject.NULL:permission);
            if(!prefs.edit().putString(KEY,j.toString()).commit())throw new IllegalStateException("Setup batch commit failed");
        }catch(JSONException failure){throw new IllegalStateException(failure);}
    }
}
