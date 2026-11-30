package android.net; import java.net.*;
public class Network { public static int opened; public final String id; public Network(String i){id=i;}
  public URLConnection openConnection(URL u) throws java.io.IOException { opened++; return u.openConnection(); } }