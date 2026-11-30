package com.android.cts.kitsunebihome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;

/** Non-exported, main-process serializer of channel health writes. onCreate does no I/O. */
public class ChannelHealthProvider extends ContentProvider {
  public static final String AUTHORITY = "com.android.cts.kitsunebihome.health";
  static final String PREFS = "channel_health";
  static final int MAX_ENTRIES = 1024, KEEP_ENTRIES = 512;
  static final String M_VIEW = "viewing", M_STALL = "stall", M_PROBE = "probe", M_COLOR = "color", M_BADNESS = "badness", M_ONAIR_ON = "onair_on", M_ONAIR_FAIL = "onair_fail", M_ONAIR_GET = "onair_get";
  static final String ONAIR_PREFS = "channel_onair";
  static volatile ChannelHealthProvider local; // set only in the provider (main) process

  @Override public boolean onCreate() { local = this; return true; }

  static String key(Context c, String id) { return id; }

  synchronized double badnessFor(Context c, String id, long now) {
    if (id == null || id.length() != 64) return -1;
    SharedPreferences sp = c.getSharedPreferences(PREFS, 0);
    if (!sp.contains(id)) return -1;
    return ChannelHealthPolicy.badness(ChannelHealthPolicy.State.decode(sp.getString(id, null)), now);
  }

  synchronized int colorFor(Context c, String id, long now) {
    SharedPreferences sp = c.getSharedPreferences(PREFS, 0);
    return ChannelHealthPolicy.color(ChannelHealthPolicy.State.decode(sp.getString(id, null)), now);
  }

  synchronized int onAirFor(Context c, String id, long now) {
    if (id == null || id.length() != 64) return OnAirPolicy.UNKNOWN;
    return OnAirPolicy.effective(OnAirPolicy.State.decode(c.getSharedPreferences(ONAIR_PREFS, 0).getString(id, null)), now);
  }

  synchronized void applyOnAir(Context c, String method, String id, long now) {
    if (id == null || id.length() != 64) return;
    SharedPreferences sp = c.getSharedPreferences(ONAIR_PREFS, 0);
    OnAirPolicy.State s = OnAirPolicy.State.decode(sp.getString(id, null));
    if (M_ONAIR_ON.equals(method)) OnAirPolicy.seenOn(s, now);
    else if (M_ONAIR_FAIL.equals(method)) OnAirPolicy.seenFail(s, now);
    else return;
    SharedPreferences.Editor e = sp.edit(); e.putString(id, s.encode());
    if (sp.getAll().size() >= MAX_ENTRIES) {
      java.util.Map<String, ?> all = sp.getAll(); int drop = all.size() - KEEP_ENTRIES;
      java.util.ArrayList<String> ks = new java.util.ArrayList<String>(all.keySet()); java.util.Collections.sort(ks);
      for (String k : ks) { if (drop <= 0) break; if (!k.equals(id)) { e.remove(k); drop--; } }
    }
    e.apply();
  }

  synchronized void apply(Context c, String method, String id, Bundle x, long now) {
    if (id == null || id.length() != 64 || x == null) return;
    SharedPreferences sp = c.getSharedPreferences(PREFS, 0);
    ChannelHealthPolicy.State s = ChannelHealthPolicy.State.decode(sp.getString(id, null));
    if (M_VIEW.equals(method)) {
      long ms = x.getLong("ms", -1);
      if (!ChannelHealthPolicy.validViewing(ms)) return;
      ChannelHealthPolicy.viewing(s, ms, now);
    } else if (M_STALL.equals(method)) ChannelHealthPolicy.stall(s, now);
    else if (M_PROBE.equals(method)) {
      double r = x.getDouble("ratio", Double.NaN);
      if (Double.isNaN(r)) return;
      ChannelHealthPolicy.probe(s, r, x.getBoolean("ok", false), now);
    } else return;
    SharedPreferences.Editor e = sp.edit();
    e.putString(id, s.encode());
    if (sp.getAll().size() >= MAX_ENTRIES) prune(sp, e, id);
    e.apply();
  }

  private static void prune(SharedPreferences sp, SharedPreferences.Editor e, final String keep) {
    final Map<String, ?> all = sp.getAll();
    ArrayList<String> keys = new ArrayList<String>(all.keySet());
    final Map<String, Long> t = new java.util.HashMap<String, Long>();
    for (String k : keys) t.put(k, ChannelHealthPolicy.State.decode(String.valueOf(all.get(k))).touched);
    Collections.sort(keys, new Comparator<String>() { public int compare(String a, String b) { return Long.compare(t.get(b), t.get(a)); } });
    int kept = 0;
    for (String k : keys) { if (k.equals(keep) || kept < KEEP_ENTRIES) { kept++; } else e.remove(k); }
  }

  @Override public Bundle call(String method, String arg, Bundle extras) {
    Context c = getContext();
    Bundle out = new Bundle();
    if (c == null || method == null) return out;
    if (M_BADNESS.equals(method)) { out.putDouble("badness", badnessFor(c, arg, System.currentTimeMillis())); return out; }
    if (M_ONAIR_GET.equals(method)) { out.putInt("onair", onAirFor(c, arg, System.currentTimeMillis())); return out; }
    if (M_ONAIR_ON.equals(method) || M_ONAIR_FAIL.equals(method)) { applyOnAir(c, method, arg, System.currentTimeMillis()); return out; }
    if (M_COLOR.equals(method)) { out.putInt("color", colorFor(c, arg, System.currentTimeMillis())); return out; }
    apply(c, method, arg, extras, System.currentTimeMillis());
    return out;
  }
  @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
  @Override public Uri insert(Uri u, ContentValues v) { return null; }
  @Override public int delete(Uri u, String s, String[] a) { return 0; }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
  @Override public String getType(Uri u) { return null; }
}
