package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.*;
import android.os.Build;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;

/** Optional local IPv4 on the launcher status strip. Never registers on phones or while stopped. */
final class StatusIp {
  static final String KEY = "showIpOnStatusBar";
  final MainActivity a; final TextView label;
  ConnectivityManager manager; ConnectivityManager.NetworkCallback callback;
  boolean started; int generation;
  StatusIp(MainActivity a, TextView label) { this.a=a; this.label=label; }
  static boolean offered(Context c) {
    return StatusIpPolicy.offered(c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK),
        (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION);
  }
  boolean enabled() { return offered(a) && a.sp.getBoolean(KEY,false); }
  void start() { started=true; refresh(); }
  void stop() { started=false; unregister(); label.setText(""); label.setVisibility(View.GONE); }
  void unregister() {
    generation++;
    if (manager!=null && callback!=null) try { manager.unregisterNetworkCallback(callback); } catch (RuntimeException ignored) { }
    callback=null;
  }
  void refresh() {
    if (!started || !enabled()) { unregister(); label.setText(""); label.setVisibility(View.GONE); return; }
    if (manager==null) manager=(ConnectivityManager)a.getSystemService(Context.CONNECTIVITY_SERVICE);
    if (manager!=null && callback==null) {
      final int token=++generation;
      ConnectivityManager.NetworkCallback cb=new ConnectivityManager.NetworkCallback() {
        void changed() { a.h.post(new Runnable() { public void run() { if (started && generation==token) update(); } }); }
        @Override public void onAvailable(Network n) { changed(); }
        @Override public void onLost(Network n) { changed(); }
        @Override public void onLinkPropertiesChanged(Network n, LinkProperties p) { changed(); }
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities p) { changed(); }
      };
      try {
        NetworkRequest request=new NetworkRequest.Builder().clearCapabilities().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build();
        manager.registerNetworkCallback(request,cb); callback=cb;
      } catch (RuntimeException unavailable) { callback=null; }
    }
    update();
  }
  void update() {
    String ip="";
    if (started && enabled() && manager!=null) {
      ArrayList<StatusIpPolicy.Address> addresses=new ArrayList<StatusIpPolicy.Address>();
      try {
        Network active=Build.VERSION.SDK_INT>=23 ? manager.getActiveNetwork() : null;
        for (Network n:manager.getAllNetworks()) {
          NetworkCapabilities caps=manager.getNetworkCapabilities(n); LinkProperties props=manager.getLinkProperties(n);
          if (caps==null || props==null) continue;
          int transport=caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? StatusIpPolicy.ETHERNET : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? StatusIpPolicy.WIFI : 0;
          for (LinkAddress link:props.getLinkAddresses()) addresses.add(new StatusIpPolicy.Address(link.getAddress(),transport,n.equals(active)));
        }
        ip=StatusIpPolicy.pick(addresses);
      } catch (RuntimeException unavailable) { ip=""; }
    }
    if (!ip.contentEquals(label.getText())) label.setText(ip);
    label.setVisibility(StatusIpPolicy.visible(offered(a),started && enabled(),ip) ? View.VISIBLE : View.GONE);
  }
}
