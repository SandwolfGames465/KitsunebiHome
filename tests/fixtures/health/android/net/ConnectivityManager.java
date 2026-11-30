package android.net;
public class ConnectivityManager { public Network active; public NetworkCapabilities caps; public NetworkInfo info=new NetworkInfo(); public volatile boolean metered;
//D1
  public Network getActiveNetwork(){return active;}
  public NetworkCapabilities getNetworkCapabilities(Network n){return caps;}
//D2
  public NetworkInfo getActiveNetworkInfo(){return info;}
  public boolean isActiveNetworkMetered(){return metered;} }