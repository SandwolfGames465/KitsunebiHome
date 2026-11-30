package android.os;import java.util.HashMap;
public class Bundle{HashMap<String,Object> m=new HashMap<String,Object>();
public void putLong(String k,long v){m.put(k,v);}public long getLong(String k,long d){Object o=m.get(k);return o==null?d:(Long)o;}
public void putDouble(String k,double v){m.put(k,v);}public double getDouble(String k,double d){Object o=m.get(k);return o==null?d:(Double)o;}
public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k,boolean d){Object o=m.get(k);return o==null?d:(Boolean)o;}
public void putInt(String k,int v){m.put(k,v);}public int getInt(String k,int d){Object o=m.get(k);return o==null?d:(Integer)o;}
public boolean containsKey(String k){return m.containsKey(k);}}