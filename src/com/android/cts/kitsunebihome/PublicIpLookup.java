package com.android.cts.kitsunebihome;

import android.net.Network;
import android.os.SystemClock;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

/** Process-wide four-minute budget and single flight. Never started by the usage tick. */
final class PublicIpLookup {
  static final long INTERVAL = 240000;
  interface Clock { long now(); }
  interface Worker { void execute(Runnable job); }
  interface Transport { String fetch(Network network, Request request) throws Exception; }
  interface Done { void finished(); }
  static final class Request {
    volatile boolean cancelled;
    private HttpsURLConnection connection;
    synchronized boolean connect(HttpsURLConnection c) {
      if (cancelled) { c.disconnect(); return false; } connection=c; return true;
    }
    synchronized void cancel() { cancelled=true; if(connection!=null) connection.disconnect(); }
    synchronized void clear(HttpsURLConnection c) { if(connection==c) connection=null; }
  }
  static final class State {
    final String value; final long wait; final Request request;
    State(String value,long wait,Request request) { this.value=value;this.wait=wait;this.request=request; }
  }
  static final PublicIpLookup SHARED = new PublicIpLookup(new Clock(){public long now(){return SystemClock.elapsedRealtime();}},
      new Worker(){public void execute(Runnable r){Thread t=new Thread(r,"widget-public-ip");t.setDaemon(true);t.start();}},new Https());
  final Clock clock; final Worker worker; final Transport transport;
  private long nextAttempt;
  private String key="",cached="";
  private Request running;
  PublicIpLookup(Clock clock,Worker worker,Transport transport) { this.clock=clock;this.worker=worker;this.transport=transport; }
  synchronized void invalidate(String networkKey) {
    if (!key.equals(networkKey)) { key=networkKey;cached="";if(running!=null)running.cancel(); }
  }
  synchronized State get(final String networkKey,final Network network,final Done done) {
    invalidate(networkKey);
    final long now=clock.now();
    if (running!=null) return new State(cached,Math.max(1000,nextAttempt-now),running);
    if (now<nextAttempt) return new State(cached,nextAttempt-now,null);
    final Request request=new Request();running=request;nextAttempt=now+INTERVAL;
    worker.execute(new Runnable(){public void run(){
      String value="";
      try { if(!request.cancelled)value=ipv4(transport.fetch(network,request)); }catch(Exception ignored) { }
      boolean deliver;
      synchronized(PublicIpLookup.this) {
        deliver=!request.cancelled && key.equals(networkKey);
        if(deliver)cached=value;
        if(running==request)running=null;
      }
      if(deliver)done.finished();
    }});
    return new State(cached,INTERVAL,request);
  }
  /** No DNS, IPv6 conversion, HTML, arbitrary text, or ambiguous shortened/zero-padded IPv4. */
  static String ipv4(String input) {
    if(input==null || input.length()>64)return "";
    String s=input.trim();if(s.length()<7 || s.length()>15)return "";
    String[] octets=s.split("\\.",-1);if(octets.length!=4)return "";
    int[] values=new int[4];
    for(int i=0;i<4;i++){
      String o=octets[i];if(o.length()<1 || o.length()>3 || (o.length()>1 && o.charAt(0)=='0'))return "";
      for(int j=0;j<o.length();j++){char c=o.charAt(j);if(c<'0'||c>'9')return "";values[i]=values[i]*10+c-'0';}
      if(values[i]>255)return "";
    }
    if(values[0]==0 || values[0]==127 || values[0]>=224 || (values[0]==169 && values[1]==254))return "";
    return s;
  }
  static final class Https implements Transport {
    // ipify documents IPv4 plain text. The fallback also forces IPv4, never synthesizes it.
    static final String[] ENDPOINTS={"https://api.ipify.org","https://ipv4.icanhazip.com"};
    interface Factory { HttpsURLConnection open(Network network,String url) throws Exception; }
    final Factory factory;
    Https(){this(new Factory(){public HttpsURLConnection open(Network network,String url)throws Exception{return (HttpsURLConnection)(network==null ? new URL(url).openConnection() : network.openConnection(new URL(url)));}});}
    Https(Factory factory){this.factory=factory;}
    public String fetch(Network network,Request request) throws Exception {
      final long deadline=SystemClock.elapsedRealtime()+10000;
      for(String endpoint:ENDPOINTS) {
        if(request.cancelled || SystemClock.elapsedRealtime()>=deadline)return "";
        HttpsURLConnection c=null;
        try {
          c=factory.open(network,endpoint);
          if(!request.connect(c))return "";
          c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
          c.setRequestProperty("Accept","text/plain");
          if(request.cancelled || c.getResponseCode()!=200 || c.getContentLength()>64)continue;
          java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
          try(InputStream in=c.getInputStream()) {
            for(int b;(b=in.read())!=-1;){if(request.cancelled || SystemClock.elapsedRealtime()>=deadline || data.size()>=64)return "";data.write(b);}
          }
          String value=ipv4(new String(data.toByteArray(),"US-ASCII"));if(!value.isEmpty())return value;
        } catch(java.io.IOException ignored) {
        } finally { if(c!=null){request.clear(c);c.disconnect();} }
      }
      return "";
    }
  }
}
