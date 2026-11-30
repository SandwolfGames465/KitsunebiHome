from pathlib import Path
import hashlib
import importlib.util
import math
import shutil
import subprocess
import tempfile
import zipfile

repo = Path(__file__).resolve().parents[1]
src = repo / "src/com/android/cts/kitsunebihome"
with tempfile.TemporaryDirectory() as d:
    p = Path(d)
    (p / "Context.java").write_text("""package android.content;
public class Context {
 public SharedPreferences prefs=new SharedPreferences();
 public SharedPreferences getSharedPreferences(String k,int m){
  if(!"k".equals(k)||m!=0)throw new AssertionError("wrong preference file");return prefs;
 }
}""")
    (p / "SharedPreferences.java").write_text("""package android.content;
public class SharedPreferences {
 public java.util.Map<String,Boolean> values=new java.util.HashMap<String,Boolean>();
 public boolean getBoolean(String k,boolean v){return values.containsKey(k)?values.get(k):v;}
}""")
    shutil.copy(src / "AudioNormalization.java", p / "AudioNormalization.java")
    (p / "AudioNormalizationTest.java").write_text("""package com.android.cts.kitsunebihome;
import android.content.Context;import java.util.*;
class AudioNormalizationTest {
 static int checks;static void ok(boolean b){checks++;if(!b)throw new AssertionError(checks);}
 public static void main(String[]args){
  Context c=new Context();List<String> opts=new ArrayList<String>();
  opts.add("--network-caching=3000");AudioNormalization.addOptions(c,opts);
  ok(opts.size()==9);ok(opts.get(0).equals("--network-caching=3000"));
  String[] expected={"--audio-filter=compressor","--compressor-makeup-gain=12",
   "--compressor-ratio=4","--compressor-threshold=-20","--compressor-attack=1.5",
   "--compressor-release=100","--compressor-rms-peak=1","--compressor-knee=1"};
  for(String e:expected)ok(opts.contains(e));
  c.prefs.values.put(AudioNormalization.KEY,false);
  List<String> off=new ArrayList<String>();off.add("sentinel");AudioNormalization.addOptions(c,off);
  ok(off.equals(Arrays.asList("sentinel")));ok(opts.size()==9);
  c.prefs.values.put(AudioNormalization.KEY,true);
  List<String> on=new ArrayList<String>();AudioNormalization.addOptions(c,on);
  ok(on.equals(Arrays.asList(expected)));
  ok(new HashSet<String>(on).size()==on.size());
  ok(AudioNormalization.KEY.equals("audioNormalization"));
  System.out.println(checks+" actual helper JVM preference/options checks passed");
 }
}""")
    subprocess.run(["javac", "--release", "8", "-d", d, *map(str, p.glob("*.java"))], check=True)
    subprocess.run(["java", "-cp", d, "com.android.cts.kitsunebihome.AudioNormalizationTest"], check=True)

controls = (src / "LauncherControls.java").read_text()
assert controls.count('toggle(a, body, "Volume normalization", AudioNormalization.KEY') == 1
assert "AudioNormalization.KEY.equals(key)" in controls
assert controls.index('"Volume normalization"') > controls.index("} else {", controls.index("if (!launcherMode)"))
spec = importlib.util.spec_from_file_location("verify_audio", repo / "tools/verify-audio-normalization.py")
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)
verify.verify(repo)

# Exercise fail-closed behavior, with a structurally correct two-ABI AAR.
with tempfile.TemporaryDirectory() as d:
    root = Path(d)
    blobs = {}
    originals = verify.VERIFIED
    fake = {}
    for abi, (machine, digest) in originals.items():
        blob = bytearray(64)
        blob[:6] = b"\x7fELF\x02\x01" if machine == 183 else b"\x7fELF\x01\x01"
        blob[18:20] = machine.to_bytes(2, "little")
        blobs[abi] = bytes(blob)
        target = root / "libs/jni" / abi / "libvlc.so"
        target.parent.mkdir(parents=True)
        target.write_bytes(blob)
        fake[abi] = (machine, hashlib.sha256(blob).hexdigest())
    with zipfile.ZipFile(root / "libs/vlc.aar", "w") as z:
        for abi, blob in blobs.items():
            z.writestr("jni/" + abi + "/libvlc.so", blob)
    verify.VERIFIED = fake
    try:
        verify.verify(root)
        for abi in fake:
            target = root / "libs/jni" / abi / "libvlc.so"
            target.unlink()
            try:
                verify.verify(root)
                raise AssertionError("missing ABI accepted")
            except FileNotFoundError:
                pass
            target.write_bytes(blobs[abi] + b"changed")
            try:
                verify.verify(root)
                raise AssertionError("unverified replacement accepted")
            except ValueError:
                pass
            # Even an audited replacement must agree with its AAR member.
            fake[abi] = (fake[abi][0], hashlib.sha256(target.read_bytes()).hexdigest())
            try:
                verify.verify(root)
                raise AssertionError("AAR mismatch accepted")
            except ValueError:
                pass
            fake[abi] = (fake[abi][0], hashlib.sha256(blobs[abi]).hexdigest())
            target.write_bytes(blobs[abi])
    finally:
        verify.VERIFIED = originals

# Steady-state transfer only, deliberately NOT a transient peak guarantee.
threshold, ratio, makeup = -20.0, 4.0, 12.0
def transfer(db):
    return (db if db < threshold else threshold + (db - threshold) / ratio) + makeup
assert transfer(-40) == -28  # quiet signals gain 12 dB
assert transfer(0) == -3    # settled loud signals retain 3 dB headroom
assert transfer(-3) < -3   # settled loud reference reduced, not boosted
assert transfer(-40) > -40
print("General-only switch, fail-closed two-ABI/AAR verifier and steady transfer checks passed; no hard limiter claimed")
