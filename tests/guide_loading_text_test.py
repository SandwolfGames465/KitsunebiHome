#!/usr/bin/env python3
"""Execute the receiver loading text policy; raw loader stages stay debug-only."""
from pathlib import Path
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[1]
src = repo / "src/com/android/cts/kitsunebihome"
context = """package android.content;
public class Context {
 public Pref getSharedPreferences(String k,int m){return new Pref();}
 public static class Pref { public boolean getBoolean(String k,boolean d){return d;} }
}"""
test = """package com.android.cts.kitsunebihome;
import java.util.Locale;
public class LoadingTextTest {
 static int n;
 static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 public static void main(String[] args){
  String[] inputs={"Loading guide...","Playlist 1/3","Playlist 3/3 (not configured)",
   "XMLTV slot 1/3 (1/2)","XMLTV guide 1/3","Matching guide programs...",
   "Saving guide...","Sorting channels...","M3U playlist unknown stage",null,""};
  for(String stage:inputs){
   String plain=DebugOverlay.guideLoading(false,stage);
   String lower=plain.toLowerCase(Locale.US);
   for(String bad:new String[]{"xmltv","m3u","playlist","slot","1/3","3/3","%"})ok(!lower.contains(bad));
   ok(!plain.contains("\\n"));
   String debug=DebugOverlay.guideLoading(true,stage);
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
loading_updates = [line.strip() for line in guide.splitlines() if "loading.setText(" in line]
assert len(loading_updates) == 3, loading_updates
assert all("DebugOverlay.guideLoading(DebugOverlay.enabled(a)," in line for line in loading_updates)
assert "No channels available. Check Live TV Settings." in guide
assert "Using playlist order." not in guide
print("Initial, progress, and sorting placeholders all gate raw stages behind debug overlay")
