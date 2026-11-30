#!/usr/bin/env python3
"""Pure JVM regression checks for per-tune buffering policy, no Android device."""
from pathlib import Path
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[1]
test = r"""
package com.android.cts.kitsunebihome;
public final class LiveBufferTest {
  static int checks;
  static void ok(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
  static boolean stall(LiveBufferPolicy p,long now) { p.buffering(100,now); return p.buffering(0,now+1); }
  public static void main(String[] args) {
    ok(LiveBufferPolicy.DEFAULT == 3000);
    for(int n : LiveBufferPolicy.CHOICES) ok(new LiveBufferPolicy(n).cacheMs == n);
    ok(new LiveBufferPolicy(-1).cacheMs == 3000);
    LiveBufferPolicy p = new LiveBufferPolicy(3000);
    // Startup percentages, even hundreds of them, are not rebuffer episodes.
    for (int i=0;i<500;i++) ok(!p.buffering(i%100,i));
    ok(p.stalls == 0);
    ok(!stall(p,1000));
    for (int i=0;i<100;i++) ok(!p.buffering(i%100,1002+i));
    ok(p.stalls == 1);
    ok(!stall(p,2000));
    ok(stall(p,3000));
    ok(p.cacheMs == 5000 && p.bumped);
    p.restarting();
    ok(p.bumped && p.cacheMs == 5000 && !p.settled);
    for (int i=0;i<10;i++) ok(!stall(p,4000+i*1000));
    ok(p.cacheMs == 5000);
    // A new tune gets one new allowance, but never grows past 10000.
    p = new LiveBufferPolicy(5000);
    ok(!stall(p,0)); ok(!stall(p,1000)); ok(stall(p,2000));
    ok(p.cacheMs == 10000);
    p = new LiveBufferPolicy(10000);
    ok(!stall(p,0)); ok(!stall(p,1000)); ok(!stall(p,2000));
    ok(p.cacheMs == 10000 && !p.bumped);
    p = new LiveBufferPolicy(1000);
    ok(!stall(p,0)); ok(!stall(p,1000)); ok(stall(p,2000));
    ok(p.cacheMs == 3000);
    // Widely spaced stalls do not accumulate across the 90-second window.
    p = new LiveBufferPolicy(3000);
    ok(!stall(p,1000)); ok(!stall(p,2000)); ok(!stall(p,92000));
    ok(p.stalls == 1 && !p.bumped);
    ok(!stall(p,93000)); ok(stall(p,94000));
    // A restart resets startup/stall tracking, but preserves a prior auto-bump.
    p.restarting();
    ok(!p.buffering(0,100000));
    ok(p.stalls == 0 && p.bumped && p.cacheMs == 5000);
    System.out.println(checks + " live-buffer regression checks passed");
  }
}
"""
with tempfile.TemporaryDirectory() as d:
    tmp = Path(d)
    source = repo / "src/com/android/cts/kitsunebihome/LiveBufferPolicy.java"
    java = tmp / "LiveBufferTest.java"
    java.write_text(test)
    subprocess.run(["javac", "--release", "8", "-d", d, str(source), str(java)], check=True)
    subprocess.run(["java", "-cp", d, "com.android.cts.kitsunebihome.LiveBufferTest"], check=True)
