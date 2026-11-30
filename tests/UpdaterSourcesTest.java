package com.android.cts.kitsunebihome;

import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

public final class UpdaterSourcesTest {
    static int checks;
    static File work;
    interface Action { void run() throws Exception; }
    static void yes(boolean value, String label) {
        checks++; if (!value) throw new AssertionError(label);
    }
    static void refused(Action action, String label) throws Exception {
        checks++;
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected refusal: " + label);
    }
    static byte[] fixture(String name) throws IOException {
        return Files.readAllBytes(new File(work, name).toPath());
    }
    static final class Fake implements UpdaterHttp.Transport {
        final ArrayDeque<UpdaterHttp.Response> pending = new ArrayDeque<>();
        final ArrayList<String> urls = new ArrayList<>();
        Map<String, String> lastHeaders;
        int closed;
        Fake add(int status, byte[] body, String... headers) {
            Map<String, String> h = new HashMap<>();
            for (int i = 0; i < headers.length; i += 2) h.put(headers[i], headers[i + 1]);
            pending.add(new UpdaterHttp.Response(status, h, new ByteArrayInputStream(body) {
                public void close() throws IOException { closed++; super.close(); }
            }));
            return this;
        }
        public UpdaterHttp.Response get(String url, Map<String, String> headers) throws IOException {
            urls.add(url); lastHeaders = new HashMap<>(headers);
            if (pending.isEmpty()) throw new IOException("Unexpected fake request: " + url);
            return pending.remove();
        }
    }
    static JSONObject asset(String name) throws Exception {
        return new JSONObject().put("name", name).put("state", "uploaded").put("size", 4)
                .put("browser_download_url", "https://example.org/" + name);
    }
    static byte[] release(JSONObject... assets) throws Exception {
        JSONArray a = new JSONArray(); for (JSONObject asset : assets) a.put(asset);
        return new JSONObject().put("draft", false).put("prerelease", false)
                .put("tag_name", "v2.0").put("assets", a).toString().getBytes("UTF-8");
    }
    static UpdaterSources githubSource(Fake f) { return new UpdaterSources(f, new UpdaterSources.GithubBudget()); }
    static final long NOW = 1800000000000L;

