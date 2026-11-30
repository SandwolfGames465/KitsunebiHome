package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;

/** Watches default-network connectivity for Live TV. Never blocks UI, never probes the network. */
public final class LiveNetworkMonitor {
    public interface Listener { void onState(NetworkLossPolicy.Action a); }

    private static final long POLL_MS = 1000L;
    private final Handler main;
    private final Listener listener;
    private final NetworkLossPolicy policy = new NetworkLossPolicy();
    private ConnectivityManager cm;
    private Object callback; // ConnectivityManager.NetworkCallback, held as Object for old-class safety
    private boolean closed = true, available = false;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (closed) return;
            report();
            main.postDelayed(this, POLL_MS);
        }
    };

    public LiveNetworkMonitor(Context c, Handler mainHandler, Listener l) {
        main = mainHandler; listener = l;
        try {
            if (c.checkCallingOrSelfPermission("android.permission.ACCESS_NETWORK_STATE")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                cm = (ConnectivityManager) c.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            }
        } catch (RuntimeException ignored) { cm = null; }
        available = cm != null;
    }

    /** False means no status known: caller should play normally. */
    public boolean isAvailable() { return available; }

    public void start() {
        if (!available || !closed) return;
        closed = false;
        policy.reset();
        try {
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) { post(); }
                @Override public void onLost(Network n) { post(); }
                @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities nc) { post(); }
            };
            callback = cb;
            if (Build.VERSION.SDK_INT >= 24) {
                cm.registerDefaultNetworkCallback(cb);
            } else {
                cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb);
            }
        } catch (RuntimeException e) { callback = null; }
        report(); // initial offline triggers check before first frame
        main.postDelayed(poll, POLL_MS);
    }

    public void retry() {
        if (closed) return;
        emit(policy.retry(SystemClock.elapsedRealtime()));
    }

    public void dispose() {
        closed = true;
        main.removeCallbacks(poll);
        if (cm != null && callback != null) {
            try { cm.unregisterNetworkCallback((ConnectivityManager.NetworkCallback) callback); }
            catch (RuntimeException ignored) { }
        }
        callback = null;
    }

    private void post() {
        main.post(new Runnable() { @Override public void run() { if (!closed) report(); } });
    }

    private void report() {
        boolean on;
        try { on = connected(); } catch (RuntimeException e) { return; } // unknown: don't fabricate offline
        emit(policy.onOnline(on, SystemClock.elapsedRealtime()));
    }

    private void emit(NetworkLossPolicy.Action a) {
        if (a.changed && !closed) listener.onState(a);
    }

    /** Default/active network has INTERNET capability. Not VALIDATED: captive portals must not force offline. */
    private boolean connected() {
        if (Build.VERSION.SDK_INT >= 23) {
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        }
        NetworkInfo i = cm.getActiveNetworkInfo();
        return i != null && i.isConnected();
    }
}
