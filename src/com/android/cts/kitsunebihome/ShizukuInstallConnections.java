package com.android.cts.kitsunebihome;
import android.content.Context;
import android.os.Build;
/** API21-loadable gate. Never requests Shizuku authorization or falls back to another privilege provider. */
final class ShizukuInstallConnections {
    private ShizukuInstallConnections(){}
    static UpdaterShell.Backend openAuthorized(Context context){
        if(Build.VERSION.SDK_INT<24)return null;
        return Api24.open(context);
    }
    private static final class Api24 {
        static UpdaterShell.Backend open(Context context){
            try{return ShizukuInstallConnection.bindAuthorized(context);}
            catch(SecurityException notAuthorized){return null;}
        }
    }
}
