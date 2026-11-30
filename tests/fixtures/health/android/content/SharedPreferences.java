package android.content; import java.util.*;
public class SharedPreferences { final Map<String,Integer> m=Collections.synchronizedMap(new HashMap<String,Integer>());
  public int getInt(String k,int d){ Integer v=m.get(k); return v==null?d:v; }
  public Editor edit(){ return new Editor(); }
  public class Editor { public Editor putInt(String k,int v){ m.put(k,v); return this; } public void apply(){} } }