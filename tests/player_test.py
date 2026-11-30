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
    ok(saved.number.equals("101")); ok(saved.userAgent.equals("Mozilla/5.0 (TV)"));
    ok(saved.referrer.equals("https://example.test/watch")); ok(saved.url.equals(list.get(0).url));
    ok(saved.id.equals(list.get(0).id)); ok(saved.slot == 1);
    // Seven-column pre-update caches remain readable.
    try (PrintWriter w = new PrintWriter(new File(c.getFilesDir(), "live_cache.tsv"), "UTF-8")) {
      w.println("old\t0\tOld TV\t\t\told-id\thttp://example.test/old.m3u8");
    }
    LiveData.channels.clear(); LiveData.loadCache(c);
    ok(LiveData.channels.size() == 1); ok(LiveData.channels.get(0).url.equals("http://example.test/old.m3u8"));
    ok(LiveData.channels.get(0).number.isEmpty()); ok(LiveData.channels.get(0).userAgent.isEmpty());
    System.out.println(checks + " player/M3U regression checks passed");
  }
}
"""
with tempfile.TemporaryDirectory() as temp:
    base = Path(temp)
    files = {"android/content/Context.java": context,
             "com/android/cts/kitsunebihome/PlayerTest.java": test}
    for name, content in files.items():
        p = base / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content)
    for name in ("PlaybackRequest.java", "LiveData.java"):
        shutil.copy(repo / "src/com/android/cts/kitsunebihome" / name,
                    base / "com/android/cts/kitsunebihome" / name)
    out = base / "classes"
    out.mkdir()
    subprocess.run(["javac", "--release", "8", "-cp", str(sdk), "-d", str(out)]
                   + [str(p) for p in base.rglob("*.java")], check=True)
    subprocess.run(["java", "-cp", str(out) + ":" + str(sdk),
                    "com.android.cts.kitsunebihome.PlayerTest", str(base)], check=True)
