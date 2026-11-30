package com.android.cts.kitsunebihome;
public class DataUnitsTest {
  static int n; static void eq(String a,String b){n++; if(!a.equals(b)) throw new AssertionError(a+" != "+b);}
  public static void main(String[] x){
    eq(DataUnits.bytes(999,0,false),"999 B"); eq(DataUnits.bytes(1000,0,false),"1.00 KB"); eq(DataUnits.bytes(1000,0,true),"1000 B");
    eq(DataUnits.bytes(1024,0,true),"1.00 KB"); eq(DataUnits.bytes(1500000000L,0,false),"1.50 GB"); eq(DataUnits.bytes(1073741824L,3,true),"1024.00 MB");
    eq(DataUnits.bytes(-5,0,false),"0 B"); eq(DataUnits.bytes(2048,4,true),"0.00 GB"); eq(DataUnits.bytes(Long.MAX_VALUE,0,false).substring(0,1),"9");
    eq(DataUnits.rate(125000,0,false,true),"1.00 Mb/s"); eq(DataUnits.rate(125000,0,false,false),"125.00 KB/s"); eq(DataUnits.rate(Double.NaN,0,false,true),"0 b/s");
    eq(DataUnits.rate(1024,2,true,false),"1.00 KB/s"); eq(DataUnits.bytes(5,99,false),"5 B");
    eq(""+DataUnits.nextInterval(0,100000,3000),"3000"); eq(""+DataUnits.nextInterval(0,0,3000),"6000"); eq(""+DataUnits.nextInterval(0,0,100000),"120000");
    eq(""+DataUnits.nextInterval(4,0,3000),"10000"); eq(""+DataUnits.nextInterval(99,0,3000),"6000");
    System.out.println("data units ok: "+n+" checks");
  }
}
