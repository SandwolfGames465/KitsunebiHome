package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

/** Locally verified, immutable own-app target. Never decoded from IPC.
 * Identity only: this object does not authorize or confer an operation capability.
 */
final class BackendOperationTarget {
    enum Hosting { OWN_PROCESS, ROOT, SHIZUKU }
    final int appUid,executionUid,userId;
    final Hosting hosting;
    private BackendOperationTarget(int app,int execution,Hosting h){
        appUid=app;executionUid=execution;userId=app/100000;hosting=h;
    }
    static BackendOperationTarget ownProcess(Context context){
        return verify(context,Hosting.OWN_PROCESS);
    }
    /** Only for a future explicitly selected/authorized service's own trusted Context.
     * Does not start/probe su, ADB, Sui or Shizuku and is not an authorization entry point. */
    static BackendOperationTarget privilegedService(Context context,Hosting hosting){
        if(hosting!=Hosting.ROOT&&hosting!=Hosting.SHIZUKU)throw new IllegalArgumentException("Explicit privileged host required");
        return verify(context,hosting);
    }
    private static BackendOperationTarget verify(Context context,Hosting host){
        if(context==null||!BackendOperations.OWN_PACKAGE.equals(context.getPackageName()))
            throw new SecurityException("Own service context required");
        final ApplicationInfo local=context.getApplicationInfo(),installed;
        try{installed=context.getPackageManager().getApplicationInfo(BackendOperations.OWN_PACKAGE,0);}
        catch(PackageManager.NameNotFoundException e){throw new SecurityException("Own package missing",e);}
        if(local==null||installed==null||!BackendOperations.OWN_PACKAGE.equals(local.packageName)
                ||!BackendOperations.OWN_PACKAGE.equals(installed.packageName)||local.uid!=installed.uid)
            throw new SecurityException("Own application UID mismatch");
        int uid=installed.uid,appId=uid%100000,execution=android.os.Process.myUid();
        // This package has no sharedUserId. Refuse system, isolated and sandbox targets.
        if(uid<0||appId<10000||appId>19999)throw new SecurityException("Ordinary own app UID required");
        if(host==Hosting.OWN_PROCESS&&execution!=uid)throw new SecurityException("Own execution UID mismatch");
        if(host==Hosting.ROOT&&execution!=0)throw new SecurityException("Root host identity absent");
        if(host==Hosting.SHIZUKU&&execution!=0&&execution!=2000)throw new SecurityException("Shizuku host identity absent");
        return new BackendOperationTarget(uid,execution,host);
    }
    boolean executionIdentityMatches(){return android.os.Process.myUid()==executionUid;}
}
