package com.android.cts.kitsunebihome;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** App-process single worker; provider acquisition is deferred until batch owns its journal. */
final class SetupPermissionRunner {
    interface Result {void done(String status,List<SetupPermissionInventory.Entry> entries);}
    private static final AtomicBoolean busy=new AtomicBoolean();
    static boolean isBusy(){return busy.get();}
    static boolean start(Context input,final Result callback){
        final Context c=input.getApplicationContext();
        final BackendHandoff.Snapshot s=BackendSetup.snapshot(c);
        // Normal authorization entry stays untouched; never bind Shizuku as a side effect here.
        if(s.pending()||s.needsReconciliation()
            ||s.effective!=BackendHandoff.Mode.ROOT&&s.effective!=BackendHandoff.Mode.ADB_HELPER)return false;
        if(!busy.compareAndSet(false,true))return false;
        Thread t=new Thread(()->{
            String status="Permission readback unavailable";
            List<SetupPermissionInventory.Entry> entries=Collections.emptyList();
            final BackendHandoff.Provider provider=s.effective==BackendHandoff.Mode.ROOT?BackendHandoff.Provider.ROOT:BackendHandoff.Provider.ADB;
            final BackendOperationConnection[] opened={null};
            BackendOperationConnection lazy=new BackendOperationConnection(){
                boolean acquisitionAttempted;
                public BackendOperations.Reply execute(BackendOperations.Request request){
                    if(opened[0]==null){
                        if(acquisitionAttempted)return new BackendOperations.Reply(BackendOperations.Outcome.REFUSED,false,null,new byte[0]);
                        acquisitionAttempted=true;
                        // Acquisition failure is provably before dispatch of the requested mutation.
                        try {
                            opened[0]=provider==BackendHandoff.Provider.ROOT?
                                RootOperationConnection.openExplicitly(c):AdbOperationConnection.openExplicitly(c);
                        } catch(RuntimeException denied){
                            return new BackendOperations.Reply(BackendOperations.Outcome.REFUSED,false,null,new byte[0]);
                        }
                    }
                    return opened[0].execute(request);
                }
                public void close(){if(opened[0]!=null)opened[0].close();}
            };
            try{
                SetupPermissionBatch batch=new SetupPermissionBatch(c.getSharedPreferences("backend_setup",0),
                    BackendSetup.journal(c),SetupPermissionInventory.android(c));
                entries=batch.run(provider,lazy);
                status=BackendSetup.journal(c).snapshot().needsReconciliation()?
                    "Permission setup needs operation reconciliation":
                    "Permission setup finished. Access below is verified, not assumed.";
            }catch(Exception|LinkageError failed){status="Permission setup unavailable. Existing grants kept.";}
            finally{
                lazy.close();busy.set(false);
                try {
                    BackendHandoff.Snapshot after=BackendSetup.journal(c).snapshot();
                    // Only a different queued choice gets a follow-on, never retry this failed mode.
                    if(after.autoGrant&&after.effective!=s.effective&&!after.needsReconciliation())
                        new Handler(Looper.getMainLooper()).post(()->maybeResume(c));
                } catch(RuntimeException unavailable){}
            }
            final String message=status;final List<SetupPermissionInventory.Entry> result=entries;
            if(callback!=null)new Handler(Looper.getMainLooper()).post(()->callback.done(message,result));
        },"permission-setup");
        t.setDaemon(true);
        try{t.start();return true;}catch(RuntimeException failed){busy.set(false);throw failed;}
    }
    /** Resume only a persisted explicit mode choice, never infer consent from grants or caches. */
    static void maybeResume(Context input){
        final Context c=input.getApplicationContext();
        BackendHandoff.Snapshot s;
        try{s=BackendSetup.snapshot(c);}catch(RuntimeException unavailable){return;}
        if(!s.autoGrant||s.pending()||s.needsReconciliation())return;
        if(s.effective==BackendHandoff.Mode.ADB_HELPER&&!AdbLoopback.authorized){
            AdbLoopback.setEnabled(c,true);
            AdbLoopback.request(c,null,ok->{if(ok)start(c,null);});
        }else start(c,null);
    }
    private SetupPermissionRunner(){}
}
