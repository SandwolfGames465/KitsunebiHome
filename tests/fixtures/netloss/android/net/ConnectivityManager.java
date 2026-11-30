package android.net;
public class ConnectivityManager {
 public static class NetworkCallback { public void onAvailable(Network n){} public void onLost(Network n){} public void onCapabilitiesChanged(Network n, NetworkCapabilities c){} }
 public NetworkCallback registered, defaultReg; public Network active; public NetworkCapabilities activeCaps; public NetworkInfo info; public int unreg;
 public void registerNetworkCallback(NetworkRequest r, NetworkCallback c){registered=c;}
 public void unregisterNetworkCallback(NetworkCallback c){unreg++;}
 public NetworkInfo getActiveNetworkInfo(){return info;}
 public NetworkCapabilities getNetworkCapabilities(Network n){return activeCaps;}
 //D1
 public void registerDefaultNetworkCallback(NetworkCallback c){defaultReg=c;}
 public Network getActiveNetwork(){return active;}
 //D2
}