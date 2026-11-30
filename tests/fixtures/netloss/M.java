package com.android.cts.kitsunebihome;
import android.content.Context; import android.net.*; import android.os.*;
public class M { static void ok(boolean b,int n){ if(!b) throw new AssertionError(n);}
 static int retunes,changes; static NetworkLossPolicy.Action last;
 static Context ctx(ConnectivityManager cm,int perm){ Context c=new Context(){}; c.cm=cm; c.perm=perm; return c; }
 static LiveNetworkMonitor mon(Context c,Handler h){ return new LiveNetworkMonitor(c,h,new LiveNetworkMonitor.Listener(){public void onState(NetworkLossPolicy.Action a){last=a;changes++; if(a.retune)retunes++;}}); }
 public static void main(String[] x){
  int sdk=Integer.parseInt(x[0]); boolean old=x[1].equals("old");
  Build.VERSION.SDK_INT=sdk; SystemClock.now=0;
  Handler h=new Handler(); ConnectivityManager cm=new ConnectivityManager();
  // missing permission: unavailable, no offline fabricated
  LiveNetworkMonitor mp=mon(ctx(cm,-1),h); ok(!mp.isAvailable(),1); mp.start(); h.advance(5000); ok(changes==0&&cm.registered==null,2);
  LiveNetworkMonitor mn=mon(ctx(null,0),h); ok(!mn.isAvailable(),3); mn.start(); h.advance(3000); ok(changes==0,4);
  if(sdk<24){
   // API21-23: callbacks only wake poll; offline decided by query
   cm.info=new NetworkInfo(false); if(sdk>=23) cm.active=null;
   LiveNetworkMonitor m=mon(ctx(cm,0),h); m.start(); ok(cm.registered!=null,5);
   ok(last!=null&&last.state==NetworkLossPolicy.CHECKING,6);        // initial offline
   cm.info=new NetworkInfo(true); Network n=new Network("w"); cm.active=n; cm.activeCaps=new NetworkCapabilities(true);
   cm.registered.onLost(new Network("old")); h.advance(0); ok(retunes==0,7); // onLost never decides directly
   h.advance(2000); ok(retunes==1,8); h.advance(5000); ok(retunes==1,9);
   m.dispose(); int c0=changes; cm.info=new NetworkInfo(false); cm.active=null; cm.registered.onLost(n); h.advance(5000); ok(changes==c0&&cm.unreg==1,10);
   System.out.println("monitor api"+sdk+" ok"); return; }
  cm.active=new Network("A"); cm.activeCaps=new NetworkCapabilities(true);
  LiveNetworkMonitor m=mon(ctx(cm,0),h); m.start(); ok(cm.defaultReg!=null&&cm.registered==null,11);
  ok(changes==0,12);
  Network A=new Network("A"),B=new Network("B");
  cm.defaultReg.onAvailable(A); cm.defaultReg.onCapabilitiesChanged(A,new NetworkCapabilities(true)); h.advance(1000); ok(changes==0,13);
  // handoff A->B: B available, then late lost(A) must not pause
  cm.active=B; cm.defaultReg.onAvailable(B); cm.defaultReg.onLost(A); cm.defaultReg.onCapabilitiesChanged(A,new NetworkCapabilities(false)); h.advance(1000); ok(changes==0,14);
  // caps payload used, not CM (CM says online, payload says no internet)
  cm.defaultReg.onCapabilitiesChanged(B,new NetworkCapabilities(false)); cm.active=null; h.advance(0); ok(last!=null&&last.state==NetworkLossPolicy.CHECKING,15);
  cm.active=B; cm.activeCaps=new NetworkCapabilities(true); cm.defaultReg.onCapabilitiesChanged(B,new NetworkCapabilities(true)); h.advance(0); h.advance(600); ok(retunes==1,16);
  // onLost current B -> offline
  cm.defaultReg.onLost(B); h.advance(0); ok(last.state==NetworkLossPolicy.CHECKING,17);
  // null CM-race: caps payload with CM active null does not NPE; fallback poll recovers when OEM misses callbacks
  cm.active=new Network("C"); cm.activeCaps=new NetworkCapabilities(true); h.advance(3000); ok(retunes==2,18);
  // dispose guards posted runnables
  cm.defaultReg.onLost(new Network("C")); m.dispose(); int c1=changes; h.advance(5000); ok(changes==c1&&cm.unreg==1,19);
  System.out.println("monitor api"+sdk+(old?" oldcm":"")+" ok"); } }
