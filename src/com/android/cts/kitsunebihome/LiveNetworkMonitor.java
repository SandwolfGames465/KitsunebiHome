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

    private Network currentDefault; // API24+ default network tracked from callbacks
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (closed) return;
            // API24+: callbacks carry the truth while online; poll only while waiting to cover missed callbacks
            if (Build.VERSION.SDK_INT < 24 || policy.state() != NetworkLossPolicy.ONLINE) queryAndReport();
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
        if (!closed) return;
        closed = false;
        policy.reset();
        if (!available) return; // Playback watchdog/retry still work when connectivity is unknown.
        currentDefault = null;
        try {
            ConnectivityManager.NetworkCallback cb;
            if (Build.VERSION.SDK_INT >= 24) {
                cb = new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(final Network n) {
                        main.post(new Runnable() { @Override public void run() {
                            if (closed) return;
                            currentDefault = n; // newest default wins; late old callbacks are ignored below
                            apply(true);
                        } });
                    }
                    @Override public void onCapabilitiesChanged(final Network n, NetworkCapabilities nc) {
                        final boolean on = nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
                        main.post(new Runnable() { @Override public void run() {
                            if (closed || n == null || !n.equals(currentDefault)) return;
                            apply(on);
                        } });
                    }
                    @Override public void onLost(final Network n) {
                        main.post(new Runnable() { @Override public void run() {
                            if (closed || n == null || !n.equals(currentDefault)) return;
                            currentDefault = null;
                            apply(false);
                        } });
                    }
                };
                callback = cb;
                cm.registerDefaultNetworkCallback(cb);
            } else {
                // API 21-23: any-network callbacks never decide offline, they only wake the fallback poll
                cb = new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(Network n) { wake(); }
                    @Override public void onLost(Network n) { wake(); }
                    @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities nc) { wake(); }
                };
                callback = cb;
                cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb);
            }
        } catch (RuntimeException ex) { callback = null; }
        queryAndReport(); // initial offline triggers check before first frame
        main.postDelayed(poll, POLL_MS);
    }

    public void playbackTimedOut() {
        if (!closed) emit(policy.playbackTimedOut());
    }

    public void retry() {
        if (closed) return;
        emit(policy.retry(SystemClock.elapsedRealtime()));
        main.removeCallbacks(debounceTick);
        main.postDelayed(debounceTick, NetworkLossPolicy.DEBOUNCE_MS + 10);
    }

    public void dispose() {
        closed = true;
        main.removeCallbacks(poll);
        main.removeCallbacks(debounceTick);
        if (cm != null && callback != null) {
            try { cm.unregisterNetworkCallback((ConnectivityManager.NetworkCallback) callback); }
            catch (RuntimeException ignored) { }
        }
        callback = null;
    }

    private void wake() {
        main.post(new Runnable() { @Override public void run() {
            if (closed) return;
            main.removeCallbacks(poll);
            main.post(poll);
        } });
    }

    private void queryAndReport() {
        boolean on;
        try { on = connected(); } catch (RuntimeException ex) { return; } // unknown: don't fabricate offline
        apply(on);
    }

    private final Runnable debounceTick = new Runnable() {
        @Override public void run() {
            if (!closed) emit(policy.tick(SystemClock.elapsedRealtime()));
        }
    };

    private void apply(boolean on) {
        emit(policy.onOnline(on, SystemClock.elapsedRealtime()));
        main.removeCallbacks(debounceTick);
        if (on && !closed && policy.state() != NetworkLossPolicy.ONLINE) {
            main.postDelayed(debounceTick, NetworkLossPolicy.DEBOUNCE_MS + 10);
        }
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
