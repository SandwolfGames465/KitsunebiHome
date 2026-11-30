package com.android.cts.kitsunebihome;
import java.util.*;
public class OnAirNavTest {
  static int n; static void ok(boolean c,String m){n++; if(!c) throw new AssertionError(m);}
  public static void main(String[] a){
    List<String> nums=Arrays.asList("1","2","3","4","5"); int[] k={OnAirPolicy.ON,OnAirPolicy.OFF,OnAirPolicy.UNKNOWN,OnAirPolicy.OFF,OnAirPolicy.ON};
    List<String> shown=OnAirPolicy.shown(nums,k,true); String[] sn=shown.toArray(new String[0]);
    ok(Arrays.asList(sn).equals(Arrays.asList("1","3","5")),"canonical numbers preserved, not renumbered");
    ok(PlaybackRequest.findNumber(sn,"3")==1&&PlaybackRequest.findNumber(sn,"5")==2,"digits find canonical");
    ok(PlaybackRequest.findNumber(sn,"2")==-1&&PlaybackRequest.findNumber(sn,"4")==-1,"hidden OFF not reachable by digits");
    ok(PlaybackRequest.next(0,1,sn.length,true)==1&&PlaybackRequest.next(1,1,sn.length,true)==2&&PlaybackRequest.next(2,1,sn.length,true)==0,"up skips hidden, wraps");
    ok(PlaybackRequest.next(0,-1,sn.length,true)==2,"down skips hidden");
    ok(Arrays.asList(OnAirPolicy.shown(nums,k,false).toArray()).size()==5,"toggle off shows all");
    long t=1000000L; OnAirPolicy.State s=new OnAirPolicy.State(); OnAirPolicy.seenFail(s,t); OnAirPolicy.seenFail(s,t+1);
    int[] k2={OnAirPolicy.effective(s,t+2)}; ok(OnAirPolicy.shown(Arrays.asList("x"),k2,true).isEmpty(),"confirmed OFF hidden");
    k2[0]=OnAirPolicy.effective(s,t+OnAirPolicy.OFF_EXPIRY_MS+5); ok(OnAirPolicy.shown(Arrays.asList("x"),k2,true).size()==1,"expiry to UNKNOWN reappears");
    OnAirPolicy.seenOn(s,t+10); k2[0]=OnAirPolicy.effective(s,t+11); ok(OnAirPolicy.shown(Arrays.asList("x"),k2,true).size()==1,"ON recovery reappears");
    int[] allOff={2,2}; ok(OnAirPolicy.shown(Arrays.asList("a","b"),allOff,true).isEmpty(),"all hidden gives empty list");
    System.out.println("onair nav ok: "+n+" checks");
  }
}
