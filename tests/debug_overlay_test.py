#!/usr/bin/env python3
"""Execute the preference/status policy; check all diagnostic entry points."""
from pathlib import Path
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[1]
src = repo / "src/com/android/cts/kitsunebihome"
files = {
"android/content/Context.java": """
package android.content;
public class Context {
  public final Pref prefs = new Pref();
  public Pref getSharedPreferences(String key, int mode) {
    if (!key.equals("k")) throw new AssertionError(key);
    return prefs;
  }
  public static class Pref {
    public Boolean stored;
    public boolean getBoolean(String key, boolean fallback) {
      if (!key.equals("debugOverlay")) throw new AssertionError(key);
      return stored == null ? fallback : stored;
    }
  }
}
""",
"com/android/cts/kitsunebihome/DebugOverlayTest.java": """
package com.android.cts.kitsunebihome;
public class DebugOverlayTest {
 static int checks;
 static void ok(boolean b){ checks++; if(!b)throw new AssertionError("check "+checks); }
 public static void main(String[] args) {
   android.content.Context c=new android.content.Context();
   ok(!DebugOverlay.enabled(c));
   c.prefs.stored=true;ok(DebugOverlay.enabled(c));
   c.prefs.stored=false;ok(!DebugOverlay.enabled(c));
   String nativeError="Error: server failed\u005cnVLC error and URL";
   ok(DebugOverlay.status(true,true,nativeError,"").equals(nativeError + " Press Play to retry."));
   ok(DebugOverlay.status(false,true,nativeError,"").equals("Unable to play. Press Play to retry."));
   ok(!DebugOverlay.status(false,true,nativeError,"").contains("\u005cn"));
   ok(DebugOverlay.status(false,false,"Playing (software decoder)","").isEmpty());
   ok(DebugOverlay.status(false,false,"Buffering 43% (5000 ms buffer) (software decoder)","").equals("Buffering 43%"));
   ok(DebugOverlay.status(false,false,"Buffering","").equals("Buffering..."));
   ok(DebugOverlay.status(false,false,"Tuning... (software decoder)","").equals("Tuning..."));
   ok(DebugOverlay.status(false,false,"Retrying decoder","").equals("Retrying..."));
   ok(DebugOverlay.status(false,false,"Paused","").equals("Paused"));
   ok(DebugOverlay.status(false,false,"No channel 9","").equals("No channel 9"));
   ok(DebugOverlay.status(false,false,"Playing","101").equals("Channel 101..."));
   System.out.println(checks+" debug preference/status checks passed");
 }
}
"""
}
# Java Unicode escapes run before tokenization, so use ordinary escaped newlines.
files = {n:s.replace("\\u005cn", "\\n") for n,s in files.items()}
with tempfile.TemporaryDirectory() as d:
    paths=[]
    for name, text in files.items():
        f=Path(d)/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);paths.append(str(f))
    subprocess.run(["javac","--release","8","-d",d,*paths,str(src/"DebugOverlay.java")],check=True)
    subprocess.run(["java","-cp",d,"com.android.cts.kitsunebihome.DebugOverlayTest"],check=True)
player=(src/"PlayerActivity.java").read_text()
details=player.split("  void updateDiagnostics()",1)[1].split("  void showDiagnostics()",1)[0]
assert 'if (!DebugOverlay.enabled(this))' in details
assert details.index('banner.details.setVisibility(View.GONE)') < details.index('banner.details.setVisibility(View.VISIBLE)')
dialog=player.split("  void showDiagnostics()",1)[1].split("  void showInfo()",1)[0]
assert dialog.index("if (!DebugOverlay.enabled(this))") < dialog.index("new OsdDialog.Builder")
assert 'AlertDialog' not in dialog
assert '"Debug overlay", "debugOverlay"' in (src/"LauncherControls.java").read_text()
assert "DebugOverlay.enabled(a) || channels.isEmpty()" in (src/"LiveGuide.java").read_text()
assert 'banner.status.setMaxLines(debug || playbackStatus.indexOf(10) >= 0 ? 3 : 1)' in player
print("General Settings wiring, overlay/dialog gates and one-line blocking error verified")
