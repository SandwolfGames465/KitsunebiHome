package com.android.cts.kitsunebihome;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

final class PerformanceReportPost {
  static final int LIMIT = 5000000;
  private static final ScheduledExecutorService DEADLINES = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "performance-upload-deadline");
    t.setDaemon(true);
    return t;
  });
  static boolean send(String endpoint, byte[] body) {
    if (body.length >= LIMIT) return false;
    HttpsURLConnection conn = null;
    ScheduledFuture<?> cutoff = null;
    try {
      URL url = new URL(endpoint);
      if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null) return false;
      conn = (HttpsURLConnection) url.openConnection();
      final HttpsURLConnection bounded = conn;
      // Socket read/connect timeouts do not bound a blocked request-body write.
      cutoff = DEADLINES.schedule(() -> bounded.disconnect(), 15, TimeUnit.SECONDS);
      conn.setInstanceFollowRedirects(false);
      conn.setConnectTimeout(7000);
      conn.setReadTimeout(7000);
      conn.setRequestMethod("POST");
      conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
      conn.setFixedLengthStreamingMode(body.length);
      conn.setDoOutput(true);
      try (OutputStream stream = conn.getOutputStream()) { stream.write(body); }
      int code = conn.getResponseCode();
      return code >= 200 && code < 300;
    } catch (IOException | RuntimeException ignored) {
      return false;
    } finally {
      if (cutoff != null) cutoff.cancel(false);
      if (conn != null) conn.disconnect();
    }
  }
}
