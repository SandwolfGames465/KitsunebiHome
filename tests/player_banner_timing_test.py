#!/usr/bin/env python3
"""Isolated deadline policy tests, plus wiring assertions for acquisition and manual ownership."""
import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/'src/com/android/cts/kitsunebihome'
p=(src/'PlayerActivity.java').read_text()
assert 'announced = true; acq.update(now, 95, true);' in p
assert 'bannerTiming.movingFrames(SystemClock.uptimeMillis());' in p
assert 'else if (r == PlayerOk.INFO) showManualInfo();' in p
assert 'else if (event.getRepeatCount() == 0) showManualInfo();' in p
assert 'if (started) announceLiveStart(now);' in p
assert 'if (!countdownStarted) showInfo();' not in p
for method in ('tune(int target)','autoRetune()','fallback(String reason)','changeLiveCache(int value)','bumpLiveCache()'):
    body=p.split('void '+method,1)[1].split('\n  }',1)[0]
    assert 'resetBannerTiming();' in body,method
assert 'if (isError) { h.removeCallbacks(hide); bannerTiming.block(); }' in p
with tempfile.TemporaryDirectory() as d:
    t=Path(d)/'TimingTest.java'
    t.write_text('''package com.android.cts.kitsunebihome;
public class TimingTest {
 static int n; static void eq(long want,long got){n++;if(want!=got)throw new AssertionError(n+" expected "+want+" got "+got);}
 public static void main(String[] args){
  PlayerBannerTiming t=new PlayerBannerTiming();
  eq(-1,t.remaining(50000)); t.movingFrames(100); eq(1536,t.remaining(100));
  eq(1,t.remaining(1635)); eq(0,t.remaining(1636)); t.movingFrames(5000);eq(0,t.remaining(5000));
  t.reset(); t.manualInfo(100);t.movingFrames(1100);eq(3000,t.remaining(1100));eq(1,t.remaining(4099));eq(0,t.remaining(4100));
  t.reset();t.manualInfo(100);t.movingFrames(3600);eq(500,t.remaining(3600));eq(0,t.remaining(4100));
  t.reset();t.manualInfo(100);eq(0,t.remaining(4100));t.movingFrames(5000);eq(0,t.remaining(5000));
  t.reset();t.movingFrames(100);t.manualInfo(1000);eq(4000,t.remaining(1000));eq(1,t.remaining(4999));eq(0,t.remaining(5000));
  t.manualInfo(6000);eq(4000,t.remaining(6000));
  t.reset();eq(-1,t.remaining(10000));t.movingFrames(20000);eq(1536,t.remaining(20000));
  t.block();eq(-1,t.remaining(20001));t.movingFrames(20002);t.manualInfo(20003);eq(-1,t.remaining(20004));
  t.reset();t.manualInfo(30000);eq(4000,t.remaining(30000));
  System.out.println(n+" banner deadline checks passed");
 }
}''')
    subprocess.run(['javac','--release','8','-d',d,str(src/'PlayerBannerTiming.java'),str(t)],check=True)
    subprocess.run(['java','-cp',d,'com.android.cts.kitsunebihome.TimingTest'],check=True)
print('Live acquisition, manual Info/OK, retune/fallback/cache retry and error wiring checked')
