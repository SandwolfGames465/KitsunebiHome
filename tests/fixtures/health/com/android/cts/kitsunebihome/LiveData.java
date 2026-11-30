package com.android.cts.kitsunebihome; import java.util.*;
public class LiveData { public static class Channel { public String id,name,url,logo="",group="",tvgId="",number="",userAgent="",referrer=""; public int slot;
    final Map<String,String> headers=new LinkedHashMap<String,String>(),options=new LinkedHashMap<String,String>(),properties=new LinkedHashMap<String,String>(); String warning=""; }
  public static final List<Channel> channels=Collections.synchronizedList(new ArrayList<Channel>());
  public static synchronized void loadCache(android.content.Context c){} }