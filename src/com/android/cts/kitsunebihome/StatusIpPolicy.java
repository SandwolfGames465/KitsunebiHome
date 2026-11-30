package com.android.cts.kitsunebihome;

import java.net.InetAddress;
import java.net.Inet4Address;
import java.util.List;

/** Address choice and TV-only visibility, independent of Android and input-hint filtering. */
final class StatusIpPolicy {
  static final int WIFI = 1, ETHERNET = 2;
  static final class Address {
    final InetAddress value; final int transport; final boolean active;
    Address(InetAddress value, int transport, boolean active) { this.value=value; this.transport=transport; this.active=active; }
  }
  static boolean offered(boolean leanback, boolean television) { return leanback || television; }
  static boolean visible(boolean tv, boolean enabled, String address) { return tv && enabled && address != null && !address.isEmpty(); }
  static String pick(List<Address> addresses) {
    Address best=null; int rank=-1;
    for (Address a:addresses) {
      if (a==null || !(a.value instanceof Inet4Address) || a.value.isAnyLocalAddress() || a.value.isLoopbackAddress() || a.value.isLinkLocalAddress() || a.value.isMulticastAddress()) continue;
      if (a.transport!=WIFI && a.transport!=ETHERNET) continue;
      int score=(a.active ? 4 : 0)+(a.transport==ETHERNET ? 2 : 1);
      if (score>rank) { best=a; rank=score; }
    }
    return best==null ? "" : best.value.getHostAddress();
  }
}
