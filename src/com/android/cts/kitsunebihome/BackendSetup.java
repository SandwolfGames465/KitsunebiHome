package com.android.cts.kitsunebihome;

import android.content.Context;

/** Application-process setup routing, sharing the existing installer/countdown reservation token. */
final class BackendSetup {
    static final Object LOCK=new Object();
    private BackendSetup(){}
    static BackendHandoff journal(Context c){
        BackendHandoff h=new BackendHandoff(c.getSharedPreferences("backend_setup",0));
        // This marker was written by the previous launcher on its first launch, not by a grant check.
        // Existing durable reservations are also evidence of an already-used installation.
        boolean prior=c.getSharedPreferences("k",0).getBoolean("permOnboarded",false)
            ||UpdateRebootBarrier.forContext(c).read().kind==UpdateRebootBarrier.Kind.INSTALL
            ||UpdateRebootBarrier.forContext(c).read().kind==UpdateRebootBarrier.Kind.COUNTDOWN;
        h.initialize(prior);return h;
    }
    static BackendHandoff.Snapshot snapshot(Context c){synchronized(LOCK){UpdateRebootBarrier.forContext(c).recoverSetup();
        new SetupPermissionBatch(c.getSharedPreferences("backend_setup",0),journal(c),SetupPermissionInventory.android(c)).recoverTerminal();
        return journal(c).snapshot();}}
    static boolean matches(Context c,BackendHandoff.Provider provider){
        synchronized(LOCK){try{return BackendHandoff.permits(journal(c).snapshot().effective,provider);}
        catch(RuntimeException unavailable){return false;}}
    }
    static boolean canStart(Context c,BackendHandoff.Provider provider){
        synchronized(LOCK){try{UpdateRebootBarrier.forContext(c).recoverSetup();BackendHandoff.Snapshot s=journal(c).snapshot();
            return !s.needsReconciliation()&&!s.pending()&&BackendHandoff.permits(s.effective,provider);
        }catch(RuntimeException unavailable){return false;}}
    }
    static BackendHandoff.Provider provider(Context c,UpdateRebootBarrier.State s){
        if(s.kind==UpdateRebootBarrier.Kind.INSTALL){
            if("root".equals(s.backend))return BackendHandoff.Provider.ROOT;
            if("adb".equals(s.backend))return BackendHandoff.Provider.ADB;
            if("shizuku".equals(s.backend))return BackendHandoff.Provider.SHIZUKU;
            return BackendHandoff.Provider.APP;
        }
        if(s.kind==UpdateRebootBarrier.Kind.COUNTDOWN){
            int backend=RebootSchedule.prefs(c).getInt(RebootSchedule.BACKEND,RebootAccess.NONE);
            if(backend==RebootAccess.ROOT)return BackendHandoff.Provider.ROOT;
            if(backend==RebootAccess.ADB)return BackendHandoff.Provider.ADB;
            if(backend==RebootAccess.SYSTEM)return BackendHandoff.Provider.SYSTEM;
        }
        throw new IllegalStateException("Unidentified operation owner");
    }
    static BackendHandoff.Choice select(Context c,BackendHandoff.Mode mode){synchronized(LOCK){
        UpdateRebootBarrier hBarrier=UpdateRebootBarrier.forContext(c);hBarrier.recoverSetup();
        BackendHandoff h=journal(c);
        UpdateRebootBarrier.State active=UpdateRebootBarrier.forContext(c).read();
        if(active.kind==UpdateRebootBarrier.Kind.UNKNOWN)throw new IllegalStateException("Operation recovery unavailable");
        if(active.busy()&&!h.snapshot().needsReconciliation())h.begin(provider(c,active),active.token);
        return h.select(mode);
    }}
    /** Called before the durable operation reservation while holding LOCK. */
    static boolean reserve(Context c,UpdateRebootBarrier.State requested){
        try{BackendHandoff h=journal(c);h.begin(provider(c,requested),requested.token);return true;}
        catch(RuntimeException unavailable){return false;}
    }
    /** Only after the barrier has independently saved an idle state following verified completion. */
    static void terminal(Context c,String token){
        try{BackendHandoff h=journal(c);BackendHandoff.Snapshot s=h.snapshot();
            if(token!=null&&token.equals(s.operation)){
                h.reconcile(token,BackendHandoff.Evidence.VERIFIED_TERMINAL);
                if(h.snapshot().autoGrant)new android.os.Handler(android.os.Looper.getMainLooper())
                    .post(()->SetupPermissionRunner.maybeResume(c));
            }
        }catch(RuntimeException unavailable){/* Leave unknown work pinned, never infer completion. */}
    }
}
