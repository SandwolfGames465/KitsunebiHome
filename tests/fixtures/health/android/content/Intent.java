package android.content; import java.util.*;
public class Intent { public static final String ACTION_BATTERY_CHANGED="battery",ACTION_POWER_DISCONNECTED="unplug",ACTION_CONFIGURATION_CHANGED="config";
  final Map<String,Object> x=new HashMap<String,Object>(); public String action; public Intent(String a){action=a;}
  public Intent put(String k,Object v){ x.put(k,v); return this; }
  public int getIntExtra(String k,int d){ Object v=x.get(k); return v==null?d:(Integer)v; }
  public boolean getBooleanExtra(String k,boolean d){ Object v=x.get(k); return v==null?d:(Boolean)v; } }