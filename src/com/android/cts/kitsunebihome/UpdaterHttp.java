package com.android.cts.kitsunebihome;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Bounded, HTTPS-only transport. No supplied credentials, automatic redirects or HTML scraping. */
final class UpdaterHttp {
    interface Transport {
        Response get(String url, Map<String, String> headers) throws IOException;
    }
    static final class Response implements Closeable {
        final int status;
        final Map<String, String> headers;
        final InputStream body;
        private final Runnable disconnect;
        Response(int status, Map<String, String> headers, InputStream body) {
            this(status, headers, body, null);
        }
        Response(int status, Map<String, String> headers, InputStream body, Runnable disconnect) {
            this.status = status;
            this.headers = new HashMap<>();
            for (Map.Entry<String, String> h : headers.entrySet())
                if (h.getKey() != null) this.headers.put(h.getKey().toLowerCase(Locale.US), h.getValue());
            this.body = body;
            this.disconnect = disconnect;
        }
        String header(String name) { return headers.get(name.toLowerCase(Locale.US)); }
        public void close() throws IOException {
            try { if (body != null) body.close(); }
            finally { if (disconnect != null) disconnect.run(); }
        }
    }
    static final class HttpsTransport implements Transport {
        public Response get(String rawUrl, Map<String, String> headers) throws IOException {
            URL url = https(rawUrl);
            for (int hop = 0; hop <= 5; hop++) {
                final HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(20000);
                c.setReadTimeout(20000);
                c.setUseCaches(false);
                c.setRequestProperty("User-Agent", "KitsunebiHome-Updater");
                c.setRequestProperty("Accept-Encoding", "identity");
                // Only these non-secret headers are supported, including across CDN redirects.
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    String key = h.getKey();
                    if (!key.equalsIgnoreCase("Accept") && !key.equalsIgnoreCase("If-None-Match")
                            && !key.equalsIgnoreCase("X-GitHub-Api-Version"))
                        throw new IOException("Unsupported request header");
                    if (h.getValue().indexOf('\r') >= 0 || h.getValue().indexOf('\n') >= 0)
                        throw new IOException("Invalid request header");
                    c.setRequestProperty(key, h.getValue());
                }
                try {
                    int code = c.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String location = c.getHeaderField("Location");
                        if (location == null) throw new IOException("Redirect has no location");
                        url = https(new URL(url, location).toString());
                        c.disconnect();
                        continue;
                    }
                    Map<String, String> responseHeaders = new HashMap<>();
                    for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet())
                        if (h.getKey() != null && h.getValue() != null && !h.getValue().isEmpty())
                            responseHeaders.put(h.getKey(), h.getValue().get(0));
                    InputStream body = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
                    return new Response(code, responseHeaders, body, new Runnable() {
                        public void run() { c.disconnect(); }
                    });
                } catch (IOException | RuntimeException e) {
                    c.disconnect();
                    throw e;
                }
            }
            throw new IOException("Too many redirects");
        }
    }
    static URL https(String value) throws IOException {
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null)
                throw new IOException("An explicit HTTPS URL without credentials or fragment is required");
            return uri.toURL();
        } catch (URISyntaxException | IllegalArgumentException e) { throw new IOException("Invalid HTTPS URL", e); }
    }
    static byte[] bytes(Response response, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(response.body, out, max);
        return out.toByteArray();
    }
    static long copy(InputStream in, OutputStream out, long max) throws IOException {
        if (in == null) throw new IOException("Missing response body");
        long count = 0, started = System.nanoTime();
        byte[] buffer = new byte[32768];
        int n;
        while ((n = in.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Download cancelled");
            if (System.nanoTime() - started > 120000000000L) throw new IOException("Download deadline exceeded");
            count += n;
            if (count > max) throw new IOException("Download exceeds size limit");
            out.write(buffer, 0, n);
        }
        return count;
    }
    static String sha256(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32768]; int n;
            while ((n = in.read(buffer)) != -1) md.update(buffer, 0, n);
            return hex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }
    static String hex(byte[] bytes) {
        char[] hex = "0123456789abcdef".toCharArray(), out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            out[i * 2] = hex[(bytes[i] & 255) >>> 4]; out[i * 2 + 1] = hex[bytes[i] & 15];
        }
        return new String(out);
    }
    static String hash(String text) throws IOException {
        if (text == null || !text.matches("(?i)[a-f0-9]{64}")) throw new IOException("Invalid SHA-256 digest");
        return text.toLowerCase(Locale.US);
    }
    static long retryAt(Response response, long now) {
        long retry = now + 3600000L;
        String after = response.header("Retry-After");
        if (after != null) {
            try {
                long seconds = Long.parseLong(after);
                if (seconds >= 0 && seconds <= 31536000L) retry = Math.max(retry, now + seconds * 1000L);
            } catch (NumberFormatException e) {
                try {
                    SimpleDateFormat f = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
                    f.setLenient(false);
                    retry = Math.max(retry, f.parse(after).getTime());
                } catch (Exception ignored) { }
            }
        }
        String reset = response.header("X-RateLimit-Reset");
        if (reset != null) try {
            long seconds = Long.parseLong(reset);
            if (seconds > 0 && seconds < Long.MAX_VALUE / 1000)
                retry = Math.max(retry, seconds * 1000L);
        } catch (NumberFormatException ignored) { }
        return retry;
    }
    private UpdaterHttp() {}
}
