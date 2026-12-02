package com.android.cts.kitsunebihome;
import android.content.*;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=28)
public class SetupPermissionCallerRobolectricTest {
    Context context(){
        final Context app=RuntimeEnvironment.getApplication();
        final String prefix=UUID.randomUUID().toString();
        return new ContextWrapper(app){
            public Context getApplicationContext(){return this;}
            public SharedPreferences getSharedPreferences(String name,int mode){return app.getSharedPreferences(prefix+name,mode);}
        };
    }
    @Test public void normalAndFreshNeverStartProviderAcquisition(){
        Context c=context();BackendHandoff h=BackendSetup.journal(c);
        assertFalse(SetupPermissionRunner.start(c,null));
        h.select(BackendHandoff.Mode.NORMAL);
        assertFalse(SetupPermissionRunner.start(c,null));
        assertFalse(h.snapshot().needsReconciliation());
    }
    @Test public void unknownOperationPreventsNewSetupWorker(){
        Context c=context();BackendHandoff h=BackendSetup.journal(c);h.select(BackendHandoff.Mode.ROOT);
        String token=h.begin(BackendHandoff.Provider.ROOT);
        assertFalse(SetupPermissionRunner.start(c,null));
        assertEquals(token,h.snapshot().operation);
    }
    @Test public void explicitAdbBootstrapAuthenticatesWithoutUngovernedGrants()throws Exception{
        Context c=context();BackendHandoff h=BackendSetup.journal(c);h.select(BackendHandoff.Mode.ADB_HELPER);
        AdbLoopback.setEnabled(c,true);
        final int[] commands={0};AdbLoopback.Job job=new AdbLoopback.Job(c,this,null);
        job.session=new AdbLoopback.Session(){
            public boolean command(String cmd){commands[0]++;return true;}
            public void close(){}
        };
        try{
            assertTrue(AdbLoopback.bootstrap(job));assertEquals(0,commands[0]);
            assertTrue(AdbLoopback.authorized);assertFalse(h.snapshot().needsReconciliation());
        }finally{AdbLoopback.setEnabled(c,false);AdbLoopback.authorized=false;}
    }
}
