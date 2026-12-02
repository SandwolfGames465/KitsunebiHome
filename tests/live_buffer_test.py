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
    ok(LiveBufferPolicy.DEFAULT == 7500);
    ok(java.util.Arrays.equals(LiveBufferPolicy.CHOICES,new int[]{1000,3000,5000,7500,10000}));
    for(int v:LiveBufferPolicy.CHOICES)ok(LiveBufferPolicy.valid(v)==v);
    LiveBufferPolicy newer=new LiveBufferPolicy(7500);newer.buffering(100,0);ok(newer.buffering(10,1000)&&newer.cacheMs==11500);
    for(long t=3000;t<50000;t+=3000){newer.buffering(100,t);newer.buffering(10,t+1000);}
    ok(newer.cacheMs==30000);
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
    p = new LiveBufferPolicy(7); ok(p.cacheMs == 7500);
    // flapping within 2s counts once
    p = new LiveBufferPolicy(3000); p.buffering(100,0);
    ok(p.buffering(0,10000)); p.buffering(100,10100); ok(!p.buffering(0,10500)); ok(p.stalls == 1);
    // store clamp
    LiveBufferStore.Entry ie = new LiveBufferStore.Entry(); ie.streamBps = Double.POSITIVE_INFINITY; ie.ts = 5;
    LiveBufferStore.Entry id = LiveBufferStore.Entry.decode(ie.encode().replace("9223372036854775807","9223372036854775807"),5);
    ok(id != null && id.streamBps <= 1e9);
    LiveBufferStore.Entry nan = LiveBufferStore.Entry.decode("1,1e40,NaN,5",5); ok(nan == null);
    ok(LiveBufferStore.Entry.decode("1,1e40,5,5",5).streamBps == 1e9);
    ok(LiveBufferStore.ewma(0,1e15) == 1e9);
    // unsigned and counter helpers
    ok(LiveBufferCounters.unsigned(-1) == 4294967295L);
    ok(LiveBufferCounters.bytesDelta(5,3) == -1 && LiveBufferCounters.bytesDelta(3,5) == 2);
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
    // saved server prior: conservative only
    h = new TuneInHold(0,3000,100000,5e6); h.sample(0,0); h.sample(2000,0);
    ok(!h.release(2000) && !h.release(6000) && h.desiredHoldMs(6000) == TuneInHold.MAX_MS && h.estimatedBufferMs() == 0);
    h = new TuneInHold(0,3000,100000,5e6); h.sample(0,0); h.sample(2000,200000);
    ok(!h.release(2500) && h.estimatedBufferMs() == 2000);
    h = new TuneInHold(0,3000,100000,5e6); h.sample(0,0); h.sample(2000,200000);
    ok(h.effectiveThroughput(2000) <= 100000);
    h = new TuneInHold(0,3000,100000,20000); h.sample(0,0); h.sample(2000,1000000);
    ok(h.effectiveThroughput(2000) == 20000 && !h.release(2000) && !h.release(4999));
    h.sample(5000,2500000); ok(h.release(5000) && h.desiredHoldMs(5000) == 2000);
    ok(h.estimatedBufferMs() == 25000);
    h = new TuneInHold(0,3000,100000,1e12); ok(h.priorBps == 0);
    h = new TuneInHold(0,3000,100000,Double.NaN); ok(h.priorBps == 0);
    h = new TuneInHold(0,3000,100000,-5); ok(h.priorBps == 0);
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,1000000); ok(h.release(2000) && h.priorBps == 0);
    LiveBufferStore.Entry se = new LiveBufferStore.Entry(); se.speedBps = 20000; se.ts = 1000;
    LiveBufferStore.Entry sd = LiveBufferStore.Entry.decode(se.encode(), 1000 + LiveBufferStore.STALE_MS + 1);
    h = new TuneInHold(0,3000,100000, sd == null ? 0 : sd.speedBps); h.sample(0,0); h.sample(2000,1000000);
    ok(sd == null && h.release(2000));
    se.ts = 2000; sd = LiveBufferStore.Entry.decode(se.encode(), 3000);
    ok(sd != null && new TuneInHold(0,3000,100000,sd.speedBps).priorBps == 20000);
    // nativeReady overload
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,0);
    ok(h.release(2000,true) && !h.release(2000,false) && !h.release(14999,false) && h.release(15000,false));
    ok(!h.release(1999,true));
    h = new TuneInHold(0,3000,100000); ok(h.release(2000,true) && !h.release(2000,false)); // no counter at all
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,200000);
    ok(!h.release(2000,true) && !h.release(10000,true) && h.release(15000,true));
    h = new TuneInHold(0,3000,100000); h.sample(0,0); h.sample(2000,1000000);
    ok(h.release(2000,true) && h.release(2000,false));
    h = new TuneInHold(0,3000,100000,20000); h.sample(0,0); h.sample(2000,1000000);
    ok(!h.release(2000,true) && !h.release(4999,true));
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
    files = [str(src / f) for f in ("LiveBufferPolicy.java", "LiveBufferCounters.java", "TuneInHold.java", "LiveBufferStore.java")]
    subprocess.run(["javac", "--release", "8", "-cp", str(repo / "sdk/android-36/android.jar"), "-d", d, *files, str(java)], check=True)
    subprocess.run(["java", "-cp", d, "com.android.cts.kitsunebihome.LiveBufferTest"], check=True)
