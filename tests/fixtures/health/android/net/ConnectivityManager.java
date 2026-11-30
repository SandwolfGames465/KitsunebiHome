package android.net;
public class ConnectivityManager { public Network active; public NetworkCapabilities caps; public NetworkInfo info=new NetworkInfo(); public volatile boolean metered;
//D1
  public Network getActiveNetwork(){return active;}
  public NetworkCapabilities getNetworkCapabilities(Network n){return caps;}
//D2
  public NetworkInfo getActiveNetworkInfo(){return info;}
  public boolean isActiveNetworkMetered(){return metered;}
  public NetworkCallback registered; public int registrations;
  public void registerNetworkCallback(NetworkRequest r,NetworkCallback cb){registered=cb;registrations++;}
  public static class NetworkCallback { public void onAvailable(Network n){} } }