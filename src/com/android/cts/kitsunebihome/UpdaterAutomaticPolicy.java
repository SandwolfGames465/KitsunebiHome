package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;

/** Installation consent only. Metadata checks and explicit manual actions do not use this policy. */
final class UpdaterAutomaticPolicy {
    enum Mode {
        OFF("Off"), WIFI_ONLY("Over Wi-Fi only"), ANY_NETWORK("Over any network"),
        LIMITED_CELL("Limited cell data");
        final String label;
        Mode(String label){this.label=label;}
    }
    enum Connection { UNKNOWN, METERED, UNMETERED }
    private UpdaterAutomaticPolicy(){}
    static boolean allows(Mode mode,Connection connection,boolean self) {
        if(mode==null||mode==Mode.OFF||connection==null||connection==Connection.UNKNOWN)return false;
        return connection==Connection.UNMETERED||mode==Mode.ANY_NETWORK
            ||(mode==Mode.LIMITED_CELL&&self);
    }
    static Connection capabilities(NetworkCapabilities caps) {
        if(caps==null||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return Connection.UNKNOWN;
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            ?Connection.UNMETERED:Connection.METERED;
    }
    /** Worker-only. Wi-Fi label means unmetered, including Ethernet, never transport guessing.
     * API21/22 have no getActiveNetwork. Match the active connected network uniquely;
     * an ambiguous set of same-type networks fails closed rather than choosing a cheap one.
     */
    static Connection network(Context c) {
        try {
            ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if(cm==null)return Connection.UNKNOWN;
            if(Build.VERSION.SDK_INT>=23)return capabilities(cm.getNetworkCapabilities(cm.getActiveNetwork()));
            NetworkInfo active=cm.getActiveNetworkInfo();
            if(active==null||!active.isConnected())return Connection.UNKNOWN;
            Network selected=null;
            for(Network n:cm.getAllNetworks()) {
                NetworkInfo info=cm.getNetworkInfo(n);
                if(info==null||!info.isConnected()||info.getType()!=active.getType())continue;
                if(selected!=null)return Connection.UNKNOWN;
                selected=n;
            }
            return selected==null?Connection.UNKNOWN:capabilities(cm.getNetworkCapabilities(selected));
        }catch(RuntimeException|LinkageError unavailable){return Connection.UNKNOWN;}
    }
    static boolean allowed(Context c,UpdaterStore.State state,String pkg,Connection connection) {
        return state.automaticUpdatesAcknowledged
            &&allows(state.automaticUpdateMode,connection,c.getPackageName().equals(pkg));
    }
}
