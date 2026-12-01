package com.android.cts.kitsunebihome;

import android.content.Context;
import android.net.*;
import android.os.Build;
import android.view.View;
import android.widget.TextView;
import java.net.Inet4Address;

/** Phone/tablet widget IP line. Off and LAN never invoke the public-IP client. */
final class DataWidgetIp {
  static final String KEY="dataWidgetIpMode";
  static final String NOTE="Internet IP contacts an external service only when selected.";
  static final String[] CHOICES={"Off","LAN IP","Internet IP"};
  final MainActivity a; final PageRecord owner; final TextView line;
  final PublicIpLookup lookup;
  ConnectivityManager manager; ConnectivityManager.NetworkCallback callback;
  PublicIpLookup.Request flight;
  int generation; boolean started; String networkKey="";
  final Runnable retry=new Runnable(){public void run(){refresh();}};
  DataWidgetIp(MainActivity a,PageRecord owner,TextView line) { this.a=a;this.owner=owner;this.line=line;this.lookup=a.widgetIpLookup; }
  static boolean offered(Context c){return !StatusIp.offered(c);}
  int mode(){int value=a.sp.getInt(KEY,0);return offered(a) && value>=0 && value<CHOICES.length ? value : 0;}
  void start(){if(!a.windowStarted || !owner.active || owner.destroyed || !VisibleWork.interactive(a))return;started=true;refresh();}
  void cancelFlight(){generation++;a.h.removeCallbacks(retry);if(flight!=null)flight.cancel();flight=null;}
  void stop(){started=false;cancelFlight();unregister();show("");}
  void unregister(){if(manager!=null && callback!=null)try{manager.unregisterNetworkCallback(callback);}catch(RuntimeException ignored){}callback=null;}
  void refresh(){
    PerformanceReport.note(PerformanceProcess.WIDGET_IP);
    a.h.removeCallbacks(retry);
    final int mode=mode();
    if(!started || !a.windowStarted || !owner.active || owner.destroyed || !VisibleWork.interactive(a) || mode==0){cancelFlight();unregister();show("");return;}
    if(manager==null)manager=(ConnectivityManager)a.getSystemService(Context.CONNECTIVITY_SERVICE);
    if(manager==null){show(mode==2 ? "\u2014" : "");return;}
    if(callback==null){
      final int token=++generation;
      ConnectivityManager.NetworkCallback cb=new ConnectivityManager.NetworkCallback(){
        void changed(){a.h.post(new Runnable(){public void run(){if(started && token==generation)refresh();}});}
        @Override public void onAvailable(Network n){changed();}
        @Override public void onLost(Network n){changed();}
        @Override public void onLinkPropertiesChanged(Network n,LinkProperties p){changed();}
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities p){changed();}
      };
      try { if(Build.VERSION.SDK_INT>=24)manager.registerDefaultNetworkCallback(cb);
        else manager.registerNetworkCallback(new NetworkRequest.Builder().clearCapabilities().build(),cb);
        callback=cb;
      }catch(RuntimeException ignored){}
    }
    Network active=activeNetwork();LinkProperties props=null;
    try{if(active!=null)props=manager.getLinkProperties(active);}catch(RuntimeException ignored){}
    String key=active==null ? "" : active.toString()+"/"+(props==null ? "" : props.getInterfaceName()+"/"+props.getLinkAddresses().toString());
    if(!key.equals(networkKey)){
      // A network change invalidates results but not the global four-minute request budget.
      if(flight!=null)flight.cancel();flight=null;networkKey=key;lookup.invalidate(key);
    }
    if(mode==1){if(flight!=null)flight.cancel();flight=null;show(local(props));return;}
    show("\u2014");if(active==null)return;
    final int token=generation;final String expected=key;
    PublicIpLookup.State state=lookup.get(key,active,new PublicIpLookup.Done(){public void finished(){a.h.post(new Runnable(){public void run(){
      if(started && token==generation && mode()==2 && expected.equals(networkKey))refresh();
    }});}});
    flight=state.request;show(state.value.isEmpty()?"\u2014":state.value);
    a.h.postDelayed(retry,Math.max(1000,state.wait));
  }
  Network activeNetwork(){
    try{
      if(Build.VERSION.SDK_INT>=23)return manager.getActiveNetwork();
      NetworkInfo info=manager.getActiveNetworkInfo();if(info==null || !info.isConnected())return null;
      for(Network n:manager.getAllNetworks()){NetworkInfo ni=manager.getNetworkInfo(n);if(ni!=null && ni.isConnected() && ni.getType()==info.getType())return n;}
    }catch(RuntimeException ignored){}
    return null;
  }
  static String local(LinkProperties p){
    if(p!=null)for(LinkAddress link:p.getLinkAddresses())if(link.getAddress() instanceof Inet4Address){String ip=PublicIpLookup.ipv4(link.getAddress().getHostAddress());if(!ip.isEmpty())return ip;}
    return "";
  }
  void show(String ip){line.setText(ip.isEmpty()?"":"IP: "+ip);line.setVisibility(ip.isEmpty()?View.GONE:View.VISIBLE);}
}
