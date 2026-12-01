package com.android.cts.kitsunebihome;

import java.net.URLDecoder;
import java.util.*;
import org.json.*;

/** Retain playlist metadata, but never execute arbitrary playlist-supplied VLC options. */
final class PlaybackRequest {
  final String uri, userAgent, referrer;
  final Map<String, String> headers = new LinkedHashMap<String, String>();
  final Map<String, String> options = new LinkedHashMap<String, String>();
  final List<String> unsupported = new ArrayList<String>();
  String drm = "";
  PlaybackRequest(String raw, String agent, String refer) { this(raw, agent, refer, null); }
  PlaybackRequest(String raw, LiveData.Channel ch) { this(raw, ch == null ? "" : ch.userAgent, ch == null ? "" : ch.referrer, ch); }
  private PlaybackRequest(String raw, String agent, String refer, LiveData.Channel ch) {
    putHeader(headers, "User-Agent", agent); putHeader(headers, "Referer", refer);
    if (ch != null) {
      for (Map.Entry<String, String> e : ch.options.entrySet()) addOption(e.getKey(), e.getValue());
      for (Map.Entry<String, String> e : ch.headers.entrySet()) putHeader(headers, e.getKey(), e.getValue());
      for (Map.Entry<String, String> e : ch.properties.entrySet()) {
        String key = e.getKey();
        if (key.endsWith("license_type") || key.endsWith("drm_type")) drm = header(e.getValue());
        else if (key.contains("license") || key.contains("drm")) { if (drm.isEmpty()) drm = "declared"; }
        else if (!key.endsWith("stream_headers") && !key.endsWith("manifest_headers") && !key.equals("inputstream")) unsupported.add("property " + key);
      }
      if (!ch.warning.isEmpty()) unsupported.add(ch.warning);
    }
    String u = raw == null ? "" : raw.trim(); int pipe = u.indexOf('|');
    if (pipe >= 0) { parseHeaderPairs(u.substring(pipe + 1), headers); u = u.substring(0, pipe); }
    uri = u;
    userAgent = value(headers, "user-agent"); referrer = value(headers, "referer");
    if (!userAgent.isEmpty()) options.put("http-user-agent", userAgent);
    if (!referrer.isEmpty()) options.put("http-referrer", referrer);
    for (String key : headers.keySet()) if (!key.equals("user-agent") && !key.equals("referer"))
      unsupported.add("header " + key);
  }
  void addOption(String rawKey, String rawValue) {
    String key = rawKey.trim().toLowerCase(Locale.US), val = header(rawValue);
    if (key.equals("http-user-agent")) { putHeader(headers, "User-Agent", val); return; }
    if (key.equals("http-referrer") || key.equals("http-referer")) { putHeader(headers, "Referer", val); return; }
    if (key.equals("http-cookie")) { putHeader(headers, "Cookie", val); return; }
    if (key.equals("http-origin")) { putHeader(headers, "Origin", val); return; }
    if (key.equals("http-caching")) key = "network-caching";
    if (key.equals("network-caching") || key.equals("live-caching") || key.equals("file-caching")) {
      try { int n = Integer.parseInt(val); if (n >= 0 && n <= 60000) { options.put(key, val); return; }} catch (NumberFormatException ignored) {}
    } else if (key.equals("program") || key.equals("audio-track") || key.equals("sub-track")) {
      try { int n = Integer.parseInt(val); if (n >= -1 && n <= 65535) { options.put(key, val); return; }} catch (NumberFormatException ignored) {}
    } else if (key.equals("http-reconnect") || key.equals("http-continuous") || key.equals("http-forward-cookies")
        || key.equals("no-http-reconnect") || key.equals("no-http-continuous") || key.equals("no-http-forward-cookies")) {
      if (val.isEmpty() || val.equals("0") || val.equals("1") || val.equalsIgnoreCase("true") || val.equalsIgnoreCase("false")) {
        options.put(key, val); return;
      }
    }
    unsupported.add("option " + key);
  }
  String warning() {
    if (unsupported.isEmpty()) return "";
    StringBuilder out = new StringBuilder("Not applied by this VLC build: ");
    for (String key : unsupported) { if (out.length() > 450) { out.append("..."); break; } if (out.charAt(out.length() - 1) != ' ') out.append(", "); out.append(key); }
    return out.toString();
  }
  static String value(Map<String, String> map, String key) { String v = map.get(key); return v == null ? "" : v; }
  static void putHeader(Map<String, String> out, String rawName, String rawValue) {
    String key = rawName.trim().toLowerCase(Locale.US);
    if (key.startsWith("!")) key = key.substring(1);
    if (key.equals("http-user-agent")) key = "user-agent";
    if (key.equals("http-origin")) key = "origin";
    if (key.equals("referrer") || key.equals("http-referrer") || key.equals("http-referer")) key = "referer";
    if (key.equals("cookies")) key = "cookie";
    if (!key.matches("[a-z0-9!#$%&'*+.^_`|~-]{1,64}")) return;
    String val = header(rawValue);
    if (!val.isEmpty() && (out.containsKey(key) || out.size() < 64)) out.put(key, val);
  }
  static void parseHeaderPairs(String suffix, Map<String, String> out) {
    for (String pair : suffix.split("[&|]")) {
      int eq = pair.indexOf('='); if (eq > 0) putHeader(out, decode(pair.substring(0, eq)), decode(pair.substring(eq + 1)));
    }
  }
  static void parseHttpJson(String json, LiveData.Channel channel) {
    try {
      JSONObject obj = new JSONObject(json); Iterator<String> keys = obj.keys();
      while (keys.hasNext()) { String key = keys.next(); Object val = obj.opt(key); if (val instanceof String) putHeader(channel.headers, key, (String) val); }
    } catch (JSONException ex) { channel.warning = "invalid EXTHTTP JSON"; }
  }
  static String decode(String s) {
    try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
  }
  static String header(String s) {
    if (s == null || s.length() > 4096) return "";
    for (int i = 0; i < s.length(); i++) if (s.charAt(i) < 32 || s.charAt(i) == 127) return "";
    return s.trim();
  }
  static int next(int index, int delta, int count, boolean wrap) {
    if (count <= 0) return -1;
    int n = index + delta;
    return wrap ? ((n % count) + count) % count : (n >= 0 && n < count ? n : -1);
  }
  static int findNumber(String[] numbers, String digits) {
    if (digits.length() == 0) return -1;
    for (int i = 0; i < numbers.length; i++) if (digits.equals(numbers[i])) return i;
    String d = digits.replaceFirst("^0+(?!$)", "");
    for (int i = 0; i < numbers.length; i++) if (d.equals(numbers[i].replaceFirst("^0+(?!$)", ""))) return i;
    return -1;
  }
  static boolean portrait(int width, int height, int sarNum, int sarDen, boolean rotated) {
    double w = width * (sarNum > 0 && sarDen > 0 ? (double) sarNum / sarDen : 1.0);
    return rotated ? w > height : height > w;
  }
}
