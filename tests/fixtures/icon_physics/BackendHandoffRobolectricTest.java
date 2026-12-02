package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendHandoffRobolectricTest {
    SharedPreferences prefs(){return RuntimeEnvironment.getApplication().getSharedPreferences("handoff",0);}
    BackendHandoff fresh(){BackendHandoff h=new BackendHandoff(prefs());h.initialize(false);return h;}
    @Test public void freshNeedsExplicitChoice(){
        BackendHandoff h=fresh();assertEquals(BackendHandoff.Mode.UNSELECTED,h.snapshot().effective);
        assertFalse(h.snapshot().answered);
        for(BackendHandoff.Provider p:BackendHandoff.Provider.values()){
            try{h.begin(p);fail();}catch(SecurityException expected){}
        }
    }
    @Test public void upgradePreservesPreferencesAndHasNoNormalClaim(){
        prefs().edit().putBoolean("automation",true).putString("old_grants","preserve").commit();
        BackendHandoff h=new BackendHandoff(prefs());h.initialize(true);
        assertEquals(BackendHandoff.Mode.LEGACY_UNSELECTED,h.snapshot().effective);
        assertFalse(h.snapshot().answered);assertTrue(prefs().getBoolean("automation",false));
        assertEquals("preserve",prefs().getString("old_grants",null));
        h.initialize(false);assertEquals(BackendHandoff.Mode.LEGACY_UNSELECTED,h.snapshot().effective);
    }
    @Test public void openingAndRestartingCannotAnswerSetup(){
        BackendHandoff h=fresh();new BackendHandoff(prefs()).snapshot();
        assertFalse(h.snapshot().answered);
    }
    @Test public void idleChoicePersistsAndRoutesStrictly(){
        BackendHandoff h=fresh();assertEquals(BackendHandoff.Choice.APPLIED,h.select(BackendHandoff.Mode.NORMAL));
        h=new BackendHandoff(prefs());assertTrue(h.snapshot().answered);
        for(BackendHandoff.Provider p:new BackendHandoff.Provider[]{BackendHandoff.Provider.ROOT,BackendHandoff.Provider.ADB}){
            try{h.begin(p);fail();}catch(SecurityException expected){}
        }
        assertNotNull(h.begin(BackendHandoff.Provider.SHIZUKU));
    }
    @Test public void activeLegacyRemainsLegacyUntilReconciled(){
        BackendHandoff h=new BackendHandoff(prefs());h.initialize(true);
        String token=h.begin(BackendHandoff.Provider.ROOT);
        assertEquals(BackendHandoff.Choice.PENDING,h.select(BackendHandoff.Mode.NORMAL));
        BackendHandoff.Snapshot s=h.snapshot();
        assertEquals(BackendHandoff.Mode.LEGACY_UNSELECTED,s.effective);
        assertEquals(BackendHandoff.Mode.NORMAL,s.requested);assertEquals(BackendHandoff.Provider.ROOT,s.pinned);
        h.reconcile(token,BackendHandoff.Evidence.VERIFIED_SUCCESS);
        assertEquals(BackendHandoff.Mode.NORMAL,h.snapshot().effective);assertNull(h.snapshot().pinned);
        try{h.begin(BackendHandoff.Provider.ROOT);fail();}catch(SecurityException expected){}
    }
    @Test public void restartTimeoutAndRebootCannotApplyPendingChoice(){
        BackendHandoff h=fresh();h.select(BackendHandoff.Mode.ROOT);
        String token=h.begin(BackendHandoff.Provider.ROOT);h.select(BackendHandoff.Mode.NORMAL);
        for(int i=0;i<3;i++){
            h=new BackendHandoff(prefs());assertTrue(h.snapshot().needsReconciliation());
            assertEquals(token,h.snapshot().operation);assertEquals(BackendHandoff.Mode.ROOT,h.snapshot().effective);
            try{h.begin(BackendHandoff.Provider.SHIZUKU);fail();}catch(IllegalStateException expected){}
        }
    }
    @Test public void noLastChoiceWinsInference(){
        BackendHandoff h=fresh();h.select(BackendHandoff.Mode.ROOT);h.begin(BackendHandoff.Provider.ROOT);
        h.select(BackendHandoff.Mode.NORMAL);
        assertEquals(BackendHandoff.Choice.ALREADY_PENDING,h.select(BackendHandoff.Mode.ADB_HELPER));
        assertEquals(BackendHandoff.Mode.NORMAL,h.snapshot().requested);
    }
    @Test public void everyVerifiedTerminalOutcomeCanReleaseThePin(){
        for(BackendHandoff.Evidence e:BackendHandoff.Evidence.values()){
            prefs().edit().clear().commit();BackendHandoff h=fresh();h.select(BackendHandoff.Mode.ADB_HELPER);
            String token=h.begin(BackendHandoff.Provider.ADB);h.select(BackendHandoff.Mode.ROOT);
            h.reconcile(token,e);assertEquals(BackendHandoff.Mode.ROOT,h.snapshot().effective);
            assertFalse(h.snapshot().needsReconciliation());
        }
    }
    @Test public void missingAndStaleEvidenceCannotReleasePin(){
        BackendHandoff h=fresh();h.select(BackendHandoff.Mode.ROOT);String token=h.begin(BackendHandoff.Provider.ROOT);
        try{h.reconcile(token,null);fail();}catch(IllegalArgumentException expected){}
        try{h.reconcile("stale",BackendHandoff.Evidence.VERIFIED_SUCCESS);fail();}catch(IllegalStateException expected){}
        assertEquals(token,h.snapshot().operation);
    }
    @Test public void corruptJournalFailsClosed(){
        fresh();prefs().edit().putString("backend_handoff_v1","{}").commit();
        try{new BackendHandoff(prefs()).initialize(true);fail();}catch(IllegalStateException expected){}
    }
    @Test public void twoCoordinatorsCannotDispatchTwoOperations()throws Exception{
        BackendHandoff h=fresh();h.select(BackendHandoff.Mode.ROOT);
        java.util.concurrent.CountDownLatch go=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger accepted=new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger rejected=new java.util.concurrent.atomic.AtomicInteger();
        Runnable r=()->{
            try{go.await();new BackendHandoff(prefs()).begin(BackendHandoff.Provider.ROOT);accepted.incrementAndGet();}
            catch(IllegalStateException expected){rejected.incrementAndGet();}
            catch(InterruptedException e){Thread.currentThread().interrupt();}
        };
        Thread a=new Thread(r),b=new Thread(r);a.start();b.start();go.countDown();a.join(5000);b.join(5000);
        assertFalse(a.isAlive());assertFalse(b.isAlive());assertEquals(1,accepted.get());assertEquals(1,rejected.get());
    }
    @Test public void commitFailureCannotExposeUncommittedMode()throws Exception{
        SharedPreferences actual=prefs();
        SharedPreferences failing=(SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(),new Class<?>[]{SharedPreferences.class},(proxy,method,args)->{
                if(method.getName().equals("hashCode"))return System.identityHashCode(proxy);
                if(method.getName().equals("equals"))return proxy==args[0];
                if(method.getName().equals("edit")){
                    SharedPreferences.Editor editor=actual.edit();
                    return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{SharedPreferences.Editor.class},(ep,em,ea)->{
                            if(em.getName().equals("commit")){editor.commit();return false;}
                            Object value=em.invoke(editor,ea);
                            return value==editor?ep:value;
                        });
                }
                return method.invoke(actual,args);
            });
        try{new BackendHandoff(failing).initialize(false);fail();}catch(IllegalStateException expected){}
        try{new BackendHandoff(failing).snapshot();fail();}catch(IllegalStateException expected){}
        try{new BackendHandoff(failing).select(BackendHandoff.Mode.NORMAL);fail();}
        catch(IllegalStateException expected){}
    }
}
