#!/usr/bin/env python3
"""Source-format formatter and badge-only popup integration regressions."""
import subprocess
import tempfile
from pathlib import Path

repo = Path(__file__).resolve().parents[1]
source = repo / "src/com/android/cts/kitsunebihome"
test = r"""
package com.android.cts.kitsunebihome;
public final class StreamFormatTest {
  static int checks;
  static void ok(boolean v) { checks++; if (!v) throw new AssertionError("check " + checks); }
  public static void main(String[] args) {
    StreamFormat f = new StreamFormat();
    ok(f.video().equals("[...]"));
    ok(!f.resolution(0,0));
    ok(!f.resolution(640,480)); // Initial tune is not a mid-play change.
    ok(f.video().equals("[SD]"));
    ok(!f.resolution(640,480)); // Repeated Vout/ES events cannot keep the popup alive.
    ok(f.resolution(1280,720));
    ok(f.video().equals("[HQ]")); // 720 belongs to HQ, not HDTV.
    ok(f.resolution(1920,1080)); // Any real size change can trigger the badge.
    ok(f.video().equals("[HDTV]"));
    ok(!f.resolution(0,1080));
    ok(f.width == 1920 && f.height == 1080);
    ok(f.resolution(1280,719)); ok(f.video().equals("[HQ]"));
    ok(f.resolution(1024,599)); ok(f.video().equals("[SD]"));
    ok(f.resolution(1024,600)); ok(f.video().equals("[HQ]"));
    ok(f.resolution(1280,799)); ok(f.video().equals("[HQ]"));
    ok(f.resolution(1280,800)); ok(f.video().equals("[HDTV]"));
    ok(StreamFormat.audio("mp4a",2).equals("AAC Stereo"));
    int aac = 'm' | ('p' << 8) | ('4' << 16) | ('a' << 24);
    int ac3 = 'a' | ('5' << 8) | ('2' << 16) | (' ' << 24);
    ok(StreamFormat.audio(aac,"MPEG AAC Audio",2).equals("AAC Stereo"));
    ok(StreamFormat.audio(ac3,"A/52",6).equals("AC3 5.1"));
    ok(StreamFormat.audio(0,"mp4a",2).equals("AAC Stereo"));
    ok(StreamFormat.audio(" a52 ",6).equals("AC3 5.1"));
    ok(StreamFormat.audio("ac-3",6).equals("AC3 5.1"));
    ok(StreamFormat.audio("ec-3",8).equals("DD+ 7.1"));
    ok(StreamFormat.audio("OpUs",1).equals("Opus Mono"));
    ok(StreamFormat.audio("mpga",2).equals("MP2 Stereo"));
    ok(StreamFormat.audio(null,0).isEmpty());
    ok(StreamFormat.audio("mp3",2).equals("MP3 Stereo"));
    ok(StreamFormat.audio("eac3",6).equals("DD+ 5.1"));
    ok(StreamFormat.audio("undf",2).isEmpty());
    ok(StreamFormat.audio("flac",12).equals("FLAC 12 ch"));
    ok(!new StreamFormat().resolution(1920,1080)); // Channel/retry reset.
    System.out.println(checks + " stream-format JVM checks passed");
  }
}
"""
with tempfile.TemporaryDirectory() as d:
    java = Path(d) / "StreamFormatTest.java"
    java.write_text(test)
    subprocess.run(["javac", "--release", "8", "-d", d, str(source/"StreamFormat.java"), str(java)], check=True)
    subprocess.run(["java","-cp",d,"com.android.cts.kitsunebihome.StreamFormatTest"], check=True)

player = (source/"PlayerActivity.java").read_text()
banner = (source/"PlayerBanner.java").read_text()
popup = player.split("  void recordResolution(",1)[1].split("  void setAspect(",1)[0]
assert "showInfo()" not in popup
assert "formatPopupUntil = SystemClock.uptimeMillis() + 2000" in popup
assert "h.postDelayed(hideFormat, 2000)" in popup
assert "banner.view.getVisibility() != View.VISIBLE" in popup
assert "getAudioTrack()" in popup and "track.id == selected" in popup
assert "finally { if (media != null) media.release(); }" in popup
assert banner.index("station.addView(name)") < banner.index("station.addView(clock)")
assert "clock.setTextColor(0xffc4c4c4)" in banner
assert "row.addView(clock" not in banner
assert "row.addView(format" in banner
assert "root.addView(floatingFormat" in banner
print("Badge placement, selected audio, popup-only path and two-second timeout checks passed")
