package android.net; import java.util.*;
public class NetworkCapabilities { public static final int NET_CAPABILITY_NOT_METERED=11,NET_CAPABILITY_INTERNET=12; public final Set<Integer> s=new HashSet<Integer>();
  public NetworkCapabilities(boolean unmetered){ s.add(12); if(unmetered) s.add(11); } public boolean hasCapability(int c){return s.contains(c);} }