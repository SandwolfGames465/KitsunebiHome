package com.android.cts.kitsunebihome;
public class OnAirTest {
  static int n=0; static void ok(boolean c,String m){n++;if(!c)throw new AssertionError(m);}
  public static void main(String[] a){
    long t=1000000000000L; OnAirPolicy.State s=new OnAirPolicy.State();
    ok(OnAirPolicy.effective(s,t)==OnAirPolicy.UNKNOWN&&!OnAirPolicy.hidden(OnAirPolicy.effective(s,t)),"unknown visible");
    OnAirPolicy.seenFail(s,t); ok(OnAirPolicy.effective(s,t)==OnAirPolicy.UNKNOWN,"one fail not off");
    OnAirPolicy.seenFail(s,t+1); ok(OnAirPolicy.hidden(OnAirPolicy.effective(s,t+2)),"two fails off");
    ok(OnAirPolicy.effective(s,t+OnAirPolicy.OFF_EXPIRY_MS+5)==OnAirPolicy.UNKNOWN,"off expires to unknown");
    ok(OnAirPolicy.effective(s,t-1000)==OnAirPolicy.UNKNOWN,"future stamp unknown");
    OnAirPolicy.seenOn(s,t+3); ok(OnAirPolicy.effective(s,t+4)==OnAirPolicy.ON&&s.fails==0,"on clears");
    OnAirPolicy.seenFail(s,t+5); ok(OnAirPolicy.effective(s,t+6)==OnAirPolicy.ON,"single fail after on stays on");
    OnAirPolicy.State d=OnAirPolicy.State.decode(s.encode()); ok(d.kind==s.kind&&d.fails==s.fails&&d.at==s.at,"roundtrip");
    for(String x:new String[]{null,"","9|0|1","1|0","a|b|c","1|0|1|2"}) ok(OnAirPolicy.State.decode(x).kind==OnAirPolicy.UNKNOWN,"bad "+x);
    OnAirPolicy.State z=new OnAirPolicy.State(); OnAirPolicy.seenFail(z,t); OnAirPolicy.seenFail(z,t+1); ok(OnAirPolicy.effective(z,t+2)==OnAirPolicy.OFF,"z off");
    long later=t+OnAirPolicy.OFF_EXPIRY_MS+10; OnAirPolicy.seenFail(z,later); ok(OnAirPolicy.effective(z,later)==OnAirPolicy.UNKNOWN&&z.fails==1,"expired OFF needs 2 fresh fails");
    OnAirPolicy.seenFail(z,later+1); ok(OnAirPolicy.effective(z,later+2)==OnAirPolicy.OFF,"fresh streak off");
    OnAirPolicy.State f=new OnAirPolicy.State(); OnAirPolicy.seenFail(f,t+5000); OnAirPolicy.seenFail(f,t); ok(OnAirPolicy.effective(f,t+1)==OnAirPolicy.UNKNOWN&&f.fails==1,"future stamp reset");
    OnAirPolicy.State g2=new OnAirPolicy.State(); OnAirPolicy.seenFail(g2,t); OnAirPolicy.seenFail(g2,t+OnAirPolicy.OFF_EXPIRY_MS+1); ok(g2.fails==1&&g2.kind==OnAirPolicy.UNKNOWN,"stale single fail not combined");
    { java.util.List<String> in=java.util.Arrays.asList("a","b","c","d"); int[] k={OnAirPolicy.ON,OnAirPolicy.OFF,OnAirPolicy.UNKNOWN,OnAirPolicy.OFF};
      ok(OnAirPolicy.shown(in,k,true).equals(java.util.Arrays.asList("a","c")),"hide drops OFF only, keeps order");
      ok(OnAirPolicy.shown(in,k,false)==in,"toggle off shows all");
      ok(OnAirPolicy.shown(in,new int[]{OnAirPolicy.OFF},true).equals(java.util.Arrays.asList("b","c","d")),"short kinds count unknown");
      ok(OnAirPolicy.shown(in,null,true).equals(in),"null kinds all visible");
      ok(OnAirPolicy.shown(java.util.Collections.<String>emptyList(),k,true).isEmpty(),"empty ok"); }
    { int sl=3; ok(GuideLoadProgress.percent(sl,0,GuideLoadProgress.PLAYLIST,0,0)==0,"progress starts 0");
      ok(GuideLoadProgress.percent(sl,0,GuideLoadProgress.XMLTV,0,2)>GuideLoadProgress.percent(sl,0,GuideLoadProgress.PLAYLIST,0,0),"xmltv after playlist");
      ok(GuideLoadProgress.percent(sl,0,GuideLoadProgress.XMLTV,1,2)>GuideLoadProgress.percent(sl,0,GuideLoadProgress.XMLTV,0,2),"sources done count");
      ok(GuideLoadProgress.percent(sl,1,GuideLoadProgress.PLAYLIST,0,0)>GuideLoadProgress.percent(sl,0,GuideLoadProgress.XMLTV,2,2)-1,"next slot not behind");
      ok(GuideLoadProgress.percent(sl,2,GuideLoadProgress.XMLTV,5,2)<=GuideLoadProgress.percent(sl,0,GuideLoadProgress.MATCH,0,0),"clamped sub");
      ok(GuideLoadProgress.percent(sl,0,GuideLoadProgress.MATCH,0,0)<GuideLoadProgress.percent(sl,0,GuideLoadProgress.SAVE,0,0)&&GuideLoadProgress.percent(sl,0,GuideLoadProgress.SAVE,0,0)<100,"match<save<100");
      ok(GuideLoadProgress.percent(sl,0,GuideLoadProgress.DONE,0,0)==100,"done 100"); int prev=-1; boolean mono=true; for(int i=0;i<sl;i++){ for(int j=0;j<=3;j++){ int p=GuideLoadProgress.percent(sl,i,GuideLoadProgress.XMLTV,j,3); if(p<prev)mono=false; prev=p; } int q=GuideLoadProgress.percent(sl,Math.min(sl-1,i+1),GuideLoadProgress.PLAYLIST,0,0); if(i+1<sl&&q<prev)mono=false; } ok(mono,"monotonic"); }
    System.out.println("onair ok: "+n+" checks");
  }
}
