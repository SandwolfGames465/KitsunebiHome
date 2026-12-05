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
    ok(f.video().isEmpty());
    int[] heights={0,1,419,420,599,600,799,800,1080,2160};
    String[] labels={"","[LQ]","[LQ]","[SD]","[SD]","[HQ]","[HQ]","[HDTV]","[HDTV]","[HDTV]"};
    for(int i=0;i<heights.length;i++){
      StreamFormat boundary=new StreamFormat(); boundary.resolution(640,heights[i]); ok(boundary.video().equals(labels[i]));
    }
    StreamFormat low=new StreamFormat();ok(!low.resolution(640,419));ok(low.resolution(640,420));
    ok(low.resolution(640,419));ok(!low.resolution(0,0));ok(low.video().isEmpty());

    ok(!f.resolution(0,0));
    ok(!f.resolution(640,480)); // Initial tune is not a mid-play change.
    ok(f.video().equals("[SD]"));
    ok(!f.resolution(640,480)); // Repeated Vout/ES events cannot keep the popup alive.
    ok(f.resolution(1280,720));
    ok(f.video().equals("[HQ]")); // 720 belongs to HQ, not HDTV.
    ok(f.resolution(1920,1080)); // A tier change triggers the badge.
    ok(f.video().equals("[HDTV]"));
    ok(!f.resolution(0,1080));
    ok(f.width == 1920 && f.height == 1080);
    ok(f.resolution(1280,719)); ok(f.video().equals("[HQ]"));
    ok(f.resolution(1024,599)); ok(f.video().equals("[SD]"));
    ok(f.resolution(1024,600)); ok(f.video().equals("[HQ]"));
    ok(!f.resolution(1280,799)); ok(f.video().equals("[HQ]"));
    ok(f.resolution(1280,800)); ok(f.video().equals("[HDTV]"));
    ok(StreamFormat.audio("mp4a",2).equals("AAC Stereo"));
    int aac = 'm' | ('p' << 8) | ('4' << 16) | ('a' << 24);
    int ac3 = 'a' | ('5' << 8) | ('2' << 16) | (' ' << 24);
    ok(StreamFormat.audio(aac,"MPEG AAC Audio",2).equals("AAC Stereo"));
    // Exact fresh selected Fox track from the ARM probe, not cached Media tracks.
    ok(StreamFormat.audio(0x53544441,"",2).equals("AAC Stereo"));
    ok(StreamFormat.audio("ADTS",2).equals("AAC Stereo"));
    ok(StreamFormat.audio("adts",6).equals("AAC 5.1"));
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
    for(String pcm:new String[]{"pcm","s16l","s16b","s24l","s32b","u8","f32l","f64l"})
      ok(StreamFormat.audio(pcm,2).equals("PCM Stereo"));
    ok(StreamFormat.audio("vorbis",2).equals("Vorbis Stereo"));
    ok(StreamFormat.audio("flac",12).equals("FLAC 12 ch"));
    ok(!new StreamFormat().resolution(1920,1080)); // Channel/retry reset.
    ok(!f.resolution(1440,1080)); // Same tier, no popup.
    StreamFormat hls = new StreamFormat();
    ok(hls.observeTrack(640,480)); ok(!hls.resolution(640,480));
    hls.layoutTrackBaseline(640,480);
    ok(hls.resolution(1920,1080)); // Layout switches first.
    ok(!hls.observeTrack(640,480)); // Cached metadata cannot undo it.
    ok(hls.video().equals("[HDTV]"));
    ok(hls.observeTrack(1920,1080)); ok(!hls.resolution(1920,1080));
    ok(hls.observeTrack(640,480)); ok(hls.resolution(640,480)); // Poll-only switch back.
    ok(!hls.observeTrack(0,0)); ok(!hls.audioChange(""));
    ok(!hls.audioChange("AAC Stereo")); // Initial metadata doesn't pop up.
    ok(!hls.audioChange("AAC Stereo")); ok(hls.audioChange("AC3 5.1"));
    ok(hls.audioChange("")); ok(hls.audioLabel.isEmpty()); ok(!hls.audioChange("")); ok(!hls.audioChange("AC3 5.1"));
    ok(hls.audioChange("AC3 Stereo")); ok(!hls.audioChange("AC3 Stereo"));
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
snapshot = (source/"PlayerSnapshot.java").read_text()
assert "nativeState.audio" in popup and "FormatMetadata.applyAudio(streamFormat, tracks, selected)" in popup
assert "getAudioTrack()" in snapshot and "FormatMetadata.freshTracks(m)" in snapshot
assert "finally { if (m != null) m.release(); }" in snapshot
assert banner.index("station.addView(name)") < banner.index("station.addView(clock)")
assert "clock.setTextColor(0xffc4c4c4)" in banner
assert "row.addView(clock" not in banner
assert "row.addView(format" in banner
assert "root.addView(floatingFormat" in banner
print("Badge placement, selected audio, popup-only path and two-second timeout checks passed")

poll = player.split("final Runnable formatPoll",1)[1].split("final Runnable watchdog",1)[0]
assert "FORMAT_POLL_MS = 5000" in player
assert "nativeState.playing" in poll and "inspectVideoTrack(); inspectAudioTrack();" in poll
assert "h.postDelayed(this, FORMAT_POLL_MS)" in poll
tick=player.split("final Runnable tick",1)[1].split("static final long FORMAT_POLL_MS",1)[0]
assert "inspectVideoTrack" not in tick and "inspectAudioTrack" not in tick
render=player.split("void updateFormatBadge()",1)[1].split("void inspectAudioTrack()",1)[0]
assert "getMedia" not in render and "getAudioTrack" not in render
callback=player.split("void onNewVideoLayout(",1)[1].split("void recordResolution(",1)[0]
assert "recordResolution(size[0], size[1])" in callback and "postDelayed" not in callback
ident=callback.index("out != mp.getVLCVout()"); zero=callback.index("width <= 0 || height <= 0")
assert ident < zero < callback.index("recordResolution(")  # zero layout is processed after identity/generation checks, clearing the badge
assert "DebugOverlay.enabled(this)" in callback and "DebugOverlay.enabled(this)" in player.split("void inspectVideoTrack()",1)[1].split("@Override",1)[0]
assert "if (mp != null && !pendingTune) inspectAudioTrack();" in player.split("void showInfo()",1)[1][:200]
assert "removeCallbacksAndMessages(null)" in player.split("void onStop()",1)[1]
print("Five-second playing-only metadata poll, immediate layout detection and stop cleanup verified")

# Only decoded Vout calls write resolution; cached metadata remains diagnostic only.
inspect = player.split("  void inspectVideoTrack() {",1)[1].split("  @Override public void onNewVideoLayout",1)[0]
assert "recordResolution(" not in inspect and "streamFormat.resolution(" not in inspect
assert player.count("recordResolution(size[0], size[1]);")==1
assert 'case "[LQ]": return R.drawable.video_flag_lq;' in banner
