package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.UUID;

/** Durable single-operation journal. No provider calls, UX, or migration inference. */
final class BackendHandoff {
    enum Mode { UNSELECTED, LEGACY_UNSELECTED, NORMAL, ADB_HELPER, ROOT }
    enum Provider { SHIZUKU, ADB, ROOT, APP, SYSTEM }
    enum Choice { APPLIED, PENDING, ALREADY_PENDING }
    enum Evidence { VERIFIED_SUCCESS, VERIFIED_CANCELLED, VERIFIED_ERROR, VERIFIED_DENIED, VERIFIED_TERMINAL }
    static final class Snapshot {
        final Mode effective,requested;
        final String operation;
        final Provider pinned;
        final boolean answered,autoGrant;
        Snapshot(Mode e,Mode r,String o,Provider p,boolean a,boolean g){
            effective=e;requested=r;operation=o;pinned=p;answered=a;autoGrant=g;
        }
        boolean pending(){return requested!=effective;}
        boolean needsReconciliation(){return operation!=null;}
    }
    // App-process coordinator only. Privileged hosts never open this journal.
    private static final Object LOCK=new Object();
    private static final java.util.Map<SharedPreferences,Boolean> FAULTS=
        new java.util.WeakHashMap<SharedPreferences,Boolean>();
    private static final String KEY="backend_handoff_v1";
    private final SharedPreferences prefs;
    BackendHandoff(SharedPreferences p){if(p==null)throw new NullPointerException();prefs=p;}
    /** Caller must establish upgrade vs fresh from installation evidence, not current grants. */
    void initialize(boolean verifiedUpgrade){ synchronized(LOCK){
        if(prefs.contains(KEY)){read();return;}
        write(new Snapshot(verifiedUpgrade?Mode.LEGACY_UNSELECTED:Mode.UNSELECTED,
                verifiedUpgrade?Mode.LEGACY_UNSELECTED:Mode.UNSELECTED,null,null,false,false));
    }}
    Snapshot snapshot(){ synchronized(LOCK){return read();}}
    Choice select(Mode chosen){ synchronized(LOCK){
        if(chosen==null||chosen==Mode.UNSELECTED||chosen==Mode.LEGACY_UNSELECTED)
            throw new IllegalArgumentException("Explicit setup mode required");
        Snapshot s=read();
        // Replacement/cancel semantics are not inferred. A second pending choice cannot overwrite.
        if(s.pending())return Choice.ALREADY_PENDING;
        boolean active=s.operation!=null;
        write(new Snapshot(active?s.effective:chosen,chosen,s.operation,s.pinned,true,chosen==Mode.ROOT||chosen==Mode.ADB_HELPER));
        return active&&s.effective!=chosen?Choice.PENDING:Choice.APPLIED;
    }}
    /** Journal commit precedes dispatch. Returned token owns the entire operation lifetime. */
    String begin(Provider backend){return begin(backend,UUID.randomUUID().toString());}
    String begin(Provider backend,String durableToken){ synchronized(LOCK){
        if(durableToken==null||!UUID.fromString(durableToken).toString().equals(durableToken))
            throw new IllegalArgumentException("Invalid operation token");
        if(backend==null)throw new NullPointerException();
        Snapshot s=read();
        if(s.operation!=null||s.pending())throw new IllegalStateException("Operation reconciliation required");
        boolean permitted=permits(s.effective,backend);
        if(!permitted)throw new SecurityException("Backend is not selected");
        String token=durableToken;
        write(new Snapshot(s.effective,s.requested,token,backend,s.answered,s.autoGrant));
        return token;
    }}
    /** Not a timeout/callback acknowledgement. Caller must independently reconcile actual outcome. */
    void reconcile(String token,Evidence evidence){ synchronized(LOCK){
        if(evidence==null)throw new IllegalArgumentException("Verified terminal evidence required");
        Snapshot s=read();
        if(token==null||!token.equals(s.operation))throw new IllegalStateException("Stale operation");
        write(new Snapshot(s.requested,s.requested,null,null,s.answered,s.autoGrant));
    }}
    /** Known-terminal permission batch only. Do not consume a different pending mode's request. */
    void setupTerminal(String token){ synchronized(LOCK){
        Snapshot s=read();
        if(token==null||!token.equals(s.operation))throw new IllegalStateException("Stale setup batch");
        write(new Snapshot(s.requested,s.requested,null,null,s.answered,
            s.requested!=s.effective&&s.autoGrant));
    }}
    /** Interrupted across a verified kernel reboot, explicitly acknowledged, outcome unknown.
     * Suppress autoGrant even for a queued mode: acknowledgement is not consent to redispatch. */
    void setupAbandoned(String token){ synchronized(LOCK){
        Snapshot s=read();
        if(token==null||!token.equals(s.operation))throw new IllegalStateException("Stale setup batch");
        write(new Snapshot(s.requested,s.requested,null,null,s.answered,false));
    }}
    static boolean permits(Mode mode,Provider provider){
        return mode==Mode.LEGACY_UNSELECTED
            ||mode!=Mode.UNSELECTED&&provider==Provider.APP
            ||mode==Mode.NORMAL&&provider==Provider.SHIZUKU
            ||mode==Mode.ADB_HELPER&&provider==Provider.ADB
            ||mode==Mode.ROOT&&provider==Provider.ROOT;
    }
    private Snapshot read(){
        if(FAULTS.containsKey(prefs))throw new IllegalStateException("Backend storage requires recovery");
        String raw=prefs.getString(KEY,null);
        if(raw==null)throw new IllegalStateException("Installation origin not initialized");
        try{
            JSONObject j=new JSONObject(raw);
            if(!j.has("operation")||!j.has("provider"))throw new IllegalArgumentException();
            if(j.getInt("version")!=1)throw new IllegalArgumentException();
            Mode effective=Mode.valueOf(j.getString("effective"));
            Mode requested=Mode.valueOf(j.getString("requested"));
            String op=j.isNull("operation")?null:j.getString("operation");
            Provider pinned=j.isNull("provider")?null:Provider.valueOf(j.getString("provider"));
            boolean answered=j.getBoolean("answered");
            if(op!=null&&!UUID.fromString(op).toString().equals(op))throw new IllegalArgumentException();
            if(pinned!=null && !permits(effective,pinned))throw new IllegalArgumentException();
            if((op==null)!=(pinned==null)||(op!=null&&op.length()!=36)
                ||(effective!=requested&&op==null)
                ||(answered&&(requested==Mode.UNSELECTED||requested==Mode.LEGACY_UNSELECTED))
                ||(!answered&&(effective!=requested||
                    (effective!=Mode.UNSELECTED&&effective!=Mode.LEGACY_UNSELECTED))))
                throw new IllegalArgumentException();
            boolean autoGrant=j.optBoolean("autoGrant",false);
            if(autoGrant&&requested!=Mode.ROOT&&requested!=Mode.ADB_HELPER)throw new IllegalArgumentException();
            return new Snapshot(effective,requested,op,pinned,answered,autoGrant);
        }catch(JSONException|IllegalArgumentException e){
            // Corrupt journal must never erase an unknown active operation or enable a provider.
            throw new IllegalStateException("Backend journal requires recovery",e);
        }
    }
    private void write(Snapshot s){
        try{
            JSONObject j=new JSONObject();
            j.put("version",1);j.put("effective",s.effective.name());j.put("requested",s.requested.name());
            j.put("operation",s.operation==null?JSONObject.NULL:s.operation);
            j.put("provider",s.pinned==null?JSONObject.NULL:s.pinned.name());j.put("answered",s.answered);j.put("autoGrant",s.autoGrant);
            if(!prefs.edit().putString(KEY,j.toString()).commit()){
                // SharedPreferences may expose an uncommitted value in memory after failure.
                FAULTS.put(prefs,Boolean.TRUE);
                throw new IllegalStateException("Backend journal commit failed");
            }
        }catch(JSONException e){throw new IllegalStateException(e);}
    }
}
