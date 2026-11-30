package com.android.cts.kitsunebihome;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.*;
import java.util.jar.*;
import org.json.*;

/** Mandatory signed entry.jar -> hashed/sized index-v2 -> hashed/sized APK chain.
 * Uses Android's maintained JAR verifier, not a custom signature implementation.
 * No TOFU: fingerprint must already have been explicitly approved in the caller's repo store. */
final class UpdaterFdroidSource {
    static final long MAX_INDEX_BYTES = 128L * 1024 * 1024;
    static final int MAX_ENTRY_BYTES = 1024 * 1024;
    static final class Repository {
        final String baseUrl, approvedFingerprint;
        Repository(String repoOrIndexUrl, String userApprovedFingerprint) throws IOException {
            URL input = UpdaterHttp.https(repoOrIndexUrl);
            if (input.getQuery() != null) throw new IOException("Repository URL must not have a query");
            String url = input.toString();
            if (url.endsWith("/index-v2.json")) url = url.substring(0, url.length() - "/index-v2.json".length());
            while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
            baseUrl = url;
            if (userApprovedFingerprint == null) throw new IOException("Approve the repository fingerprint first");
            approvedFingerprint = UpdaterHttp.hash(userApprovedFingerprint.replace(":", "").replace(" ", ""));
        }
    }
    static final class Result {
        final UpdaterSources.Candidate candidate;
        final long timestamp;
        Result(UpdaterSources.Candidate candidate, long timestamp) {
            this.candidate = candidate; this.timestamp = timestamp;
        }
    }
    private final UpdaterHttp.Transport http;
    UpdaterFdroidSource(UpdaterHttp.Transport http) { this.http = http; }

    /** Persist timestamp only after success. Retain it across restarts to reject repository rollback.
     * Metadata never authorizes an install: caller must verify actual APK signers/package/version. */
    Result check(Repository repo, String packageName, int sdk, Set<String> deviceAbis,
                 long minimumAcceptedTimestamp, long now, File privateDirectory) throws IOException {
        if (packageName == null || !packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
            throw new IOException("Invalid package name");
        if (sdk < 21 || deviceAbis == null) throw new IOException("Device compatibility information is required");
        File jar = File.createTempFile("fdroid-entry-", ".jar", privateDirectory);
        File index = null;
        try {
            fetch(repo.baseUrl + "/entry.jar", jar, MAX_ENTRY_BYTES, -1, null);
            JSONObject entry = verifiedEntry(jar, repo.approvedFingerprint);
            try {
                long timestamp = entry.getLong("timestamp");
                if (timestamp <= 0 || timestamp < minimumAcceptedTimestamp || timestamp > now + 86400000L)
                    throw new IOException("Repository timestamp is invalid or rolled back");
                long format = entry.getLong("version");
                if (format < 20000 || format >= 30000) throw new IOException("Unsupported F-Droid index format");
                JSONObject descriptor = entry.getJSONObject("index");
                if (!"/index-v2.json".equals(descriptor.getString("name")))
                    throw new IOException("Expected index-v2.json descriptor");
                long size = descriptor.getLong("size");
                if (size <= 0 || size > MAX_INDEX_BYTES) throw new IOException("Repository index exceeds size limit");
                String hash = UpdaterHttp.hash(descriptor.getString("sha256"));
                index = File.createTempFile("fdroid-index-", ".json", privateDirectory);
                fetch(repo.baseUrl + "/index-v2.json", index, size, size, hash);
                return new Result(readIndex(index, repo, packageName, sdk, deviceAbis, timestamp), timestamp);
            } catch (JSONException e) { throw new IOException("Malformed signed F-Droid entry", e); }
        } finally {
            jar.delete();
            if (index != null) index.delete();
        }
    }

    private void fetch(String url, File to, long cap, long expectedSize, String expectedHash) throws IOException {
        try (UpdaterHttp.Response r = http.get(url, Collections.<String, String>emptyMap());
             OutputStream out = new FileOutputStream(to)) {
            UpdaterSources.requireOk(r);
            long size = UpdaterHttp.copy(r.body, out, cap);
            if (size == 0 || (expectedSize >= 0 && size != expectedSize)) throw new IOException("F-Droid file size mismatch");
        }
        if (expectedHash != null && !expectedHash.equals(UpdaterHttp.sha256(to)))
            throw new IOException("F-Droid index SHA-256 mismatch");
    }

    static JSONObject verifiedEntry(File file, String approvedFingerprint) throws IOException {
        String pin = UpdaterHttp.hash(approvedFingerprint);
        try (JarFile jar = new JarFile(file, true)) {
            Set<String> names = new HashSet<>();
            JarEntry payload = null;
            Enumeration<JarEntry> entries = jar.entries();
            int count = 0; long expanded = 0;
            while (entries.hasMoreElements()) {
                JarEntry e = entries.nextElement();
                if (++count > 64 || !names.add(e.getName())) throw new IOException("Duplicate or excessive JAR entries");
                if (e.isDirectory()) continue;
                if (!e.getName().startsWith("META-INF/")) {
                    if (!"entry.json".equals(e.getName()) || payload != null)
                        throw new IOException("Expected one entry.json payload");
                    payload = e;
                }
                // Also bound all metadata decompression. JAR verifier may inspect signatures on first read.
                if (e.getSize() < 0 || e.getSize() > MAX_ENTRY_BYTES)
                    throw new IOException("Oversized JAR entry");
                expanded += e.getSize();
                if (expanded > 2L * MAX_ENTRY_BYTES) throw new IOException("Oversized expanded JAR");
            }
            if (payload == null) throw new IOException("Signed entry.json is missing");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = jar.getInputStream(payload)) {
                UpdaterHttp.copy(in, out, MAX_ENTRY_BYTES); // Must reach EOF before asking for signers.
            }
            CodeSigner[] signers = payload.getCodeSigners();
            if (signers == null || signers.length != 1) throw new IOException("Repository entry must have exactly one signer");
            List<? extends Certificate> chain = signers[0].getSignerCertPath().getCertificates();
            if (chain.isEmpty()) throw new IOException("Repository signing certificate is missing");
            String actual = UpdaterHttp.hex(MessageDigest.getInstance("SHA-256").digest(chain.get(0).getEncoded()));
            if (!pin.equals(actual)) throw new IOException("Repository fingerprint changed; explicit approval is required");
            return new JSONObject(new String(out.toByteArray(), "UTF-8"));
        } catch (GeneralSecurityException | SecurityException | JSONException e) {
            throw new IOException("Invalid repository JAR signature or entry", e);
        }
    }

