package com.android.cts.kitsunebihome;

import java.util.Locale;

/** Pure formatting/refresh policy for the data widget. */
final class DataUnits {
  static final String K_UNIT="dataUnit", K_BASE="dataBase1024", K_BITS="dataBits", K_REFRESH="dataRefresh";
  static final String[] UNITS={"Auto","B","KB","MB","GB"};
  static final String[] REFRESH={"Auto","1 second","3 seconds","5 seconds","10 seconds","30 seconds","60 seconds"};
  static final int[] REFRESH_MS={0,1000,3000,5000,10000,30000,60000};
  /** unit 0=auto,1=B,2=KB,3=MB,4=GB. base1024 false means 1000. */
  static String bytes(long b,int unit,boolean base1024){return scaled(Math.max(0,b),unit,base1024,"B");}
  /** Bandwidth from bytes/second; bits shows b/Kb/Mb/Gb per second. */
  static String rate(double bytesPerSec,int unit,boolean base1024,boolean bits){
    double v=Math.max(0,bytesPerSec); if(Double.isNaN(v)||Double.isInfinite(v))v=0;
    return bits ? scaled(v*8,unit,base1024,"b")+"/s" : scaled(v,unit,base1024,"B")+"/s";
  }
  private static String scaled(double v,int unit,boolean b1024,String base){
    double k=b1024?1024.0:1000.0;
    if(unit<0||unit>=UNITS.length)unit=0;
    if(unit==0){unit=1;double x=v;while(unit<4&&x>=k){x/=k;unit++;}}
    double d=1;for(int i=1;i<unit;i++)d*=k;
    String p=unit==1?"":unit==2?"K":unit==3?"M":"G";
    return unit==1 ? String.format(Locale.US,"%.0f %s",v,base) : String.format(Locale.US,"%.2f %s%s",v/d,p,base);
  }
  /** Next tick delay. Auto keeps the adaptive backoff; fixed choices are exact. */
  static int nextInterval(int choice,double rateBytes,int current){
    if(choice>0&&choice<REFRESH_MS.length)return REFRESH_MS[choice];
    return rateBytes>50*1024 ? 3000 : Math.min(120000,current*2);
  }
}