    static void githubTests() throws Exception {
        Fake f = new Fake().add(200, release(asset("app.apk"), asset("notes.txt")), "ETag", "\"first\"");
        UpdaterSources s = githubSource(f);
        UpdaterSources.GithubCache cache = new UpdaterSources.GithubCache();
        UpdaterSources.Candidate c = s.github("user", "repo", null, cache, NOW, false);
        yes(c.name.equals("app.apk") && c.versionCode == -1 && c.size == 4, "one APK selected");
        yes(c.versionName.equals("v2.0"), "tag is display label only");
        yes(f.urls.get(0).equals("https://api.github.com/repos/user/repo/releases/latest"), "latest stable endpoint");
        yes(f.lastHeaders.get("Accept").equals("application/vnd.github+json"), "REST accept");
        yes(f.closed == 1, "release response closed");
        refused(() -> s.github("user", "repo", null, cache, NOW + 500, true), "manual throttle");
        refused(() -> s.github("user", "repo", null, cache, NOW + 60001, false), "daily background throttle");
        yes(f.urls.size() == 1, "throttle does not make HTTP call");
        f.add(304, new byte[0]);
        yes(s.github("user", "repo", null, cache, NOW + 60001, true) == c, "304 retains cached candidate");
        yes("\"first\"".equals(f.lastHeaders.get("If-None-Match")), "ETag conditional header");
        refused(() -> s.github("user", "different", null, cache, NOW + 120002, true), "cache source binding");
        refused(() -> githubSource(new Fake().add(304, new byte[0])).github(
                "user", "repo", null, new UpdaterSources.GithubCache(), NOW, true), "304 without cache");

        refused(() -> githubSource(new Fake().add(200, release(asset("a.apk"), asset("b.apk")))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "ambiguous APKs");
        refused(() -> githubSource(new Fake().add(200, release(asset("a.txt")))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "no APK");
        UpdaterSources.Candidate selected = githubSource(new Fake().add(200, release(
                asset("arm.apk"), asset("x86.apk")))).github("u", "r", "arm\\.apk",
                new UpdaterSources.GithubCache(), NOW, true);
        yes(selected.name.equals("arm.apk"), "whole-name regex");
        refused(() -> githubSource(new Fake().add(200, release(asset("xarm.apk")))).github(
                "u", "r", "arm\\.apk", new UpdaterSources.GithubCache(), NOW, true), "regex is not substring");
        refused(() -> githubSource(new Fake()).github(
                "u", "r", "[", new UpdaterSources.GithubCache(), NOW, true), "invalid regex");
        Fake rejectedPattern = new Fake();
        for (String regex : new String[]{"(a)\\1\\.apk", "(?=arm).*\\.apk", "(?<=arm).*\\.apk",
                "((a{1000}){1000}){1000}", String.join("", Collections.nCopies(257, "a"))}) {
            refused(() -> githubSource(rejectedPattern).github("u", "r", regex,
                    new UpdaterSources.GithubCache(), NOW, true), "unsupported or excessive RE2 regex");
        }
        yes(rejectedPattern.urls.isEmpty(), "bad regex rejected before HTTP and request budget");
        String adversarial = String.join("", Collections.nCopies(500, "a")) + "!.apk";
        refused(() -> githubSource(new Fake().add(200, release(asset(adversarial)))).github(
                "u", "r", "(a+)+\\.apk", new UpdaterSources.GithubCache(), NOW, true),
                "nested quantifiers have bounded nonmatch without backtracking");
        UpdaterSources.Candidate alternation = githubSource(new Fake().add(200, release(asset("arm64.apk"))))
                .github("u", "r", "(?i)(arm|arm64)\\.apk", new UpdaterSources.GithubCache(), NOW, true);
        yes(alternation.name.equals("arm64.apk"), "RE2 alternation and inline case flag retained");
        UpdaterSources.Candidate unicode = githubSource(new Fake().add(200, release(asset("\u1c80.apk"))))
                .github("u", "r", "(?i)\u1c80\\.apk", new UpdaterSources.GithubCache(), NOW, true);
        yes(unicode.name.equals("\u1c80.apk"), "asymmetric Unicode case fold terminates");
        refused(() -> githubSource(new Fake()).github(
                "../u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "owner injection");
        refused(() -> githubSource(new Fake()).github(
                "u", "r/path", null, new UpdaterSources.GithubCache(), NOW, true), "repo injection");
        JSONObject pre = new JSONObject(new String(release(asset("a.apk")), "UTF-8")).put("prerelease", true);
        refused(() -> githubSource(new Fake().add(200, pre.toString().getBytes("UTF-8"))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "prerelease");
        JSONObject draft = new JSONObject(new String(release(asset("a.apk")), "UTF-8")).put("draft", true);
        refused(() -> githubSource(new Fake().add(200, draft.toString().getBytes("UTF-8"))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "draft");
        refused(() -> githubSource(new Fake().add(200, release(asset("a.apk").put("state", "new")))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "not uploaded");
        refused(() -> githubSource(new Fake().add(200, release(asset("a.apk").put("size", 0)))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "empty APK");
        refused(() -> githubSource(new Fake().add(200, release(asset("a.apk").put(
                "browser_download_url", "http://example.org/a.apk")))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "HTTP asset");
        refused(() -> githubSource(new Fake().add(200, release(asset("a.apk").put("digest", "sha256:no")))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "bad digest");
        for (int code : new int[]{403, 429}) {
            Fake limited = new Fake().add(code, new byte[0], "Retry-After", "7200");
            UpdaterSources.GithubCache lc = new UpdaterSources.GithubCache();
            UpdaterSources.GithubBudget budget = new UpdaterSources.GithubBudget();
            UpdaterSources ls = new UpdaterSources(limited, budget);
            refused(() -> ls.github("u", "r", null, lc, NOW, true), "rate response " + code);
            yes(lc.retryAt == NOW + 7200000, "Retry-After honored");
            refused(() -> ls.github("u", "other", null, new UpdaterSources.GithubCache(), NOW + 60001, true),
                    "shared GitHub backoff");
            yes(limited.urls.size() == 1, "rate limit never busy loops");
        }
        UpdaterSources.GithubBudget budget = new UpdaterSources.GithubBudget();
        for (int n = 0; n < 60; n++) budget.take(NOW + n);
        refused(() -> budget.take(NOW + 100), "60 request rolling hourly cap");
        budget.take(NOW + 3600001);
        yes(budget.attempts.size() == 59, "expired hourly attempts pruned");
        refused(() -> githubSource(new Fake().add(404, new byte[0])).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "404");
        refused(() -> githubSource(new Fake().add(200, "{".getBytes("UTF-8"))).github(
                "u", "r", null, new UpdaterSources.GithubCache(), NOW, true), "malformed JSON");
    }
    static void downloadTests() throws Exception {
        UpdaterSources source = githubSource(new Fake());
        yes(UpdaterSources.MAX_APK_BYTES == 512L * 1024 * 1024, "source cap is 512 MiB like installer");
        new UpdaterSources.Candidate("https://example.org/a", "a.apk", "", -1,
                UpdaterSources.MAX_APK_BYTES, null);
        refused(() -> new UpdaterSources.Candidate("https://example.org/a", "a.apk", "", -1,
                UpdaterSources.MAX_APK_BYTES + 1, null), "oversize candidate refused before download");

        for (String bad : new String[]{"http://example.org/a.apk", "file:///tmp/a.apk", "https://u:p@example.org/a.apk",
                "https://example.org/a.apk#fragment", "https:///a.apk"}) {
            refused(() -> source.direct(bad), "explicit HTTPS " + bad);
        }
        yes(source.direct("https://example.org/download?id=1").versionCode == -1, "direct URL does not infer version");
        byte[] bytes = new byte[]{1, 2, 3, 4};
        Fake good = new Fake().add(200, bytes);
        File downloaded = githubSource(good).download(new UpdaterSources.Candidate(
                "https://example.org/a", "a.apk", "", -1, 4,
                UpdaterHttp.hex(MessageDigest.getInstance("SHA-256").digest(bytes))), work);
        yes(Arrays.equals(bytes, Files.readAllBytes(downloaded.toPath())), "download preserves exact bytes");
        yes(good.closed == 1, "download response closed");
        yes(downloaded.delete(), "caller owns successful private download");
        int before = work.list().length;
        refused(() -> githubSource(new Fake().add(200, bytes)).download(new UpdaterSources.Candidate(
                "https://example.org/a", "a.apk", "", -1, 3, null), work), "oversize APK");
        refused(() -> githubSource(new Fake().add(200, bytes)).download(new UpdaterSources.Candidate(
                "https://example.org/a", "a.apk", "", -1, 5, null), work), "truncated APK");
        refused(() -> githubSource(new Fake().add(200, bytes)).download(new UpdaterSources.Candidate(
                "https://example.org/a", "a.apk", "", -1, 4, String.join("", Collections.nCopies(64, "0"))), work),
                "download digest mismatch");
        refused(() -> githubSource(new Fake().add(200, new byte[0])).download(
                source.direct("https://example.org/a"), work), "empty direct download");
        yes(before == work.list().length, "all failed private downloads deleted");
        refused(() -> UpdaterHttp.bytes(new UpdaterHttp.Response(200, Collections.<String,String>emptyMap(),
                new ByteArrayInputStream(bytes)), 3), "metadata body cap");
        UpdaterHttp.Response dated = new UpdaterHttp.Response(429, Collections.singletonMap("Retry-After",
                "Sat, 16 Jan 2027 10:00:00 GMT"), null);
        yes(UpdaterHttp.retryAt(dated, 1) > 3600001L, "HTTP-date Retry-After");
    }
    static UpdaterFdroidSource.Repository repo(String pin) throws Exception {
        return new UpdaterFdroidSource.Repository("https://repo.example/fdroid/repo/index-v2.json", pin);
    }
    static UpdaterFdroidSource.Result fdroid(String fixture, String pin, long minimum,
                                             String indexFixture) throws Exception {
        Fake http = new Fake().add(200, fixture(fixture + ".jar"))
                .add(200, fixture(indexFixture + ".json"));
        UpdaterFdroidSource.Result result = new UpdaterFdroidSource(http).check(repo(pin), "org.example.app",
                28, new HashSet<>(Arrays.asList("arm64-v8a", "armeabi-v7a")), minimum, NOW, work);
        yes(http.closed == 2, "both F-Droid responses closed");
        yes(http.urls.get(0).equals("https://repo.example/fdroid/repo/entry.jar"), "entry path");
        yes(http.urls.get(1).equals("https://repo.example/fdroid/repo/index-v2.json"), "index path");
        return result;
    }
    static void fdroidTests() throws Exception {
        String pin = UpdaterHttp.hex(MessageDigest.getInstance("SHA-256").digest(fixture("a.der")));
        String wrong = UpdaterHttp.hex(MessageDigest.getInstance("SHA-256").digest(fixture("b.der")));
        int before = work.list().length;
        UpdaterFdroidSource.Result valid = fdroid("valid", pin, 0, "valid");
        yes(valid.candidate.url.equals("https://repo.example/fdroid/repo/app.apk"), "leading slash is repo-relative");
        yes(valid.candidate.versionCode == 2 && valid.timestamp == NOW, "verified index candidate");
        yes(valid.candidate.sha256.equals(UpdaterHttp.sha256(new File(work, "payload.apk"))), "APK digest retained");
        UpdaterSources downloader = githubSource(new Fake().add(200, fixture("payload.apk")));
        File apk = downloader.download(valid.candidate, work);
        yes(apk.delete(), "verified-chain APK download");
        yes(fdroid("selection", pin, NOW, "selection").candidate.versionCode == 3,
                "highest stable SDK and ABI-compatible version");
        for (String bad : new String[]{"wrong", "unsigned", "tampered", "multi", "future", "format",
                "badsize", "badhash", "ambiguous", "traversal", "nomatch"}) {
            refused(() -> fdroid(bad, pin, 0, bad.equals("tampered") ? "valid" : bad), "F-Droid " + bad);
        }
        for (String bad : new String[]{"extra-payload", "duplicate", "oversized-entry", "expanded-total",
                "excessive-entries"}) {
            refused(() -> UpdaterFdroidSource.verifiedEntry(new File(work, bad + ".jar"), pin),
                    "bounded signed JAR envelope " + bad);
        }
        refused(() -> fdroid("valid", wrong, 0, "valid"), "changed approved repo fingerprint");
        refused(() -> fdroid("valid", pin, NOW + 1, "valid"), "signed rollback");
        refused(() -> fdroid("valid", pin, 0, "selection"), "tampered/swapped index");
        refused(() -> repo(null), "no TOFU");
        refused(() -> repo("bad"), "malformed fingerprint");
        UpdaterFdroidSource.Repository r = repo(pin);
        for (String name : new String[]{"/../a.apk", "//evil.example/a.apk", "/a/./b.apk",
                "/a%2f..%2fb.apk", "/a.apk?x=y", "https://evil.example/a.apk", "/a//b.apk"}) {
            refused(() -> UpdaterFdroidSource.repoFile(r, name), "repo file path " + name);
        }
        yes(UpdaterFdroidSource.repoFile(r, "/sub/app.apk").endsWith("/repo/sub/app.apk"), "safe subdirectories");
        yes(before == work.list().length, "F-Droid temporary files always deleted");
    }
    public static void main(String[] args) throws Exception {
        work = new File(args[0]);
        githubTests(); downloadTests(); fdroidTests();
        System.out.println("PASS " + checks + " updater source checks (fake HTTP, real JAR signatures, host JVM only)");
    }
}
