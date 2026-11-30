package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class DataWidgetIpRobolectricTest {
  // Real production overlay menus deliberately fail closed without one of their actual capabilities.
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}

  MainActivity a; ActivityController<MainActivity> controller;
  ConnectivityManager cm; ShadowConnectivityManager net; Network wifi;
  long now;int calls;String answer="203.0.113.9";ArrayList<Runnable> jobs=new ArrayList<>();
  PublicIpLookup lookup;
  @Before public void before(){
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",true).putBoolean("dataHidden",false).putString("homeApps","").putString("tabs","home,apps").putBoolean("tabsCustomized",true).apply();
    app.getSharedPreferences("last_input",0).edit().clear().putString(LastInput.PREF,"generic").apply();
    Shadows.shadowOf(app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,false);
    cm=(ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);net=Shadows.shadowOf(cm);net.clearAllNetworks();
    wifi=network(22,ConnectivityManager.TYPE_WIFI,NetworkCapabilities.TRANSPORT_WIFI,"wlan0","192.168.4.20");
    lookup=new PublicIpLookup(()->now,r->jobs.add(r),(n,r)->{calls++;return answer;});
  }
  Network network(int id,int type,int transport,String iface,String address){try{
    Network n=ShadowNetwork.newInstance(type);NetworkInfo info=ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,type,0,true,true);net.addNetwork(n,info);net.setActiveNetworkInfo(info);
    NetworkCapabilities caps=ShadowNetworkCapabilities.newInstance();Shadows.shadowOf(caps).addTransportType(transport);net.setNetworkCapabilities(n,caps);
    LinkProperties p=new LinkProperties();p.setInterfaceName(iface);if(address!=null)p.addLinkAddress(new LinkAddress(java.net.InetAddress.getByName(address),address.contains(":")?64:24));net.setLinkProperties(n,p);return n;
  }catch(Exception e){throw new AssertionError(e);}}
  void setup(){controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();a.widgetIpLookup=lookup;a.select("home");drain();assertNotNull(ip());}
  DataWidgetIp ip(){return a.page.dataIp;}
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void mode(int mode){a.sp.edit().putInt(DataWidgetIp.KEY,mode).apply();ip().refresh();drain();}
  void complete(){assertFalse(jobs.isEmpty());jobs.remove(0).run();drain();}
  void text(String s){assertEquals(s,ip().line.getText().toString());assertEquals(s.isEmpty()?View.GONE:View.VISIBLE,ip().line.getVisibility());}
  @After public void after(){if(controller!=null)controller.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);Dialog d=ShadowDialog.getLatestDialog();if(d!=null)d.dismiss();}
  View find(View v,String s){if(v instanceof TextView && (((TextView)v).getText().toString().equals(s) || ((TextView)v).getText().toString().endsWith(" "+s)))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View x=find(g.getChildAt(i),s);if(x!=null)return x;}}return null;}
  void choice(String s){Dialog d=ShadowDialog.getLatestDialog();assertNotNull(d);View v=find(d.getWindow().getDecorView(),s);assertNotNull(s,v);v.performClick();drain();}
  void changed(){ConnectivityManager.NetworkCallback cb=ip().callback;assertNotNull(cb);cb.onAvailable(cm.getActiveNetwork());drain();}
  @Test public void defaultOffPreservesTwoLinesNoNetworkAndNoHeight(){setup();text("");assertEquals(0,ip().mode());assertEquals(0,net.getNetworkCallbacks().size());assertEquals(0,calls);assertTrue(jobs.isEmpty());assertNotNull(a.page.dataTv);assertSame(a.page.dataTv.getParent(),ip().line.getParent());assertTrue(a.page.dataTv.performLongClick());choice("Show IP");Dialog d=ShadowDialog.getLatestDialog();assertNotNull(find(d.getWindow().getDecorView(),DataWidgetIp.NOTE));for(String s:DataWidgetIp.CHOICES)assertNotNull(find(d.getWindow().getDecorView(),s));}
  @Test public void actualHoldSelectionPersistsIndependentTvSettingAndGrowsOnlyEnabled(){setup();View box=(View)ip().line.getParent();box.measure(View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));int off=box.getMeasuredHeight();a.page.dataTv.performLongClick();choice("Show IP");choice("LAN IP");assertEquals(1,a.sp.getInt(DataWidgetIp.KEY,-1));assertFalse(a.sp.getBoolean(StatusIp.KEY,false));text("IP: 192.168.4.20");box.measure(View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));assertTrue(box.getMeasuredHeight()>off);mode(0);box.measure(View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));assertEquals(off,box.getMeasuredHeight());assertEquals(0,calls);}
  @Test public void lanUsesActiveMobileThenVpnNeverDormantWifi(){setup();mode(1);text("IP: 192.168.4.20");network(23,ConnectivityManager.TYPE_MOBILE,NetworkCapabilities.TRANSPORT_CELLULAR,"rmnet0","100.72.8.9");changed();text("IP: 100.72.8.9");network(24,ConnectivityManager.TYPE_VPN,NetworkCapabilities.TRANSPORT_VPN,"tun0","10.8.0.2");changed();text("IP: 10.8.0.2");assertEquals(0,calls);assertTrue(jobs.isEmpty());}
  @Test public void ipv6OnlyNoAddressAndLostHideLan(){setup();mode(1);network(23,ConnectivityManager.TYPE_MOBILE,NetworkCapabilities.TRANSPORT_CELLULAR,"rmnet0","2001:db8::1");changed();text("");net.setLinkProperties(cm.getActiveNetwork(),new LinkProperties());changed();text("");net.clearAllNetworks();changed();text("");assertEquals(0,calls);}
  @Test public void internetUnknownThenCachedNotUsagePolling(){setup();mode(2);text("IP: \u2014");assertEquals(1,jobs.size());complete();text("IP: 203.0.113.9");for(int i=0;i<20;i++)ip().refresh();assertEquals(1,calls);assertTrue(jobs.isEmpty());now=PublicIpLookup.INTERVAL-1;ip().refresh();assertTrue(jobs.isEmpty());now++;ip().refresh();assertEquals(1,jobs.size());complete();assertEquals(2,calls);}
  @Test public void networkChangeInvalidatesCachedIpButDoesNotBypassBudget(){setup();mode(2);complete();text("IP: 203.0.113.9");network(23,ConnectivityManager.TYPE_MOBILE,NetworkCapabilities.TRANSPORT_CELLULAR,"rmnet0","100.72.8.9");changed();text("IP: \u2014");assertEquals(1,calls);assertTrue(jobs.isEmpty());now=PublicIpLookup.INTERVAL;ip().refresh();answer="198.51.100.7";complete();text("IP: 198.51.100.7");}
  @Test public void offCancelsPendingAndUnregistersNoLateResult(){setup();mode(2);PublicIpLookup.Request r=ip().flight;mode(0);assertTrue(r.cancelled);assertEquals(0,net.getNetworkCallbacks().size());complete();text("");assertEquals(0,calls);assertTrue(jobs.isEmpty());}
  @Test public void lanCancelsPublicFlightAndNeverMakesRequest(){setup();mode(2);PublicIpLookup.Request r=ip().flight;mode(1);assertTrue(r.cancelled);complete();text("IP: 192.168.4.20");assertEquals(0,calls);}
  @Test public void stopAndQueuedCallbackCannotReviveAndRestartNoDuplicate(){setup();mode(1);DataWidgetIp old=ip();ConnectivityManager.NetworkCallback cb=old.callback;cb.onAvailable(wifi);controller.pause().stop();assertFalse(old.started);assertNull(old.callback);drain();text("");assertEquals(0,net.getNetworkCallbacks().size());controller.start().resume().visible();drain();text("IP: 192.168.4.20");assertEquals(1,net.getNetworkCallbacks().size());}
  @Test public void rebuildCancelsOldPublicWorkAndOldCallback(){setup();mode(2);DataWidgetIp old=ip();ConnectivityManager.NetworkCallback cb=old.callback;PublicIpLookup.Request r=old.flight;cb.onAvailable(wifi);a.select("home");drain();assertNotSame(old,ip());assertFalse(old.started);assertTrue(r.cancelled);assertNull(old.callback);assertEquals(1,net.getNetworkCallbacks().size());complete();assertEquals(0,calls);text("IP: \u2014");}
  @Test public void malformedOrFailedResultNeverBecomesAnAddress(){setup();mode(2);answer="<html>oops</html>";complete();text("IP: \u2014");assertEquals(1,calls);ip().refresh();assertTrue(jobs.isEmpty());}
  @Test public void leavingHomeStopsMonitorAndReturningRestartsOnlyOne(){setup();mode(1);DataWidgetIp old=ip();a.select("apps");drain();assertFalse(old.started);assertNull(old.callback);assertEquals(0,net.getNetworkCallbacks().size());a.select("home");drain();text("IP: 192.168.4.20");assertEquals(1,net.getNetworkCallbacks().size());}
  @Test @Config(qualifiers="w1280dp-h800dp-land-xhdpi") public void tabletOffersAllThreeModes(){setup();assertTrue(DataWidgetIp.offered(a));mode(1);text("IP: 192.168.4.20");assertFalse(StatusIp.offered(a));}
  @Test public void leanbackExcludesWidgetSettingEvenSavedInternetPreference(){Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,true);setup();mode(2);text("");assertFalse(DataWidgetIp.offered(a));assertTrue(a.page.dataTv.performLongClick());assertNull(find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),"Show IP"));assertTrue(jobs.isEmpty());assertEquals(0,calls);}
  @Test public void ipv4ValidationRejectsNonAddressesAndAcceptsCarrier(){for(String s:new String[]{"","abc","::1","1.2.3","256.2.3.4","1.2.3.4\nscript","01.2.3.4","0.1.2.3","127.0.0.1","169.254.1.3","224.0.0.1"})assertEquals(s,"",PublicIpLookup.ipv4(s));assertEquals("100.64.0.1",PublicIpLookup.ipv4("100.64.0.1"));assertEquals("203.0.113.9",PublicIpLookup.ipv4("203.0.113.9\n"));}
  @Test public void singleFlightCancelledNetworkCannotUpdateNewNetworkOrStartTwice(){final int[] delivered={0};PublicIpLookup.State first=lookup.get("wifi",wifi,()->delivered[0]++);lookup.get("wifi",wifi,()->delivered[0]++);assertEquals(1,jobs.size());lookup.invalidate("vpn");assertTrue(first.request.cancelled);lookup.get("vpn",wifi,()->delivered[0]++);assertEquals(1,jobs.size());jobs.remove(0).run();assertEquals(0,calls);assertEquals(0,delivered[0]);now=PublicIpLookup.INTERVAL;lookup.get("vpn",wifi,()->delivered[0]++);jobs.remove(0).run();assertEquals(1,calls);assertEquals(1,delivered[0]);}
  @Test public void httpsClientBoundsAndNoRedirectsAndFallback() throws Exception {
    final List<String> urls=new ArrayList<>();final List<Connection> conns=new ArrayList<>();
    PublicIpLookup.Https client=new PublicIpLookup.Https((n,url)->{urls.add(url);Connection c=new Connection(url,urls.size()==1?302:200,urls.size()==1?"":"203.0.113.9\n");conns.add(c);return c;});
    assertEquals("203.0.113.9",client.fetch(wifi,new PublicIpLookup.Request()));assertEquals(Arrays.asList(PublicIpLookup.Https.ENDPOINTS),urls);
    for(Connection c:conns){assertFalse(c.getInstanceFollowRedirects());assertEquals(4000,c.getConnectTimeout());assertEquals(4000,c.getReadTimeout());assertTrue(c.disconnected);assertFalse(c.getUseCaches());}
    PublicIpLookup.Https tooLarge=new PublicIpLookup.Https((n,url)->new Connection(url,200,String.join("",Collections.nCopies(65,"x"))));assertEquals("",tooLarge.fetch(wifi,new PublicIpLookup.Request()));
    int count=urls.size();PublicIpLookup.Request cancelled=new PublicIpLookup.Request();cancelled.cancel();assertEquals("",client.fetch(wifi,cancelled));assertEquals(count,urls.size());
  }
  static class Connection extends javax.net.ssl.HttpsURLConnection {
    final int status;final String data;boolean disconnected;
    Connection(String url,int status,String data)throws Exception{super(new java.net.URL(url));this.status=status;this.data=data;}
    public int getResponseCode(){return status;}public int getContentLength(){return -1;}public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream(data.getBytes(java.nio.charset.StandardCharsets.US_ASCII));}
    public void disconnect(){disconnected=true;}public boolean usingProxy(){return false;}public void connect(){}public String getCipherSuite(){return "";}public java.security.cert.Certificate[] getLocalCertificates(){return null;}public java.security.cert.Certificate[] getServerCertificates(){return null;}
  }
}
