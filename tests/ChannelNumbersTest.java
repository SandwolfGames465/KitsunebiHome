package com.android.cts.kitsunebihome;
import java.util.*;
public class ChannelNumbersTest {
  static int n; static void ok(boolean c,String m){n++;if(!c)throw new AssertionError(m);}
  public static void main(String[] x){
    List<String> ids=Arrays.asList("abc","cnn","espn","nick");
    int[] cats={0,1,3,4}; boolean[] ev=new boolean[4];
    Map<String,Integer> a=ChannelNumbers.assign(ids,cats,ev,new HashMap<String,Integer>());
    ok(a.get("abc")==1&&a.get("cnn")==200&&a.get("espn")==300&&a.get("nick")==400,"blocks");
    List<String> ids2=Arrays.asList("nbc","nick","abc","espn","cnn","ppv1");
    int[] c2={0,4,0,3,1,0}; boolean[] e2={false,false,false,false,false,true};
    Map<String,Integer> b=ChannelNumbers.assign(ids2,c2,e2,a);
    ok(b.get("abc")==1&&b.get("cnn")==200&&b.get("espn")==300&&b.get("nick")==400,"stable");
    ok(b.get("nbc")==2&&b.get("ppv1")==1000,"new in block");
    Map<String,Integer> keep=new HashMap<String,Integer>(b);
    Map<String,Integer> c=ChannelNumbers.assign(Arrays.asList("abc","nbc"),new int[]{0,0},new boolean[2],keep);
    ok(c.get("nbc")==2&&!c.containsKey("cnn"),"absent");
    Map<String,Integer> d=ChannelNumbers.assign(ids2,c2,e2,keep);
    ok(d.equals(b),"return same numbers");
    Map<String,Integer> dup=new HashMap<String,Integer>();dup.put("abc",5);dup.put("nbc",5);
    Map<String,Integer> e=ChannelNumbers.assign(Arrays.asList("abc","nbc"),new int[]{0,0},new boolean[2],dup);
    ok(e.get("abc")==5&&e.get("nbc")==1,"dup");
    Map<String,Integer> f=ChannelNumbers.assign(Arrays.asList("a","b"),new int[]{2,2},new boolean[2],new HashMap<String,Integer>(Collections.singletonMap("z",100)));
    ok(f.get("a")==100&&f.get("b")==101,"free");
    Map<String,Integer> rt=ChannelNumbers.parse(ChannelNumbers.format(b)); ok(rt.equals(b),"roundtrip");
    System.out.println("channel numbers ok: "+n+" checks");
  }
}
