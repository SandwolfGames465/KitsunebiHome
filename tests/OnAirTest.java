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
    System.out.println("onair ok: "+n+" checks");
  }
}
