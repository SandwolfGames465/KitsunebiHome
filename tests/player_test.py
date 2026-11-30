#!/usr/bin/env python3
"""JVM checks for M3U/cache/header/remote-number logic. Not Android rendering tests."""
from pathlib import Path
import shutil
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[1]
sdk = repo / "sdk/android-36/android.jar"
context = """
package android.content;
public class Context {
  final java.io.File dir;
  public Context(java.io.File d) { dir = d; }
  public Context getApplicationContext() { return this; }
  public java.io.File getFilesDir() { return dir; }
  public SharedPreferences getSharedPreferences(String key, int mode) { return null; }
}
"""
test = r"""
package com.android.cts.kitsunebihome;
import java.io.*;
import java.util.*;
import android.content.Context;
public final class PlayerTest {
  static int checks;
  static void ok(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
  public static void main(String[] args) throws Exception {
    String text = "#EXTM3U url-tvg=\"https://example.test/guide.xml\"\n"
      + "#EXTINF:-1 tvg-id=\"bbc\" tvg-chno=\"101\" tvg-logo=\"https://example.test/bbc.png\",BBC\n"
      + "#EXTVLCOPT:http-user-agent=Mozilla/5.0 (TV)\n"
      + "#EXTVLCOPT:http-referrer=https://example.test/watch\n"
      + "http://example.test/live.m3u8|User-Agent=Override%20TV&Referer=https%3A%2F%2Fexample.test%2Fplayer\n"
      + "#EXTINF:-1 tvg-id=\"two\",Two\nhttps://example.test/two.m3u8\n";
    List<String> epgs = new ArrayList<String>();
    List<LiveData.Channel> list = LiveData.parseM3u(new StringReader(text), 1, epgs);
    ok(list.size() == 2); ok(epgs.size() == 1); ok(list.get(0).number.equals("101"));
    ok(list.get(0).userAgent.equals("Mozilla/5.0 (TV)"));
    ok(list.get(0).referrer.equals("https://example.test/watch"));
    ok(list.get(1).number.isEmpty()); ok(list.get(1).userAgent.isEmpty()); ok(list.get(1).referrer.isEmpty());
    PlaybackRequest r = new PlaybackRequest(list.get(0).url, list.get(0).userAgent, list.get(0).referrer);
    ok(r.uri.equals("http://example.test/live.m3u8"));
    ok(r.userAgent.equals("Override TV")); ok(r.referrer.equals("https://example.test/player"));
    r = new PlaybackRequest("https://example.test/a.m3u8", "  UA  ", "https://ref.test/");
    ok(r.userAgent.equals("UA")); ok(r.referrer.equals("https://ref.test/"));
    r = new PlaybackRequest("https://e.test/x|User-Agent=evil%0D%0AInjected%3Ayes&Cookie=secret", "", "");
    ok(r.userAgent.isEmpty()); ok(r.referrer.isEmpty()); ok(r.uri.equals("https://e.test/x"));
    ok(PlaybackRequest.header("bad\u0000header").isEmpty());
    ok(PlaybackRequest.header("x\tbad").isEmpty());
    ok(PlaybackRequest.header(String.join("", Collections.nCopies(4097, "a"))).isEmpty());
    ok(PlaybackRequest.decode("%ZZ").equals("%ZZ"));
    ok(PlaybackRequest.next(2, 1, 3, true) == 0);
    ok(PlaybackRequest.next(0, -1, 3, true) == 2);
    ok(PlaybackRequest.next(0, -1, 3, false) == -1);
    ok(PlaybackRequest.next(2, 1, 3, false) == -1);
    ok(PlaybackRequest.next(0, 1, 0, true) == -1);
    ok(PlaybackRequest.next(0, 1, 1, true) == 0);
    String[] numbers = {"1", "101", "2.1", "004", "0"};
    ok(PlaybackRequest.findNumber(numbers, "101") == 1);
    ok(PlaybackRequest.findNumber(numbers, "0101") == 1);
    ok(PlaybackRequest.findNumber(numbers, "21") == -1);
    ok(PlaybackRequest.findNumber(numbers, "4") == 3);
    ok(PlaybackRequest.findNumber(numbers, "0") == 4);
    ok(PlaybackRequest.findNumber(numbers, "") == -1);
    ok(!PlaybackRequest.portrait(1920, 1080, 1, 1, false));
    ok(PlaybackRequest.portrait(1080, 1920, 1, 1, false));
    ok(PlaybackRequest.portrait(1920, 1080, 1, 1, true));
    ok(!PlaybackRequest.portrait(1080, 1920, 2, 1, false));
    ok(PlaybackRequest.portrait(1440, 1080, 1, 2, false));
    Context c = new Context(new File(args[0]));
    LiveData.channels.addAll(list); LiveData.saveCache(c); LiveData.channels.clear(); LiveData.loadCache(c);
    ok(LiveData.channels.size() == 2);
    LiveData.Channel saved = LiveData.channels.get(0);
    ok(saved.number.equals("1")); /* canonical Satellite position (tvg-chno ignored by design) */ ok(saved.userAgent.equals("Mozilla/5.0 (TV)"));
    ok(saved.referrer.equals("https://example.test/watch")); ok(saved.url.equals(list.get(0).url));
    ok(saved.id.equals(list.get(0).id)); ok(saved.slot == 1);
    // Seven-column pre-update caches remain readable.
    try (PrintWriter w = new PrintWriter(new File(c.getFilesDir(), "live_cache.tsv"), "UTF-8")) {
      w.println("old\t0\tOld TV\t\t\told-id\thttp://example.test/old.m3u8");
    }
    LiveData.channels.clear(); LiveData.loadCache(c);
    ok(LiveData.channels.size() == 1); ok(LiveData.channels.get(0).url.equals("http://example.test/old.m3u8"));
    ok(LiveData.channels.get(0).number.equals("1")); ok(LiveData.channels.get(0).userAgent.isEmpty());

    String rich = "#EXTM3U\n#EXTINF:-1 tvg-id=\"rich\",Rich\n"
      + "#EXTVLCOPT:http-user-agent=EXTVLC UA\n#EXTVLCOPT:http-referrer=https://one.test/\n"
      + "#EXTVLCOPT:network-caching=2500\n#EXTVLCOPT:http-reconnect\n"
      + "#EXTVLCOPT:program=42\n#EXTVLCOPT:sout=#file{dst=/sdcard/unsafe}\n"
      + "#EXTHTTP:{\"User-Agent\":\"JSON UA\",\"Referer\":\"https://two.test/\",\"Cookie\":\"session=secret\",\"Origin\":\"https://origin.test\"}\n"
      + "https://example.test/rich.m3u8|User-Agent=Pipe%20UA\n";
    List<LiveData.Channel> richList = LiveData.parseM3u(new StringReader(rich), 0, new ArrayList<String>());
    LiveData.Channel rc = richList.get(0); r = new PlaybackRequest(rc.url, rc);
    ok(r.userAgent.equals("Pipe UA")); ok(r.referrer.equals("https://two.test/"));
    ok(r.options.get("network-caching").equals("2500")); ok(r.options.get("program").equals("42"));
    ok(r.options.containsKey("http-reconnect")); ok(!r.options.containsKey("sout"));
    ok(r.headers.get("cookie").equals("session=secret"));
    ok(r.warning().contains("header cookie")); ok(r.warning().contains("header origin"));
    ok(r.warning().contains("option sout")); ok(!r.warning().contains("secret"));
    ok(!r.warning().contains("/sdcard/unsafe"));
    LiveData.channels.clear(); LiveData.channels.add(rc); LiveData.saveCache(c); LiveData.channels.clear(); LiveData.loadCache(c);
    r = new PlaybackRequest(LiveData.channels.get(0).url, LiveData.channels.get(0));
    ok(r.userAgent.equals("Pipe UA")); ok(r.referrer.equals("https://two.test/"));
    ok(r.headers.get("cookie").equals("session=secret"));
    ok(r.options.get("program").equals("42")); ok(r.warning().contains("option sout"));
    String kodi = "#EXTM3U\n#EXTINF:-1,Kodi\n"
      + "#KODIPROP:inputstream.adaptive.stream_headers=User-Agent=Kodi%20TV&Referer=https%3A%2F%2Fkodi.test%2F\n"
      + "#KODIPROP:inputstream.adaptive.license_type=com.widevine.alpha\nhttps://example.test/drm.mpd\n"
      + "#EXTINF:-1,Plain\n#EXTHTTP:{bad json\nhttps://example.test/plain.m3u8\n";
    List<LiveData.Channel> kl = LiveData.parseM3u(new StringReader(kodi), 0, new ArrayList<String>());
    r = new PlaybackRequest(kl.get(0).url, kl.get(0)); ok(r.drm.equals("com.widevine.alpha"));
    ok(r.userAgent.equals("Kodi TV")); ok(r.referrer.equals("https://kodi.test/"));
    r = new PlaybackRequest(kl.get(1).url, kl.get(1)); ok(r.drm.isEmpty()); ok(r.headers.isEmpty());
    ok(r.warning().contains("invalid EXTHTTP"));
    LiveData.Channel bad = new LiveData.Channel();
    bad.options.put("network-caching", "-100"); bad.options.put("sout", "#exec");
    bad.options.put("program", "42\r\nattack"); r = new PlaybackRequest("https://example.test", bad);
    ok(r.options.isEmpty()); ok(r.warning().contains("network-caching")); ok(r.warning().contains("program"));

    // Exact CNN, Fox News and MS NOW entries copied from the supplied playlist.
    List<LiveData.Channel> actual = LiveData.parseM3u(new FileReader(args[1]), 0, new ArrayList<String>());
    ok(actual.size() == 3);
    String[] paths = {"cnn", "foxnews", "msnbc"};
    for (int i = 0; i < actual.size(); i++) {
      LiveData.Channel channel = actual.get(i); r = new PlaybackRequest(channel.url, channel);
      ok(r.uri.equals("https://p6.usnlive.com/stream/" + paths[i] + ".m3u8"));
      ok(!r.uri.contains("|")); ok(r.referrer.equals("https://usnewson.com/"));
      ok(r.options.get("http-referrer").equals("https://usnewson.com/"));
      ok(r.warning().isEmpty()); ok(channel.url.contains("|Referer=https%3A//usnewson.com/"));
    }
    r = new PlaybackRequest("https://example.test/stream.m3u8?username=u&password=a%26b%2Bc"
      + "|Referer=https%3A//usnewson.com/&Origin=https%3A//usnewson.com&User-Agent=Mozilla/5.0%20%28TV%29", "", "");
    ok(r.uri.equals("https://example.test/stream.m3u8?username=u&password=a%26b%2Bc"));
    ok(r.options.get("http-referrer").equals("https://usnewson.com/"));
    ok(r.options.get("http-user-agent").equals("Mozilla/5.0 (TV)"));
    ok(r.headers.get("origin").equals("https://usnewson.com"));
    ok(r.warning().contains("header origin")); ok(!r.options.containsKey("http-origin"));
    ok(!r.warning().contains("password"));
    // Encoded delimiters belong to the header value, not the stream URL or another header.
    r = new PlaybackRequest("https://example.test/path|Referer=https%3A%2F%2Fref.test%2F%3Fa%3D1%26b%3D2&User-Agent=TV%2BPlayer", "", "");
    ok(r.referrer.equals("https://ref.test/?a=1&b=2")); ok(r.userAgent.equals("TV+Player"));
    // EXTVLCOPT-only entries receive the same actual VLC media option names.
    r = new PlaybackRequest(list.get(0).url.split("\\|", 2)[0], list.get(0));
    ok(r.options.get("http-user-agent").equals("Mozilla/5.0 (TV)"));
    ok(r.options.get("http-referrer").equals("https://example.test/watch"));

    System.out.println(checks + " player/M3U regression checks passed");
  }
}
"""
with tempfile.TemporaryDirectory() as temp:
    base = Path(temp)
    files = {"android/content/Context.java": context,
             "com/android/cts/kitsunebihome/PlayerTest.java": test}
    files["com/android/cts/kitsunebihome/ClockFormat.java"]='package com.android.cts.kitsunebihome; final class ClockFormat {static java.text.SimpleDateFormat timeFormatter(android.content.Context c){return new java.text.SimpleDateFormat("h:mm a",java.util.Locale.US);}}'
    for name, content in files.items():
        p = base / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content)
    for name in ("PlaybackRequest.java", "LiveData.java"):
        shutil.copy(repo / "src/com/android/cts/kitsunebihome" / name,
                    base / "com/android/cts/kitsunebihome" / name)
    # LiveData sorts via ChannelOrder (assets/OSD); this test needs no ordering: pass-through double that fails like missing assets.
    (base / "com/android/cts/kitsunebihome/ChannelOrder.java").write_text("package com.android.cts.kitsunebihome;\nimport java.util.*;\nfinal class ChannelOrder { static ChannelOrder bundled(android.content.Context c){throw new IllegalStateException(\"no assets\");} List<LiveData.Channel> sorted(List<LiveData.Channel> l,int m){return l;} }\n")
    out = base / "classes"
    out.mkdir()
    subprocess.run(["javac", "--release", "8", "-cp", "/usr/share/java/com.android.json.jar:" + str(sdk), "-d", str(out)]
                   + [str(p) for p in base.rglob("*.java")], check=True)
    subprocess.run(["java", "-cp", str(out) + ":/usr/share/java/com.android.json.jar:" + str(sdk),
                    "com.android.cts.kitsunebihome.PlayerTest", str(base), str(repo / "tests/pipe_headers.m3u")], check=True)
