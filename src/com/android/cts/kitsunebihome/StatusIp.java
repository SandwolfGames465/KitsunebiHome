package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.*;
import android.os.Build;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;

/** TV strip clock with optional LAN IPv4 prefix. Never forces hints or immersive mode. */
final class StatusIp {
  static final String KEY = "showIpOnStatusBar";
  final MainActivity a; final TextView label;
  ConnectivityManager manager; ConnectivityManager.NetworkCallback callback;
  boolean started; int generation;
  final Runnable tick=new Runnable(){public void run(){update();}};
  ClockEvents events;
  StatusIp(MainActivity a, TextView label) { this.a=a; this.label=label; }
  static boolean offered(Context c) {
    return StatusIpPolicy.offered(c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK),
        (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION);
  }
  boolean enabled() { return offered(a) && a.sp.getBoolean(KEY,false); }
  void start() {
    started=true;
    if(offered(a) && events==null){events=new ClockEvents(a,new Runnable(){public void run(){refresh();}});events.start();}
    refresh();
  }
  void stop() { started=false; a.h.removeCallbacks(tick); if(events!=null){events.stop();events=null;} unregister(); label.setText(""); label.setVisibility(View.GONE); }
  void unregister() {
    generation++;
    if (manager!=null && callback!=null) try { manager.unregisterNetworkCallback(callback); } catch (RuntimeException ignored) { }
    callback=null;
  }
  void refresh() {
    if (!started || !offered(a)) { unregister(); update(); return; }
    if(!enabled()) { unregister(); update(); return; }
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
    PerformanceReport.note(PerformanceProcess.STATUS_IP);
    if (!VisibleWork.interactive(a)) { a.h.removeCallbacks(tick); unregister(); return; }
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
    a.h.removeCallbacks(tick);
    boolean visible=started && offered(a) && ((a.hint!=null && a.hint.getVisibility()==View.VISIBLE) || !ip.isEmpty());
    String text=visible?ClockFormat.strip(a,System.currentTimeMillis(),ip):"";
    if (!text.contentEquals(label.getText())) label.setText(text);
    label.setVisibility(visible?View.VISIBLE:View.GONE);
    if(visible)a.h.postDelayed(tick,ClockFormat.delay(a,System.currentTimeMillis()));
  }
}
