#!/usr/bin/env python3
"""Pure JVM checks for adaptive live buffering helpers, no Android device."""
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
  public static void main(String[] args) throws Exception {
    // policy
    ok(LiveBufferPolicy.DEFAULT == 3000);
    LiveBufferPolicy p = new LiveBufferPolicy(3000);
    for (int i=0;i<500;i++) ok(!p.buffering(i%100,i));
    ok(p.stalls == 0 && p.cacheMs == 3000);
    p.buffering(100,1000);
    ok(p.buffering(10,5000) && p.cacheMs == 7000);
    ok(!p.buffering(20,5100)); // same episode
    long t = 10000; int n = 0;
    while (p.cacheMs < 30000) { ok(stall(p,t)); t += 5000; n++; }
    ok(p.cacheMs == 30000 && n == 6);
    for (int i=0;i<10;i++) { ok(!stall(p,t)); t += 5000; }
    ok(p.cacheMs == 30000 && p.stalls == 17);
    p.restarting(); ok(!p.buffering(0,t+1)); ok(p.cacheMs == 30000 && p.bumped);
    p = new LiveBufferPolicy(3000, 11000); ok(p.cacheMs == 11000);
    p = new LiveBufferPolicy(10000, 5000); ok(p.cacheMs == 10000 && !p.bumped);
    p = new LiveBufferPolicy(3000, 99999); ok(p.cacheMs == 30000);
    p = new LiveBufferPolicy(7); ok(p.cacheMs == 3000);
    // flapping within 2s counts once
    p = new LiveBufferPolicy(3000); p.buffering(100,0);
    ok(p.buffering(0,10000)); p.buffering(100,10100); ok(!p.buffering(0,10500)); ok(p.stalls == 1);
    // buildup
    float slow = 1f - 1f/60f;
    LiveBufferBuildUp b = new LiveBufferBuildUp(30f,3000,30000);
    ok(Math.abs(b.slow - slow) < 1e-6);
    ok(new LiveBufferBuildUp(0f,3000,30000).slow == 0.98f);
    ok(new LiveBufferBuildUp(Float.NaN,3000,30000).slow == 0.98f);
    long w = 0, m = 0, by = 0;
    float r = b.tick(w,m,1f,by,true); ok(r == b.slow);
    // one full 60s cycle at slow rate, bytes arriving
    for (int i=0;i<60;i++) { w += 1000; m += Math.round(1000*r); by += 100000; r = b.tick(w,m,r,by,true); }
    ok(r == 1f);
    ok(b.estDelayMs >= 900 && b.estDelayMs <= 1100);
    long est = b.estDelayMs;
    // rest 5s at rate 1 gives no credit
    for (int i=0;i<4;i++) { w += 1000; m += 1000; by += 100000; r = b.tick(w,m,1f,by,true); ok(r == 1f); }
    ok(b.estDelayMs == est);
    w += 1000; m += 1000; by += 100000; r = b.tick(w,m,1f,by,true); ok(r == b.slow);
    // pause (gap) forfeits
    w += 10000; r = b.tick(w,m,1f,by,true); ok(r == 1f && b.estDelayMs == 0);
    // not playing resets
    b = new LiveBufferBuildUp(30f,3000,30000); r = b.tick(0,0,1f,0,true);
    r = b.tick(1000,980,r,1000,true); ok(b.estDelayMs > 0);
    ok(b.tick(2000,980,1f,2000,false) == 1f && b.estDelayMs == 0);
    // network stop: no credit, rate 1
    b = new LiveBufferBuildUp(30f,3000,30000); r = b.tick(0,0,1f,100,true);
    r = b.tick(1000,983,r,100,true); ok(r == 1f && b.estDelayMs == 0);
    // rate rejected thrice disables
    b = new LiveBufferBuildUp(30f,3000,30000); w=0; m=0; by=0; r=b.tick(0,0,1f,0,true);
    for (int i=0;i<4;i++) { w+=1000; m+=1000; by+=1000; r=b.tick(w,m,1f,by,true); }
    ok(b.disabled() && r == 1f && b.estDelayMs == 0);
    ok(b.tick(w+1000,m+1000,1f,by+1,true) == 1f);
    // unobserved: media advances as wall (no slowdown observed) credits nothing
    b = new LiveBufferBuildUp(30f,3000,30000); r=b.tick(0,0,b.slow,0,true);
    for (int i=1;i<=5;i++) r=b.tick(i*1000,i*1000,b.slow,i*1000,true);
    ok(b.estDelayMs == 0);
    // goal reached stops slowing
    b = new LiveBufferBuildUp(30f,29990,30000); r=b.tick(0,0,1f,0,true);
    for (int i=1;i<=3 && r < 1f;i++) { r=b.tick(i*1000,Math.round(i*1000*b.slow),r,i*1000,true); }
    ok(r == 1f && b.done());
    ok(new LiveBufferBuildUp(30f,3000,99999).goalMs == 30000);
    // unsigned and counter helpers
    ok(LiveBufferBuildUp.unsigned(-1) == 4294967295L);
    ok(LiveBufferBuildUp.bytesDelta(5,3) == -1 && LiveBufferBuildUp.bytesDelta(3,5) == 2);
    // tune-in hold
    TuneInHold h = new TuneInHold(0,3000,100000);
    h.sample(0,0); h.sample(1000,500000);
    ok(!h.release(1500));
    h.sample(2000,1000000); ok(h.release(2000)); // 500KB/s vs 100KB/s fast
    ok(h.estimatedBufferMs() == 10000);
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,200000);
    ok(!h.release(5000) && !h.release(14999) && h.release(15000)); // ~realtime
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,0);
    ok(h.desiredHoldMs(3000) == TuneInHold.MAX_MS);
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(1000,100); h.sample(2000,50); // reset ignored
    ok(h.throughput(2000) < 1000);
    h = new TuneInHold(0,3000,0); h.sample(0,0); h.sample(2000,9999999);
    ok(h.desiredHoldMs(2500) == 6000 && h.estimatedBufferMs() == -1);
    h = new TuneInHold(0,3000,Double.NaN); ok(h.streamBps == 0);
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,200000*1); h.sample(3000,400000);
    ok(h.desiredHoldMs(3000) >= 2000 && h.desiredHoldMs(3000) <= 15000);
    // store pure parts
    String k1 = LiveBufferStore.channelKey(1,"abc","tv.1"), k2 = LiveBufferStore.channelKey(2,"abc","tv.1");
    ok(!k1.equals(k2) && k1.startsWith("c") && k1.equals(LiveBufferStore.channelKey(1,"abc","tv.1")));
    ok(LiveBufferStore.host("http://user:pw@Host.Example:8080/live/TOKEN123/1.ts?x=1").equals("host.example"));
    ok(LiveBufferStore.host("http://a.b/x.m3u8|Referer=http://z").equals("a.b"));
    ok(LiveBufferStore.serverKey("http://a.b/secret1").equals(LiveBufferStore.serverKey("http://a.b/secret2")));
    ok(!(k1+LiveBufferStore.serverKey("http://u:pw@a.b/TOK")).contains("TOK"));
    long now = 1000000000000L;
    LiveBufferStore.Entry e = new LiveBufferStore.Entry(); e.targetMs=7000; e.streamBps=1e5; e.speedBps=2e5; e.ts=now-1000;
    LiveBufferStore.Entry d = LiveBufferStore.Entry.decode(e.encode(),now);
    ok(d != null && d.targetMs == 7000 && d.streamBps == 1e5);
    ok(LiveBufferStore.Entry.decode(e.encode(),now + LiveBufferStore.STALE_MS + 5000) == null);
    ok(LiveBufferStore.Entry.decode("garbage",now) == null && LiveBufferStore.Entry.decode(null,now) == null);
    ok(LiveBufferStore.Entry.decode("1,2,3,x",now) == null);
    ok(LiveBufferStore.ewma(0,100) == 100 && LiveBufferStore.ewma(100,0) == 100);
    ok(LiveBufferStore.conservativeSpeed(100,1000) <= 100*0.7+1000*0.3);
    ok(LiveBufferStore.conservativeSpeed(100,Double.NaN) == 100);
    System.out.println(checks + " live-buffer regression checks passed");
  }
}
"""
src = repo / "src/com/android/cts/kitsunebihome"
with tempfile.TemporaryDirectory() as d:
    java = Path(d) / "LiveBufferTest.java"
    java.write_text(test)
    files = [str(src / f) for f in ("LiveBufferPolicy.java", "LiveBufferBuildUp.java", "TuneInHold.java", "LiveBufferStore.java")]
    subprocess.run(["javac", "--release", "8", "-cp", str(repo / "sdk/android-36/android.jar"), "-d", d, *files, str(java)], check=True)
    subprocess.run(["java", "-cp", d, "com.android.cts.kitsunebihome.LiveBufferTest"], check=True)
