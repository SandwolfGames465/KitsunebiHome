package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;

/** API21-loadable explicit entry; no construction/startup side effects. */
final class BackendOperationConnections {
    static BackendOperationConnection bindAuthorizedShizuku(Context context){
        if(Build.VERSION.SDK_INT<24)return null;
        return Api24.bind(context);
    }
    private static final class Api24 {
        static BackendOperationConnection bind(Context context){
            return ShizukuOperationConnection.bindAuthorized(context);
        }
    }
    private BackendOperationConnections(){}
}
