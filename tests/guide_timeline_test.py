#!/usr/bin/env python3
"""Pure GuideTimeline geometry checks."""
from pathlib import Path
import subprocess, tempfile
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome/GuideTimeline.java"
test="""package com.android.cts.kitsunebihome;
public class GuideTimelineTest {
 static int n; static void ok(boolean v){n++;if(!v)throw new AssertionError("check "+n);}
 public static void main(String[] a){
  long M=60000L,H=60*M,t0=GuideTimeline.floorSlot(1000*H+17*M+5);
  ok(t0%(30*M)==0 && t0<=1000*H+17*M+5 && 1000*H+17*M+5-t0<30*M);
  ok(GuideTimeline.floorSlot(-1)==-30*M);
  float ppm=3.5f;
  ok(GuideTimeline.lineX(t0,t0,ppm,6)==0f);
  ok(GuideTimeline.lineX(t0-1,t0,ppm,6)<0);
  ok(GuideTimeline.lineX(t0+6*H,t0,ppm,6)<0);
  ok(GuideTimeline.lineX(t0+6*H-1,t0,ppm,6)>0);
  ok(Math.abs(GuideTimeline.lineX(t0+10*M,t0,ppm,6)-35f)<1e-3);
  ok(GuideTimeline.untilNextMinute(120*M)==M);
  ok(GuideTimeline.untilNextMinute(120*M+59999)==1);
  ok(GuideTimeline.untilNextMinute(120*M+1)==M-1);
  // epoch based: a DST day has no effect, 24h of minutes stays linear
  ok(GuideTimeline.lineX(t0+5*H,t0,ppm,6)==5*60*ppm);
  ok(GuideTimeline.slotWidth(3.5f)==105 && GuideTimeline.slotWidth(0.001f)==1);
  ok(GuideTimeline.visibleInViewport(100,2,0,200));
  ok(!GuideTimeline.visibleInViewport(300,2,0,200));
  ok(!GuideTimeline.visibleInViewport(100,2,150,200));
  ok(GuideTimeline.visibleInViewport(150,2,150,200));
  ok(!GuideTimeline.visibleInViewport(-1,2,0,200));
  System.out.println(n+" guide timeline checks passed");
 }}
"""
with tempfile.TemporaryDirectory() as d:
 t=Path(d)/"GuideTimelineTest.java"; t.write_text(test)
 subprocess.run(["javac","--release","8","-d",d,str(src),str(t)],check=True)
 subprocess.run(["java","-cp",d,"com.android.cts.kitsunebihome.GuideTimelineTest"],check=True)
