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
 public static final String AUDIO_SERVICE="audio";
 public Object manager=new android.media.AudioManager();
 public Object getSystemService(String s){return manager;}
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
    shutil.copy(src / "AudioLimiter.java", p / "AudioLimiter.java")
    (p / "Build.java").write_text("""package android.os;
public class Build { public static class VERSION {public static int SDK_INT=21;} }""")
    (p / "AudioManager.java").write_text("""package android.media;
public class AudioManager {
 public static int id=42,calls=0;public static boolean fail=false;
 public int generateAudioSessionId(){calls++;if(fail)throw new SecurityException();return id;}
}""")
    (p / "DynamicsProcessing.java").write_text("""package android.media.audiofx;
public class DynamicsProcessing {
 public static final int VARIANT_FAVOR_TIME_RESOLUTION=1;
 public static int mode=0,created=0,released=0,session=0;
 Config config;
 public DynamicsProcessing(int priority,int id,Config cfg) {
  created++;session=id;
  if(id<=0)throw new AssertionError("session zero");
  if(mode==1)throw new UnsupportedOperationException();
  if(mode==2)throw new NoClassDefFoundError();
  config=cfg;
 }
 public boolean hasControl(){return mode!=3;}
 public int setEnabled(boolean on){return mode==4?-1:0;}
 public boolean getEnabled(){return mode!=5;}
 public int getChannelCount(){return mode==6?0:6;}
 public Config getConfig(){return config;}
 public Limiter getLimiterByChannelIndex(int i) {
  if(mode==7)return new Limiter(true,true,0,.1f,60f,4,0,1);
  return config.limiter;
 }
 public void release(){released++;}
 public static class Limiter {
  boolean use,enabled;float attack,release,ratio,threshold,gain;int group;
  public Limiter(boolean u,boolean e,int g,float a,float r,float ratio,float t,float p) {
   use=u;enabled=e;group=g;attack=a;release=r;this.ratio=ratio;threshold=t;gain=p;
   if(!u||!e||g!=0||a!=.1f||r!=60f)throw new AssertionError("bad limiter");
  }
  public boolean isInUse(){return use;}public boolean isEnabled(){return enabled;}
  public float getThreshold(){return threshold;}public float getRatio(){return ratio;}
  public float getPostGain(){return gain;}
 }
 public static class Config {
  Limiter limiter;
  public boolean isLimiterInUse(){return true;}
  public static class Builder {
   Config cfg=new Config();
   public Builder(int v,int channels,boolean pre,int pn,boolean mbc,int mn,boolean post,int on,boolean lim) {
    if(v!=1||channels!=2||pre||pn!=0||mbc||mn!=0||post||on!=0||!lim)
     throw new AssertionError("not limiter only");
   }
   public Builder setInputGainAllChannelsTo(float g){if(g!=0)throw new AssertionError();return this;}
   public Builder setLimiterAllChannelsTo(Limiter l){cfg.limiter=l;return this;}
   public Config build(){return cfg;}
  }
 }
}""")
    (p / "AudioNormalizationTest.java").write_text("""package com.android.cts.kitsunebihome;
import android.content.Context;import java.util.*;
class AudioNormalizationTest {
 static int checks;static void ok(boolean b){checks++;if(!b)throw new AssertionError(checks);}
 public static void main(String[]args){
  Context c=new Context();List<String> opts=new ArrayList<String>();
  opts.add("--network-caching=3000");AudioNormalization.addOptions(c,opts);
  ok(opts.size()==9);ok(opts.get(0).equals("--network-caching=3000"));
  String[] expected={"--audio-filter=compressor","--compressor-makeup-gain=6",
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
  android.os.Build.VERSION.SDK_INT=21;
  AudioNormalization.Session legacy=AudioNormalization.create(c);
  ok(legacy.enabled&&!legacy.limited&&legacy.sessionId==0);
  List<String> legacyOpts=new ArrayList<String>();legacy.addOptions(legacyOpts);
  ok(legacyOpts.contains("--compressor-makeup-gain=6"));
  ok(android.media.AudioManager.calls==0);
  android.os.Build.VERSION.SDK_INT=28;
  c.prefs.values.put(AudioNormalization.KEY,false);
  AudioNormalization.Session disabled=AudioNormalization.create(c);
  List<String> disabledOpts=new ArrayList<String>();disabled.addOptions(disabledOpts);
  ok(!disabled.enabled&&!disabled.limited&&disabledOpts.isEmpty());
  ok(android.media.AudioManager.calls==0);
  c.prefs.values.put(AudioNormalization.KEY,true);
  AudioNormalization.Session limited=AudioNormalization.create(c);
  ok(limited.enabled&&limited.limited&&limited.sessionId==42);
  ok(android.media.audiofx.DynamicsProcessing.session==42);
  List<String> limitedOpts=new ArrayList<String>();limited.addOptions(limitedOpts);
  ok(limitedOpts.contains("--audiotrack-session-id=42"));
  ok(limitedOpts.contains("--aout=audiotrack"));
  ok(!limitedOpts.contains("--compressor-makeup-gain=12"));
  ok(limitedOpts.contains("--compressor-makeup-gain=6"));
  ok(limited.description.equals("Compressor (6 dB makeup) + platform limiter configured (best effort)"));
  // Reuse must not allocate another effect across retries.
  int created=android.media.audiofx.DynamicsProcessing.created;
  limited.addOptions(new ArrayList<String>());
  ok(android.media.audiofx.DynamicsProcessing.created==created);
  for(int mode=1;mode<=7;mode++) {
   android.media.audiofx.DynamicsProcessing.mode=mode;
   AudioNormalization.Session fallback=AudioNormalization.create(c);
   ok(fallback.enabled&&!fallback.limited&&fallback.sessionId==0);
   List<String> fallbackOpts=new ArrayList<String>();fallback.addOptions(fallbackOpts);
   ok(fallbackOpts.contains("--compressor-makeup-gain=6"));
   for(String o:fallbackOpts)ok(!o.startsWith("--aout=")&&!o.startsWith("--audiotrack-session-id="));
  }
  ok(android.media.audiofx.DynamicsProcessing.released==5);
  android.media.audiofx.DynamicsProcessing.mode=0;
  for(int id:new int[]{0,-1}) {
   android.media.AudioManager.id=id;
   int n=android.media.audiofx.DynamicsProcessing.created;
   ok(!AudioNormalization.create(c).limited);
   ok(android.media.audiofx.DynamicsProcessing.created==n);
  }
  android.media.AudioManager.id=42;android.media.AudioManager.fail=true;
  ok(!AudioNormalization.create(c).limited);android.media.AudioManager.fail=false;
  c.manager=null;ok(!AudioNormalization.create(c).limited);
  System.out.println(checks+" actual helper JVM preference/session/effect fallback checks passed");
 }
}""")
    (p / "LowApiTest.java").write_text("""package com.android.cts.kitsunebihome;
public class LowApiTest {
 public static void main(String[] args) {
  android.os.Build.VERSION.SDK_INT=21;
  AudioNormalization.Session s=AudioNormalization.create(new android.content.Context());
  if(s.limited||!s.enabled||s.sessionId!=0)throw new AssertionError();
  System.out.println("API21 loads and runs with DynamicsProcessing classes absent");
 }
}""")
    subprocess.run(["javac", "--release", "8", "-d", d, *map(str, p.glob("*.java"))], check=True)
    subprocess.run(["java", "-cp", d, "com.android.cts.kitsunebihome.AudioNormalizationTest"], check=True)
    for compiled in (p / "android/media/audiofx").glob("*.class"):
        compiled.unlink()
    subprocess.run(["java", "-cp", d, "com.android.cts.kitsunebihome.LowApiTest"], check=True)
    outer=(p / "com/android/cts/kitsunebihome/AudioLimiter.class").read_bytes()
    assert b"android/media/audiofx/DynamicsProcessing" not in outer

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
threshold, ratio, makeup = -20.0, 4.0, 6.0
def transfer(db):
    return (db if db < threshold else threshold + (db - threshold) / ratio) + makeup
assert transfer(-40) == -34  # quiet signals gain 6 dB
assert transfer(0) == -9    # steady transfer, not a transient ceiling
assert transfer(-3) < -3   # settled loud reference reduced, not boosted
assert transfer(-40) > -40
print("General-only switch, fail-closed two-ABI/AAR verifier and steady transfer checks passed; no hard limiter claimed")
