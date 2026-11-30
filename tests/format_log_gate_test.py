from pathlib import Path
import subprocess, tempfile
r=Path(__file__).resolve().parents[1]; s=r/'src/com/android/cts/kitsunebihome'
h="""package com.android.cts.kitsunebihome;
class LogGateTest {
 static void ok(boolean b) { if (!b) throw new AssertionError(); }
 public static void main(String[] a) {
  FormatLogGate g = new FormatLogGate();
  ok(g.allow(0,"selected=-1",0));
  for (int i=1;i<100;i++) ok(!g.allow(0,"selected=-1",i));
  ok(g.allow(1,"selected=-1",1)); ok(g.allow(2,"0x0",1));
  ok(!g.allow(1,"selected=256",200));
  ok(g.allow(1,"selected=256",260));
  ok(g.allow(0,"selected=257",300));
  ok(!g.allow(0,"selected=257",5299)); ok(g.allow(0,"selected=257",5300));
  for(int i=1;i<200;i++) ok(g.allow(1,"known",6000L*i));
  ok(g.allow(1,"known",2000000));
  ok(!g.allow(-1,"x",0)); ok(!g.allow(3,"x",0)); ok(!g.allow(0,null,0));
  g.reset(); ok(g.allow(0,"selected=257",0));
  ok(g.allow(0,"selected=257",-1));
  System.out.println("Independent metadata log channels retain late runtime samples");
 }
}
"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/'LogGateTest.java'; p.write_text(h)
 subprocess.run(['javac','--release','8','-d',d,str(s/'FormatLogGate.java'),str(p)],check=True)
 subprocess.run(['java','-cp',d,'com.android.cts.kitsunebihome.LogGateTest'],check=True)
p=(s/'PlayerActivity.java').read_text()
assert 'metaLogs' not in p and 'formatLogs.reset()' in p
assert 'FormatLogGate.AUDIO' in p and 'FormatLogGate.VIDEO' in p and 'FormatLogGate.LAYOUT' in p
assert 'audio.id' in p and 'audio.channels' in p and 'audio.rate' in p
print('Production metadata diagnostics have no startup quota and include all fresh audio ids')
