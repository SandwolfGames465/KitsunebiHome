package android.net;
public class NetworkCapabilities { public static final int NET_CAPABILITY_INTERNET=12; public boolean inet;
 public NetworkCapabilities(boolean i){inet=i;} public boolean hasCapability(int c){return inet;} }