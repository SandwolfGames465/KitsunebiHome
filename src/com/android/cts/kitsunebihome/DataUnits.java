package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import java.util.Locale;

/**
 * Per-widget Data Usage Widget display settings and pure formatting. Keys are namespaced by widget id
 * ("dataw.&lt;id&gt;.*"). Absent keys mean the original behaviour, byte for byte: binary MB/GB totals,
 * "%.1f KB/s" (rate/1024) and the adaptive 3s..120s backoff. Totals are always bytes; only bandwidth can be bits.
 */
final class DataUnits {
  /** The one widget that exists today. A future widget passes its own id and gets its own settings. */
  static final String DEFAULT_ID="data1";
  static final int UNIT_DEFAULT=-1,AUTO=0,B=1,K=2,M=3,G=4;
  static final String[] UNITS={"Default","Auto","B","KB / KiB","MB / MiB","GB / GiB"};
  /** Seconds. 0 = Auto, the original 3s..120s adaptive backoff (unchanged). Fixed values stay inside 3..120. */
  static final int[] REFRESH_S={0,3,5,10,30,60,120};
  static final String[] REFRESH={"Auto (3 to 120 s)","3 seconds","5 seconds","10 seconds","30 seconds","60 seconds","120 seconds"};
  static final int MIN_MS=3000,MAX_MS=120000;

  static String key(String id,String name){return "dataw."+id+"."+name;}
  static int unit(SharedPreferences sp,String id){int v=sp.getInt(key(id,"unit"),UNIT_DEFAULT);return v>=AUTO&&v<=G?v:UNIT_DEFAULT;}
  static boolean binary(SharedPreferences sp,String id){return sp.getBoolean(key(id,"binary"),true);}
  static boolean bits(SharedPreferences sp,String id){return sp.getBoolean(key(id,"bits"),false);}
  static int refreshChoice(SharedPreferences sp,String id){int v=sp.getInt(key(id,"refresh"),0);return v>=0&&v<REFRESH_S.length?v:0;}
  static void put(SharedPreferences sp,String id,String name,Object v){
    SharedPreferences.Editor e=sp.edit();String k=key(id,name);
    if(v instanceof Integer)e.putInt(k,(Integer)v);else e.putBoolean(k,(Boolean)v);e.apply();
  }

  /** Period/since-boot total, always bytes. unit UNIT_DEFAULT = original output exactly. */
  static String total(long b,int unit,boolean binary){
    if(unit==UNIT_DEFAULT)return b>=1073741824L?String.format(Locale.US,"%.2f GB",b/1073741824.0):String.format(Locale.US,"%.1f MB",b/1048576.0);
    return scaled(Math.max(0,b),unit,binary,false);
  }
  /** Bandwidth line value from bytes/second. UNIT_DEFAULT and !bits = original "%.1f KB/s". */
  static String rate(double bytesPerSec,int unit,boolean binary,boolean bits){
    double v=Math.max(0,bytesPerSec);if(Double.isNaN(v)||Double.isInfinite(v))v=0;
    if(unit==UNIT_DEFAULT&&!bits)return String.format(Locale.US,"%.1f KB/s",v/1024.0);
    int u=unit==UNIT_DEFAULT?AUTO:unit;
    return bits?scaled(v*8,u,binary,true)+"/s":scaled(v,u,binary,false)+"/s";
  }
  private static String scaled(double v,int unit,boolean binary,boolean bits){
    double k=binary?1024.0:1000.0;
    if(unit==AUTO){unit=B;double x=v;while(unit<G&&x>=k){x/=k;unit++;}}
    double d=1;for(int i=B;i<unit;i++)d*=k;
    String p=unit==B?"":unit==K?(binary?"Ki":"K"):unit==M?(binary?"Mi":"M"):(binary?"Gi":"G");
    String base=bits?"b":"B";
    return unit==B?String.format(Locale.US,"%.0f %s",v,base):String.format(Locale.US,"%.2f %s%s",v/d,p,base);
  }
  /** Exact widget text. Default unit with bytes reproduces the original string. */
  static String line(String label,long total,double rateBytes,int unit,boolean binary,boolean bits){
    return "Data "+label+": "+total(total,unit,binary)+"\nCurrent bandwidth use: "+rate(rateBytes,unit,binary,bits);
  }
  /** Next tick delay. Auto is exactly the original backoff; fixed choices are clamped to 3..120 s. */
  static int nextInterval(int choice,double rateBytes,int current){
    if(choice>0&&choice<REFRESH_S.length)return Math.max(MIN_MS,Math.min(MAX_MS,REFRESH_S[choice]*1000));
    return rateBytes>50*1024?3000:Math.min(120000,current*2);
  }
}
