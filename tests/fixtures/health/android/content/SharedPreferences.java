package android.content; import java.util.*;
public class SharedPreferences { final Map<String,Integer> m=Collections.synchronizedMap(new HashMap<String,Integer>());
  public int getInt(String k,int d){ Integer v=m.get(k); return v==null?d:v; }
  public long getLong(String k,long d){ Object v=l.get(k); return v==null?d:(Long)v; }
  final Map<String,Long> l=Collections.synchronizedMap(new HashMap<String,Long>());
  public Editor edit(){ return new Editor(); }
  public class Editor { public Editor putInt(String k,int v){ m.put(k,v); return this; } public Editor putLong(String k,long v){ l.put(k,v); return this; } public void apply(){} } }