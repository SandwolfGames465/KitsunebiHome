package com.android.cts.kitsunebihome;

import android.net.Uri;
import org.json.JSONArray;
import java.io.*;
import java.net.URL;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Plain JSON and explicit typed queries only. No automatic index metadata, HTML or redirects. */
final class SearchWeb {
  interface Permission { boolean allowed(); }
  interface Connections { HttpsURLConnection open(URL url) throws IOException; }
  static final class Request {
    private final Permission permission;
    private volatile boolean cancelled;
    private HttpsURLConnection connection;
    Request(Permission permission) { this.permission = permission; }
    boolean cancelled() { return cancelled || !permission.allowed() || Thread.currentThread().isInterrupted(); }
    void check() throws IOException { if (cancelled()) throw new IOException("Suggestion request cancelled"); }
    void attach(HttpsURLConnection c) throws IOException {
      synchronized (this) {
        if (cancelled) throw new IOException("Suggestion request cancelled");
        connection = c;
      }
      check();
    }
    void detach(HttpsURLConnection c) { synchronized (this) { if (connection == c) connection = null; } }
    void cancel() {
      HttpsURLConnection c;
      synchronized (this) { cancelled = true; c = connection; connection = null; }
      if (c != null) c.disconnect();
    }
  }
  static Uri search(String q, boolean google) {
    return Uri.parse(google ? "https://www.google.com/search" : "https://duckduckgo.com/").buildUpon().appendQueryParameter("q", SearchModel.clean(q)).build();
  }
  static List<SearchModel.Entry> parse(String json, String q) throws Exception {
    JSONArray outer = new JSONArray(json), suggestions = outer.optJSONArray(1);
    List<SearchModel.Entry> out = new ArrayList<SearchModel.Entry>();
    if (suggestions == null) return out;
    for (int i = 0; i < suggestions.length() && i < 8; i++) {
      Object raw = suggestions.opt(i); if (!(raw instanceof String)) continue;
      String text = SearchModel.clean((String) raw); if (text.length() == 0) continue;
      out.add(new SearchModel.Entry(SearchModel.WEB, "web:" + SearchModel.norm(text), text, "Web suggestion", text, ""));
    }
    return out;
  }
  static List<SearchModel.Entry> fetch(String q, boolean google) throws Exception {
    return fetch(q, google, new Request(new Permission() { public boolean allowed() { return true; }}));
  }
  static List<SearchModel.Entry> fetch(String q, boolean google, Request request) throws Exception {
    return fetch(q, google, request, new Connections() { public HttpsURLConnection open(URL url) throws IOException { return (HttpsURLConnection) url.openConnection(); }});
  }
  static List<SearchModel.Entry> fetch(String q, boolean google, Request request, Connections connections) throws Exception {
    request.check();
    Uri endpoint = Uri.parse(google ? "https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8" : "https://duckduckgo.com/ac/?type=list")
      .buildUpon().appendQueryParameter("q", SearchModel.clean(q)).build();
    HttpsURLConnection c = connections.open(new URL(endpoint.toString()));
    c.setInstanceFollowRedirects(false); c.setConnectTimeout(1800); c.setReadTimeout(1800);
    c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("User-Agent", "KitsunebiHome/0.2");
    try {
      request.attach(c);
      // A fresh consent/generation check immediately precedes the first network operation.
      request.check();
      if (c.getResponseCode() != 200 || c.getContentLength() > 32768) throw new IOException("Suggestions unavailable");
      InputStream in = c.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      long deadline = android.os.SystemClock.elapsedRealtime() + 2500;
      try { byte[] b = new byte[2048]; int n; while ((n = in.read(b)) != -1) {
        request.check();
        if (android.os.SystemClock.elapsedRealtime() > deadline || bytes.size() + n > 32768) throw new IOException("Suggestion limit");
        bytes.write(b, 0, n);
      }} finally { in.close(); }
      request.check();
      return parse(new String(bytes.toByteArray(), "UTF-8"), q);
    } finally { request.detach(c); c.disconnect(); }
  }
}
