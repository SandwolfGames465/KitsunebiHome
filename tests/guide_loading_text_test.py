#!/usr/bin/env python3
"""Execute the receiver loading text policy; raw loader stages stay debug-only."""
from pathlib import Path
import os
import re
import subprocess
import tempfile

repo = Path(os.environ.get("GUIDE_HARNESS_REPO", str(Path(__file__).resolve().parents[1])))
src = repo / "src/com/android/cts/kitsunebihome"
context = """package android.content;
public class Context {
 public final Pref prefs=new Pref();
 public Pref getSharedPreferences(String k,int m){return prefs;}
 public static class Pref {
  public Boolean debugOverlay;
  public boolean getBoolean(String k,boolean d){return k.equals("debugOverlay")&&debugOverlay!=null?debugOverlay.booleanValue():d;}
 }
}"""
test = """package com.android.cts.kitsunebihome;
import java.util.Locale;
public class LoadingTextTest {
 static int n;
 static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 public static void main(String[] args){
  android.content.Context context=new android.content.Context();
  ok(!DebugOverlay.enabled(context));
  context.prefs.debugOverlay=Boolean.TRUE;ok(DebugOverlay.enabled(context));
  context.prefs.debugOverlay=Boolean.FALSE;ok(!DebugOverlay.enabled(context));
  String[] inputs={"Loading guide...","Playlist 1/3","Playlist 3/3 (not configured)",
   "XMLTV slot 1/3 (1/2)","XMLTV slot 3/3 73%","XMLTV guide 1/3","Matching guide programs...",
   "Saving guide...","Sorting channels...","M3U playlist unknown stage",null,""};
  for(String stage:inputs){
   context.prefs.debugOverlay=Boolean.FALSE;
   String plain=DebugOverlay.guideLoading(DebugOverlay.enabled(context),stage);
   String lower=plain.toLowerCase(Locale.US);
   for(String bad:new String[]{"xmltv","m3u","playlist","slot","1/3","3/3","%"})ok(!lower.contains(bad));
   ok(!plain.contains("\\n"));
   context.prefs.debugOverlay=Boolean.TRUE;
   String debug=DebugOverlay.guideLoading(DebugOverlay.enabled(context),stage);
   ok(stage==null||stage.isEmpty()?debug.equals(plain):debug.equals(plain+"\\n"+stage));
  }
  ok(DebugOverlay.guideLoading(false,"XMLTV slot 1/3").equals("Downloading Program Guide..."));
  ok(DebugOverlay.guideLoading(false,"Playlist 2/3").equals("Receiving channel lineup..."));
  ok(DebugOverlay.guideLoading(false,"Matching guide programs...").equals("Updating Program Guide..."));
  ok(DebugOverlay.guideLoading(false,"Saving guide...").equals("Storing Program Guide..."));
  ok(DebugOverlay.guideLoading(false,"Sorting channels...").equals("Organizing channel lineup..."));
  System.out.println(n+" receiver loading text checks passed");
 }
}"""
with tempfile.TemporaryDirectory() as d:
    p = Path(d)
    c = p / "Context.java"; c.write_text(context)
    t = p / "LoadingTextTest.java"; t.write_text(test)
    subprocess.check_call(["javac", "--release", "8", "-d", d, str(c), str(t), str(src / "DebugOverlay.java")])
    subprocess.check_call(["java", "-cp", d, "com.android.cts.kitsunebihome.LoadingTextTest"])
guide = (src / "LiveGuide.java").read_text()
def arguments_at(text, opening):
    """Return a balanced Java call's arguments and the offset following its close."""
    assert text[opening] == "("
    depth = 1
    quote = None
    escaped = False
    for pos in range(opening + 1, len(text)):
        char = text[pos]
        if quote:
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == quote:
                quote = None
        elif char in ("'", '\"'):
            quote = char
        elif char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
            if depth == 0:
                return text[opening + 1:pos], pos + 1
    raise AssertionError("Unclosed loading text call")


def assert_loading_gates(text):
    stages = set()
    updates = list(re.finditer(r"\bloading\s*\.\s*setText\s*\(", text))
    assert updates, "No guide loading text updates found"
    for update in updates:
        arguments, _ = arguments_at(text, update.end() - 1)
        gate = re.match(r"\s*DebugOverlay\s*\.\s*guideLoading\s*\(", arguments)
        assert gate, "Raw loading text bypasses the debug gate: " + arguments
        gated, end = arguments_at(arguments, gate.end() - 1)
        assert not arguments[end:].strip(), "Text appended outside the debug gate: " + arguments
        # Split once: enabled(a) has no comma, while the stage expression may.
        flag, separator, stage = gated.partition(",")
        assert separator and re.sub(r"\s+", "", flag) == "DebugOverlay.enabled(a)", arguments
        stages.add(stage.strip())
    # Semantic roles, not a brittle exact call count. Extra progress updates are
    # allowed only if they pass the same real persisted-debug opt-in gate.
    for role in ("LiveData.loadingStage", "stage", '\"Sorting channels...\"'):
        assert role in stages, "Missing initial, progress, or sorting loading role: " + role
    return len(updates)


loading_count = assert_loading_gates(guide)
assert "No channels available. Check Live TV Settings." in guide
assert "Using playlist order." not in guide
print("Initial, progress, and sorting placeholders all gate raw stages behind debug overlay (%d updates)" % loading_count)
