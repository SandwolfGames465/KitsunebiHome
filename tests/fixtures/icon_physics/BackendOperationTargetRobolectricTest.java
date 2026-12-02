package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowProcess;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendOperationTargetRobolectricTest {
    private Context context(int installedUid,final int localUid,final String contextPackage){
        final Context app=RuntimeEnvironment.getApplication();
        ApplicationInfo ai=new ApplicationInfo();ai.packageName=BackendOperations.OWN_PACKAGE;ai.uid=installedUid;
        PackageInfo pi=new PackageInfo();pi.packageName=BackendOperations.OWN_PACKAGE;pi.applicationInfo=ai;
        Shadows.shadowOf(app.getPackageManager()).installPackage(pi);
        return new ContextWrapper(app){
            public String getPackageName(){return contextPackage;}
            public ApplicationInfo getApplicationInfo(){
                ApplicationInfo result=new ApplicationInfo();result.packageName=BackendOperations.OWN_PACKAGE;result.uid=localUid;return result;
            }
        };
    }
    @Test public void ownUidVerifiedWithoutPrivilegedHost(){
        int uid=10123;ShadowProcess.setUid(uid);
        BackendOperationTarget t=BackendOperationTarget.ownProcess(context(uid,uid,BackendOperations.OWN_PACKAGE));
        assertEquals(uid,t.appUid);assertEquals(0,t.userId);assertEquals(BackendOperationTarget.Hosting.OWN_PROCESS,t.hosting);
        assertTrue(t.executionIdentityMatches());
    }
    @Test public void rootHostKeepsVerifiedAppUserNotRootUser(){
        ShadowProcess.setUid(0);int uid=1010123;
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(uid,uid,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
        assertEquals(10,t.userId);assertEquals(uid,t.appUid);assertEquals(0,t.executionUid);
    }
    @Test public void shellHostKeepsVerifiedAppUid(){
        ShadowProcess.setUid(2000);int uid=110123;
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(uid,uid,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.SHIZUKU);
        assertEquals(1,t.userId);assertEquals(uid,t.appUid);assertEquals(2000,t.executionUid);
    }
    @Test(expected=SecurityException.class) public void installedAndLocalUidMismatchDenied(){
        ShadowProcess.setUid(0);
        BackendOperationTarget.privilegedService(context(10123,10124,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
    }
    @Test(expected=SecurityException.class) public void foreignContextDenied(){
        ShadowProcess.setUid(0);
        BackendOperationTarget.privilegedService(context(10123,10123,"other.package"),BackendOperationTarget.Hosting.ROOT);
    }
    @Test(expected=SecurityException.class) public void shellCannotHostRootService(){
        ShadowProcess.setUid(2000);
        BackendOperationTarget.privilegedService(context(10123,10123,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
    }
    @Test(expected=SecurityException.class) public void ordinaryProcessCannotPretendPrivileged(){
        ShadowProcess.setUid(10123);
        BackendOperationTarget.privilegedService(context(10123,10123,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.SHIZUKU);
    }
    @Test(expected=SecurityException.class) public void rootCannotUseOwnProcessTarget(){
        ShadowProcess.setUid(0);BackendOperationTarget.ownProcess(context(10123,10123,BackendOperations.OWN_PACKAGE));
    }
    @Test(expected=SecurityException.class) public void systemAppTargetDenied(){
        ShadowProcess.setUid(0);
        BackendOperationTarget.privilegedService(context(1000,1000,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
    }
    @Test public void hostIdentityChangeDetected(){
        ShadowProcess.setUid(0);
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(10123,10123,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
        ShadowProcess.setUid(2000);assertFalse(t.executionIdentityMatches());
    }

    @Test public void typedGrantAndAppOpUseVerifiedProfile(){
        ShadowProcess.setUid(0);int uid=1010123;
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(uid,uid,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
        String[] grant=BackendOperations.grant(BackendOperations.Permission.DUMP).argvForVerifiedTarget(t);
        String[] appop=BackendOperations.allow(BackendOperations.AppOp.WRITE_SETTINGS).argvForVerifiedTarget(t);
        assertEquals("10",grant[3]);assertEquals(BackendOperations.OWN_PACKAGE,grant[4]);
        assertEquals("10",appop[3]);assertEquals(BackendOperations.OWN_PACKAGE,appop[4]);
    }
    @Test(expected=SecurityException.class) public void changedHostCannotBuildCommand(){
        ShadowProcess.setUid(0);int uid=10123;
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(uid,uid,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
        ShadowProcess.setUid(2000);BackendOperations.reboot().argvForVerifiedTarget(t);
    }
    @Test public void binderRequiresExactEndpointTarget()throws Exception{
        ShadowProcess.setUid(0);int uid=10123;
        Context c=context(uid,uid,BackendOperations.OWN_PACKAGE);
        BackendOperationTarget a=BackendOperationTarget.privilegedService(c,BackendOperationTarget.Hosting.ROOT);
        BackendOperationTarget b=BackendOperationTarget.privilegedService(c,BackendOperationTarget.Hosting.ROOT);
        BackendOperations.Capabilities caps=new BackendOperations.Capabilities(java.util.EnumSet.noneOf(BackendOperations.Capability.class));
        try(BackendOperationEndpoint e=new BackendOperationEndpoint(caps,a)){
            new BackendOperationBinder(a,e);
            try{new BackendOperationBinder(b,e);fail("Distinct target accepted");}catch(SecurityException expected){}
        }
    }
    @Test public void verifiedBinderRejectsHostUidAsCaller()throws Exception{
        ShadowProcess.setUid(0);int uid=10123;
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(uid,uid,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
        BackendOperations.Capabilities caps=new BackendOperations.Capabilities(java.util.EnumSet.noneOf(BackendOperations.Capability.class));
        try(BackendOperationEndpoint e=new BackendOperationEndpoint(caps,t)){
            BackendOperationBinder b=new BackendOperationBinder(t,e);
            org.robolectric.shadows.ShadowBinder.setCallingUid(0);
            android.os.Parcel data=android.os.Parcel.obtain(),reply=android.os.Parcel.obtain();
            try{
                BackendOperationWire.writeRequest(data,BackendOperations.reboot());data.setDataPosition(0);
                try{b.onTransact(BackendOperationBinder.EXECUTE,data,reply,0);fail("Host UID accepted as app caller");}
                catch(SecurityException expected){}
            }finally{data.recycle();reply.recycle();org.robolectric.shadows.ShadowBinder.reset();}
        }
    }
    @Test public void verifiedAppCallerCanReachUnsupportedWithoutExecution()throws Exception{
        ShadowProcess.setUid(0);int uid=10123;
        BackendOperationTarget t=BackendOperationTarget.privilegedService(context(uid,uid,BackendOperations.OWN_PACKAGE),BackendOperationTarget.Hosting.ROOT);
        BackendOperations.Capabilities caps=new BackendOperations.Capabilities(java.util.EnumSet.noneOf(BackendOperations.Capability.class));
        try(BackendOperationEndpoint e=new BackendOperationEndpoint(caps,t)){
            BackendOperationBinder b=new BackendOperationBinder(t,e);
            org.robolectric.shadows.ShadowBinder.setCallingUid(uid);
            android.os.Parcel data=android.os.Parcel.obtain(),reply=android.os.Parcel.obtain();
            try{
                BackendOperationWire.writeRequest(data,BackendOperations.reboot());data.setDataPosition(0);
                b.onTransact(BackendOperationBinder.EXECUTE,data,reply,0);reply.setDataPosition(0);
                assertEquals(BackendOperations.Outcome.UNSUPPORTED,BackendOperationWire.readReply(reply).outcome);
            }finally{data.recycle();reply.recycle();org.robolectric.shadows.ShadowBinder.reset();}
        }
    }
    @Test public void defaultEndpointCannotBeHostedWithRootUid(){
        ShadowProcess.setUid(0);
        try{new BackendOperationEndpoint(new BackendOperations.Capabilities(java.util.EnumSet.noneOf(BackendOperations.Capability.class)));
            fail("Root process used implicit user target");}catch(SecurityException expected){}
    }
}
