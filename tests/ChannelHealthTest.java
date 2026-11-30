package com.android.cts.kitsunebihome;

import android.content.*;import android.net.Uri;import android.os.Bundle;
import java.util.*;
public class ChannelHealthTest {
  static int checks=0;
  static void ok(boolean c,String m){checks++;if(!c)throw new AssertionError(m);}
  static class Prefs implements SharedPreferences{ final TreeMap<String,String> d=new TreeMap<String,String>(); int sets;
    public String getString(String k,String x){return d.containsKey(k)?d.get(k):x;} public Map<String,?> getAll(){return new HashMap<String,Object>(d);} public boolean contains(String k){return d.containsKey(k);}
    public Editor edit(){return new Editor(){final Map<String,String> put=new HashMap<String,String>();final Set<String> rm=new HashSet<String>();
      public Editor putString(String k,String v){put.put(k,v);return this;} public Editor remove(String k){rm.add(k);return this;}
      public void apply(){sets++;d.putAll(put);for(String r:rm)d.remove(r);}};}}
  static class Ctx extends Context{ Prefs p=new Prefs(), po=new Prefs(); ChannelHealthProvider prov; Ctx main; int calls; boolean player;
    public SharedPreferences getSharedPreferences(String n,int m){ if(player) throw new AssertionError("player touched prefs"); ok(n.equals("channel_health")||n.equals("channel_onair"),"prefs name"); return n.equals("channel_onair")?po:p;}
    public ContentResolver getContentResolver(){return new ContentResolver(){public Bundle call(Uri u,String m,String a,Bundle e){calls++;ok(u.getAuthority().equals(ChannelHealthProvider.AUTHORITY),"auth");return main.prov.call(m,a,e);}};}}
  static LiveData.Channel ch(String id){LiveData.Channel c=new LiveData.Channel();c.id=id;c.tvgId="t"+id;c.slot=1;c.url="http://secret/x?pw=1";return c;}
  static void drain() throws Exception { ChannelHealth.EXEC.submit(new Runnable(){public void run(){}}).get(); }
  static final long H=3600000L;
  public static void main(String[] a) throws Exception { try { run(); } finally { ChannelHealth.EXEC.shutdownNow(); } }
  static void run() throws Exception {
    long t0=1000000000000L;
    // policy
    ChannelHealthPolicy.State s=new ChannelHealthPolicy.State();
    ok(ChannelHealthPolicy.color(s,t0)==(0xFF000000|0x0B2A5B),"unknown blue");
    ChannelHealthPolicy.stall(s,t0); ok(ChannelHealthPolicy.badness(s,t0)==0,"one stall no evidence");
    ChannelHealthPolicy.viewing(s,60000,t0); ok(ChannelHealthPolicy.badness(s,t0)==0,"1min no evidence");
    ChannelHealthPolicy.State q=new ChannelHealthPolicy.State(); for(int i=0;i<3;i++)ChannelHealthPolicy.stall(q,t0);
    ok(ChannelHealthPolicy.badness(q,t0)>0.9,"3 repeat stalls bad");
    // 6/hour for an hour of viewing
    s=new ChannelHealthPolicy.State(); for(int i=0;i<120;i++){ChannelHealthPolicy.viewing(s,30000,t0); if(i%20==0)ChannelHealthPolicy.stall(s,t0);} 
    double b6=ChannelHealthPolicy.badness(s,t0); ok(b6>0.3&&b6<=1,"6/h moderate "+b6);
    // time alone doesn't heal
    ok(ChannelHealthPolicy.badness(s,t0+30L*24*H)==b6,"idle time no heal");
    // recovery through viewing
    for(int i=0;i<720;i++)ChannelHealthPolicy.viewing(s,30000,t0);
    ok(ChannelHealthPolicy.badness(s,t0)<b6/4,"recovers with viewing");
    // contrast
    ok(ChannelHealthPolicy.contrastWhite(0x29394F)>=4.5,"contrast bad");
    ok(ChannelHealthPolicy.contrastWhite(0x0B2A5B)>=4.5,"contrast base");
    ok(ChannelHealthPolicy.color(q,t0)==(0xFF000000|0x29394F)||ChannelHealthPolicy.badness(q,t0)<1,"mix");
    for(int i=0;i<=10;i++){ChannelHealthPolicy.State z=new ChannelHealthPolicy.State();z.evView=H;z.viewMs=H;z.stalls=i;ok(ChannelHealthPolicy.contrastWhite(ChannelHealthPolicy.color(z,t0))>=4.5,"contrast sweep");}
    // probes
    ChannelHealthPolicy.State pr=new ChannelHealthPolicy.State();
    ChannelHealthPolicy.probe(pr,0.1,false,t0); ok(ChannelHealthPolicy.badness(pr,t0)==0,"one probe no evidence");
    ChannelHealthPolicy.probe(pr,0.1,false,t0); double pb=ChannelHealthPolicy.badness(pr,t0); ok(pb>0&&pb<=0.5,"probe capped "+pb);
    ok(ChannelHealthPolicy.badness(pr,t0+8L*24*H)==0,"probe expiry");
    ChannelHealthPolicy.probe(pr,5,true,t0); ChannelHealthPolicy.probe(pr,5,true,t0); ChannelHealthPolicy.probe(pr,5,true,t0);ChannelHealthPolicy.probe(pr,5,true,t0);
    ok(ChannelHealthPolicy.badness(pr,t0)<pb/2,"healthy probes recover");
    ChannelHealthPolicy.State mixed=new ChannelHealthPolicy.State(); for(int i=0;i<3;i++)ChannelHealthPolicy.stall(mixed,t0);
    double wb=ChannelHealthPolicy.badness(mixed,t0); for(int i=0;i<10;i++)ChannelHealthPolicy.probe(mixed,9,true,t0);
    ok(ChannelHealthPolicy.badness(mixed,t0)==wb,"healthy probe keeps bad watch");
    ok(!ChannelHealthPolicy.validViewing(-1)&&!ChannelHealthPolicy.validViewing(60001)&&!ChannelHealthPolicy.validViewing(0)&&ChannelHealthPolicy.validViewing(60000),"dur clamp");
    ChannelHealthPolicy.State.decode("garbage"); ok(ChannelHealthPolicy.State.decode("1|NaN|x").viewMs==0,"bad decode");
    ok(ChannelHealthPolicy.State.decode(q.encode()).evStalls==3,"roundtrip");
    ChannelHealthPolicy.probe(pr,Double.NaN,true,t0); // ignored
    // identity
    String id=ChannelHealth.identity(ch("1")); ok(id.length()==64&&!id.contains("secret")&&!id.equals(ChannelHealth.identity(ch("2"))),"identity");
    // IPC: player process
    Ctx c=new Ctx(); c.main=c; c.prov=new ChannelHealthProvider(); c.prov.attachInfoForTest(c); ChannelHealthProvider.local=null;
    Ctx pc=new Ctx(); pc.player=true; pc.main=c; Context cc=c; c=pc.main; 
    ChannelHealth.noteViewing(pc,ch("1"),30000); ChannelHealth.noteViewing(pc,ch("1"),999999); ChannelHealth.noteViewing(pc,ch("1"),-5); ChannelHealth.noteStall(pc,ch("1")); drain();
    ok(pc.calls==2,"player emitted 2 calls "+pc.calls);
    ok(c.p.d.containsKey(id),"provider wrote");
    ChannelHealthPolicy.State w2=ChannelHealthPolicy.State.decode(c.p.d.get(id)); ok(w2.evView==30000&&w2.evStalls==1,"provider state");
    ok(c.p.d.get(id).indexOf("secret")<0,"no url");
    // NOTE: Ctx.getContentResolver delegates in one JVM to the provider object. It checks the call contract only; it is NOT cross-process proof.
    // calls with bad input
    Bundle bad=new Bundle(); c.prov.call("viewing",id,bad); c.prov.call("viewing","short",bad); c.prov.call("zzz",id,bad); ok(ChannelHealthPolicy.State.decode(c.p.d.get(id)).evView==30000,"invalid ignored");
    // main process direct + color
    ChannelHealthProvider.local=c.prov; int before=c.calls;
    for(int i=0;i<3;i++)ChannelHealth.noteStall(c,ch("2")); ChannelHealth.noteProbe(c,ch("2"),0.2,false);ChannelHealth.noteProbe(c,ch("2"),0.2,false); drain();
    ok(c.calls==before,"main direct, no IPC");
    ok(ChannelHealth.color(c,ch("2"))!=(0xFF000000|0x0B2A5B),"main color reflects own writes");
    ok(ChannelHealth.color(c,ch("9"))==(0xFF000000|0x0B2A5B),"unknown blue");
    ok(c.prov.call("color",ChannelHealth.identity(ch("2")),null).getInt("color",0)==ChannelHealth.color(c,ch("2")),"color call");
    // pruning
    for(int i=0;i<1100;i++){Bundle b=new Bundle();c.prov.apply(c,"stall",String.format("%064d",i),b,t0+i);}
    ok(c.p.d.size()<=1024&&c.p.d.size()>=512,"pruned "+c.p.d.size());
    ok(c.p.d.containsKey(String.format("%064d",1099)),"newest kept");
    ok(!c.p.d.containsKey(String.format("%064d",0)),"oldest dropped");
    // executor bounded
    ok(ChannelHealth.EXEC.getQueue().remainingCapacity()+ChannelHealth.EXEC.getQueue().size()==32,"bounded 32");
    int ps=c.p.sets; ChannelHealth.noteProbe(c,ch("7"),Double.NaN,true); drain(); ok(c.p.sets==ps,"NaN success skipped");
    ChannelHealth.noteProbe(c,ch("7"),Double.NaN,false); drain(); ok(c.p.sets==ps+1,"NaN failure recorded");
    ok(ChannelHealth.identity(ch("1")).equals(ChannelHealth.identity(ch("1"))),"identity cached");
    ok(ChannelHealth.color(null,null)==(0xFF000000|0x0B2A5B),"null safe");
    ChannelHealthProvider.local=null; LiveData.Channel oa=ch("oa"); ok(ChannelHealth.onAir(pc,oa)==OnAirPolicy.UNKNOWN,"onair unknown");
    ChannelHealth.noteOnAirFail(pc,oa); drain(); ok(ChannelHealth.onAir(pc,oa)==OnAirPolicy.UNKNOWN,"one fail visible");
    ChannelHealth.noteOnAirFail(pc,oa); drain(); ok(ChannelHealth.onAir(pc,oa)==OnAirPolicy.OFF,"two fails off via IPC");
    ChannelHealthProvider.local=c.prov; ok(ChannelHealth.color(c,oa)==OnAirPolicy.CRIMSON,"confirmed off air is crimson over health blue"); ChannelHealthProvider.local=null;
    ChannelHealth.noteOnAir(pc,oa); drain(); ok(ChannelHealth.onAir(pc,oa)==OnAirPolicy.ON,"tune clears"); ChannelHealthProvider.local=c.prov; ok(ChannelHealth.color(c,oa)!=OnAirPolicy.CRIMSON,"on air no longer crimson"); ChannelHealthProvider.local=null;
    ok(ChannelHealth.onAir(pc,null)==OnAirPolicy.UNKNOWN&&ChannelHealth.onAir(null,oa)==OnAirPolicy.UNKNOWN,"onair null safe");
    c.prov.call("onair_fail","short",null); ok(c.prov.call("onair_get","short",null).getInt("onair",9)==OnAirPolicy.UNKNOWN,"bad id ignored");
    { String oid=ChannelHealth.identity(oa); ok(c.po.d.containsKey(oid)||pc.main.po.d.containsKey(oid),"onair id in onair map"); ok(!c.p.d.containsKey(oid),"onair write never lands in health map");
      LiveData.Channel hc=ch("hh"); ChannelHealth.noteStall(c,hc); drain(); String hid=ChannelHealth.identity(hc); ok(c.p.d.containsKey(hid)&&!c.po.d.containsKey(hid),"health write never lands in onair map");
      ok(ChannelHealth.onAir(c,hc)==OnAirPolicy.UNKNOWN,"health write is not on-air evidence"); }
    System.out.println("channel health ok: "+checks+" checks");
  }
}