    private static UpdaterSources.Candidate readIndex(File index, Repository repo, String pkg, int sdk,
                                                      Set<String> abis, long timestamp) throws IOException {
        // Stream past unrelated packages. Never materialize the full official repository in RAM.
        UpdaterSources.Candidate chosen = null;
        boolean found = false, sawPackages = false;
        long indexTimestamp = -1;
        Set<String> top = new HashSet<>();
        try (JsonReader in = new JsonReader(new InputStreamReader(new FileInputStream(index), "UTF-8"))) {
            in.setLenient(false);
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                if (!top.add(key)) throw new IOException("Duplicate index field");
                if ("repo".equals(key)) {
                    in.beginObject(); Set<String> fields = new HashSet<>();
                    while (in.hasNext()) {
                        String f = in.nextName();
                        if (!fields.add(f)) throw new IOException("Duplicate repo field");
                        if ("timestamp".equals(f)) indexTimestamp = in.nextLong(); else in.skipValue();
                    }
                    in.endObject();
                } else if ("packages".equals(key)) {
                    sawPackages = true; in.beginObject();
                    while (in.hasNext()) {
                        String name = in.nextName();
                        if (!pkg.equals(name)) { in.skipValue(); continue; }
                        if (found) throw new IOException("Duplicate target package");
                        found = true;
                        chosen = readPackage(in, repo, sdk, abis);
                    }
                    in.endObject();
                } else in.skipValue();
            }
            in.endObject();
            if (in.peek() != JsonToken.END_DOCUMENT) throw new IOException("Trailing index content");
        } catch (JSONException | IllegalStateException | NumberFormatException e) {
            throw new IOException("Malformed F-Droid index", e);
        }
        if (!sawPackages || indexTimestamp != timestamp) throw new IOException("F-Droid index timestamp mismatch");
        if (!found || chosen == null) throw new IOException("No unambiguous compatible stable APK for this package");
        return chosen;
    }

    private static UpdaterSources.Candidate readPackage(JsonReader in, Repository repo, int sdk,
                                                        Set<String> abis) throws IOException, JSONException {
        UpdaterSources.Candidate chosen = null;
        boolean ambiguous = false;
        Set<String> fields = new HashSet<>();
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            if (!fields.add(field)) throw new IOException("Duplicate package field");
            if (!"versions".equals(field)) { in.skipValue(); continue; }
            in.beginObject(); Set<String> versions = new HashSet<>();
            while (in.hasNext()) {
                String id = in.nextName();
                if (versions.size() >= 10000 || !versions.add(id)) throw new IOException("Duplicate or excessive versions");
                JSONObject version = readObject(in, 0);
                JSONArray channels = version.optJSONArray("releaseChannels");
                if (channels != null && channels.length() > 0) continue;
                JSONObject manifest = version.getJSONObject("manifest");
                JSONObject usesSdk = manifest.optJSONObject("usesSdk");
                if (usesSdk != null && (usesSdk.optInt("minSdkVersion", 1) > sdk
                        || usesSdk.optInt("maxSdkVersion", Integer.MAX_VALUE) < sdk)) continue;
                JSONArray nativecode = manifest.optJSONArray("nativecode");
                if (nativecode != null && nativecode.length() > 0) {
                    boolean compatible = false;
                    for (int n = 0; n < nativecode.length(); n++)
                        if (abis.contains(nativecode.getString(n))) compatible = true;
                    if (!compatible) continue;
                }
                long code = manifest.getLong("versionCode");
                if (code < 0) throw new IOException("Negative APK version code");
                JSONObject file = version.getJSONObject("file");
                String name = file.getString("name");
                if (!name.toLowerCase(Locale.US).endsWith(".apk")) continue;
                long size = file.getLong("size");
                String hash = UpdaterHttp.hash(file.getString("sha256"));
                UpdaterSources.Candidate candidate = new UpdaterSources.Candidate(repoFile(repo, name),
                        name.substring(name.lastIndexOf('/') + 1), manifest.optString("versionName", ""),
                        code, size, hash);
                if (chosen == null || code > chosen.versionCode) { chosen = candidate; ambiguous = false; }
                else if (code == chosen.versionCode) ambiguous = true;
            }
            in.endObject();
        }
        in.endObject();
        if (ambiguous) throw new IOException("Ambiguous compatible APK variants at the latest version");
        return chosen;
    }
    static String repoFile(Repository repo, String name) throws IOException {
        // Index file names start with / but are relative to the repository directory, NOT host root.
        if (name == null || !name.startsWith("/") || name.startsWith("//")
                || !name.matches("/[A-Za-z0-9_./+@=-]+"))
            throw new IOException("Invalid repository file path");
        for (String part : name.substring(1).split("/", -1))
            if (part.isEmpty() || ".".equals(part) || "..".equals(part))
                throw new IOException("Repository path traversal");
        String result = repo.baseUrl + name;
        UpdaterHttp.https(result);
        return result;
    }
    private static JSONObject readObject(JsonReader in, int depth) throws IOException, JSONException {
        if (depth > 32) throw new IOException("Index metadata nesting exceeds limit");
        JSONObject object = new JSONObject(); in.beginObject(); int count = 0;
        while (in.hasNext()) {
            String name = in.nextName();
            if (++count > 4096 || object.has(name)) throw new IOException("Duplicate or excessive metadata fields");
            object.put(name, readValue(in, depth + 1));
        }
        in.endObject(); return object;
    }
    private static Object readValue(JsonReader in, int depth) throws IOException, JSONException {
        if (depth > 32) throw new IOException("Index metadata nesting exceeds limit");
        JsonToken token = in.peek();
        if (token == JsonToken.BEGIN_OBJECT) return readObject(in, depth + 1);
        if (token == JsonToken.BEGIN_ARRAY) {
            JSONArray a = new JSONArray(); in.beginArray();
            while (in.hasNext()) {
                if (a.length() >= 4096) throw new IOException("Excessive metadata array");
                a.put(readValue(in, depth + 1));
            }
            in.endArray(); return a;
        }
        if (token == JsonToken.NULL) { in.nextNull(); return JSONObject.NULL; }
        if (token == JsonToken.BOOLEAN) return in.nextBoolean();
        if (token == JsonToken.NUMBER) {
            String number = in.nextString();
            try { return Long.valueOf(number); }
            catch (NumberFormatException e) { throw new IOException("Expected integral metadata number", e); }
        }
        String text = in.nextString();
        if (text.length() > 1024 * 1024) throw new IOException("Oversized metadata string");
        return text;
    }
}
