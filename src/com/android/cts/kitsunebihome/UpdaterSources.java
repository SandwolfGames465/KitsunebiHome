package com.android.cts.kitsunebihome;

import java.io.*;
import java.net.URL;
import java.util.*;
import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import org.json.*;

/** Source metadata is never APK trust. Every downloaded file still needs ApkTrustVerifier
 * plus the installed package/version check before any install reservation is taken. */
final class UpdaterSources {
    static final long MAX_APK_BYTES = 512L * 1024 * 1024;
    static final class Candidate {
        final String url, name, versionName, sha256;
        final long versionCode, size;
        Candidate(String url, String name, String versionName, long versionCode, long size,
                  String sha256) throws IOException {
            UpdaterHttp.https(url);
            if (size == 0 || size < -1 || size > MAX_APK_BYTES) throw new IOException("Invalid APK size");
            this.url = url; this.name = name; this.versionName = versionName;
            this.versionCode = versionCode; this.size = size;
            this.sha256 = sha256 == null ? null : UpdaterHttp.hash(sha256);
        }
    }
    /** Persist all fields per exact source configuration. A 304 needs the prior candidate.
     * Caller serializes access/checks and must persist changes even when check throws. */
    static final class GithubCache {
        String sourceKey, etag;
        Candidate candidate;
        long lastAttempt, nextBackgroundAt, retryAt;
    }
    /** Share one instance across all tracked GitHub sources. Persist attempts across process restarts. */
    static final class GithubBudget {
        final ArrayList<Long> attempts = new ArrayList<>();
        long blockedUntil;
        synchronized void take(long now) throws SourceException {
            if (now < blockedUntil) throw new SourceException("GitHub is rate limited", blockedUntil);
            for (Iterator<Long> i = attempts.iterator(); i.hasNext();) {
                long t = i.next();
                if (now >= t && now - t >= 3600000L) i.remove();
            }
            if (attempts.size() >= 60) throw new SourceException("GitHub hourly request budget exhausted",
                    attempts.get(0) + 3600000L);
            attempts.add(now);
        }
        synchronized void block(long until) { blockedUntil = Math.max(blockedUntil, until); }
    }
    static final class SourceException extends IOException {
        final long retryAt;
        SourceException(String message, long retryAt) { super(message); this.retryAt = retryAt; }
    }
    private final UpdaterHttp.Transport http;
    private final GithubBudget githubBudget;
    UpdaterSources(UpdaterHttp.Transport http, GithubBudget budget) {
        this.http = http; this.githubBudget = budget;
    }
    Candidate github(String owner, String repo, String exactNameRegex, GithubCache cache,
                     long now, boolean manual) throws IOException {
        if (owner == null || !owner.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}")
                || repo == null || !repo.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}"))
            throw new IOException("Invalid GitHub owner/repository");
        // RE2/J is linear-time, unlike Java backtracking regexes on untrusted patterns.
        // Unsupported constructs fail visibly rather than falling back to java.util.regex.
        Pattern selection = null;
        if (exactNameRegex != null && !exactNameRegex.isEmpty()) {
            if (exactNameRegex.length() > 256) throw new IOException("Asset regex is too long");
            try { selection = Pattern.compile(exactNameRegex); }
            catch (PatternSyntaxException e) { throw new IOException("Invalid RE2 asset regex (backreferences and lookaround are unsupported)", e); }
        }
        String key = owner + "/" + repo + "\n" + (exactNameRegex == null ? "" : exactNameRegex);
        if (cache.sourceKey != null && !key.equals(cache.sourceKey))
            throw new IOException("Source configuration changed; use a fresh GitHub cache");
        cache.sourceKey = key;
        long allowed = Math.max(cache.retryAt, manual
                ? (cache.lastAttempt == 0 ? 0 : cache.lastAttempt + 60000L) : cache.nextBackgroundAt);
        if (now < allowed) throw new SourceException("GitHub check is throttled", allowed);
        githubBudget.take(now);
        cache.lastAttempt = now;
        cache.nextBackgroundAt = now + 86400000L;
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "application/vnd.github+json");
        headers.put("X-GitHub-Api-Version", "2026-03-10");
        if (cache.etag != null && cache.candidate != null) headers.put("If-None-Match", cache.etag);
        try (UpdaterHttp.Response r = http.get("https://api.github.com/repos/" + owner + "/" + repo
                + "/releases/latest", headers)) {
            if (r.status == 403 || r.status == 429) {
                cache.retryAt = UpdaterHttp.retryAt(r, now);
                githubBudget.block(cache.retryAt);
                throw new SourceException("GitHub refused this check (HTTP " + r.status + ")", cache.retryAt);
            }
            if (r.status == 304) {
                if (cache.candidate == null || cache.etag == null) throw new IOException("304 without a cached release");
                return cache.candidate;
            }
            requireOk(r);
            try {
                JSONObject release = new JSONObject(new String(UpdaterHttp.bytes(r, 2 * 1024 * 1024), "UTF-8"));
                if (release.getBoolean("draft") || release.getBoolean("prerelease"))
                    throw new IOException("Only stable, published releases are supported");
                JSONArray assets = release.getJSONArray("assets");
                JSONObject chosen = null;
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    String name = asset.getString("name");
                    if (name.length() > 512) throw new IOException("Asset name is too long");
                    if (!name.toLowerCase(Locale.US).endsWith(".apk")
                            || (selection != null && !selection.matcher(name).matches())) continue;
                    if (chosen != null) throw new IOException("Ambiguous APK assets; set an exact asset name regex");
                    chosen = asset;
                }
                if (chosen == null) throw new IOException("No matching APK asset");
                if (!"uploaded".equals(chosen.getString("state"))) throw new IOException("APK asset is not uploaded");
                String digest = chosen.optString("digest", "");
                if (!digest.isEmpty() && !digest.startsWith("sha256:"))
                    throw new IOException("Unsupported release digest");
                Candidate result = new Candidate(chosen.getString("browser_download_url"),
                        chosen.getString("name"), release.getString("tag_name"), -1,
                        chosen.getLong("size"), digest.isEmpty() ? null : digest.substring(7));
                cache.etag = r.header("ETag"); cache.candidate = result; cache.retryAt = 0;
                return result;
            } catch (JSONException e) { throw new IOException("Malformed GitHub release metadata", e); }
        }
    }
    /** Explicit URL only. Version and package come from the verified APK, never guessed from a name. */
    Candidate direct(String explicitHttpsUrl) throws IOException {
        URL url = UpdaterHttp.https(explicitHttpsUrl);
        String name = url.getPath();
        name = name.substring(name.lastIndexOf('/') + 1);
        return new Candidate(explicitHttpsUrl, name.isEmpty() ? "download.apk" : name, "", -1, -1, null);
    }
    /** Returns a new private file. Partial/invalid downloads are always deleted. Caller owns success.
     * privateDirectory must be app-private storage, never shared external storage or /data/local/tmp. */
    File download(Candidate candidate, File privateDirectory) throws IOException {
        File file = File.createTempFile("updater-", ".apk", privateDirectory);
        boolean success = false;
        try {
            try (UpdaterHttp.Response r = http.get(candidate.url, Collections.<String, String>emptyMap());
                 OutputStream out = new FileOutputStream(file)) {
                requireOk(r);
                long cap = candidate.size >= 0 ? candidate.size : MAX_APK_BYTES;
                long size = UpdaterHttp.copy(r.body, out, cap);
                if (size == 0 || (candidate.size >= 0 && size != candidate.size))
                    throw new IOException("APK size does not match source metadata");
            }
            if (candidate.sha256 != null && !candidate.sha256.equals(UpdaterHttp.sha256(file)))
                throw new IOException("APK SHA-256 does not match source metadata");
            success = true;
            return file;
        } finally { if (!success) file.delete(); }
    }
    static void requireOk(UpdaterHttp.Response r) throws IOException {
        if (r.status != 200) throw new IOException("Source returned HTTP " + r.status);
    }
}
