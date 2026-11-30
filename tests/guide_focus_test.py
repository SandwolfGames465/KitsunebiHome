#!/usr/bin/env python3
"""Actual GuideFocus policy under simulated async refresh/reorder/remove/filter, plus wiring assertions."""
from pathlib import Path
import subprocess, tempfile
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
test="""
package com.android.cts.kitsunebihome;
public class GuideFocusTest {
 static int checks;static void ok(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 static String[] ids(String... a){return a;}
 public static void main(String[] x){
  String[] old=ids("a","b","c","d","e");
  GuideFocus.noteFocus(old,2,true,1000L,40,130);
  GuideFocus.Snapshot s=GuideFocus.get();ok(s.id.equals("c")&&s.hadFocus);
  ok(GuideFocus.rowFor(s,ids("e","d","c","b","a"))==2);
  ok(GuideFocus.rowFor(s,ids("c","a"))==0);
  ok(GuideFocus.rowFor(s,ids("a","b","d","e"))==2);
  ok(GuideFocus.rowFor(s,ids("a","e"))==1);
  ok(GuideFocus.rowFor(s,ids("z","y"))==1);
  ok(GuideFocus.rowFor(s,new String[0])==-1);
  ok(GuideFocus.rowFor(null,ids("q"))==0);
  ok(GuideFocus.rowFor(s,ids("b","d"))==1);
  GuideFocus.put(new GuideFocus.Snapshot(new String[0],-1,false,0,0,0,false));GuideFocus.put(null);
  ok(GuideFocus.get()==s);
  GuideFocus.markBeforeRemoval(false,5,6);ok(!GuideFocus.get().hadFocus&&GuideFocus.get().scrollY==6&&GuideFocus.get().id.equals("c"));
  GuideFocus.Snapshot nf=GuideFocus.get();
  ok(!GuideFocus.mayRestore(nf,true,true,true,false,false));
  ok(!GuideFocus.mayRestore(nf,true,true,false,false,false));
  ok(GuideFocus.mayRestore(nf,true,true,false,true,false));
  ok(!GuideFocus.mayRestore(nf,false,true,false,true,false));
  ok(!GuideFocus.mayRestore(nf,true,false,false,true,false));
  GuideFocus.markBeforeRemoval(true,5,6);
  ok(GuideFocus.mayRestore(GuideFocus.get(),true,true,false,false,false));
  ok(!GuideFocus.mayRestore(GuideFocus.get(),true,true,true,false,false));
  ok(!GuideFocus.mayRestore(null,true,true,false,true,false));
  // auto fallback to header after body removal: restore if grid had focus, but never if user moved there
  GuideFocus.markBeforeRemoval(true,5,6);
  ok(GuideFocus.mayRestore(GuideFocus.get(),true,true,true,false,true));
  ok(!GuideFocus.mayRestore(GuideFocus.get(),true,true,true,false,false));
  GuideFocus.markBeforeRemoval(false,5,6);
  ok(!GuideFocus.mayRestore(GuideFocus.get(),true,true,true,false,true));
  ok(GuideFocus.clamp(-5,1000,300)==0);ok(GuideFocus.clamp(900,1000,300)==700);ok(GuideFocus.clamp(50,100,300)==0);
  long[] st={0,100,200},en={100,200,300};
  ok(GuideFocus.programIndex(st,en,150)==1);ok(GuideFocus.programIndex(st,en,999)==2);ok(GuideFocus.programIndex(new long[0],new long[0],1)==-1);
  Object b1=new Object(),b2=new Object();int[] cl={0};Runnable c=new Runnable(){public void run(){cl[0]++;}};
  GuideFocus.disarmAny();
  ok(!GuideFocus.autoFallback(b1));                         // no watch: never auto
  GuideFocus.arm(b1,c);ok(!GuideFocus.autoFallback(b1));   // armed but nothing observed
  GuideFocus.watch().onChange(false,true);ok(GuideFocus.autoFallback(b1));ok(!GuideFocus.autoFallback(b2));
  GuideFocus.watch().onChange(false,false);ok(!GuideFocus.autoFallback(b1)); // user move after auto
  GuideFocus.arm(b1,c);GuideFocus.watch().onChange(false,false);ok(!GuideFocus.autoFallback(b1)); // user move first
  GuideFocus.arm(b1,c);GuideFocus.watch().onChange(false,true);
  GuideFocus.arm(b2,c);GuideFocus.disarm(b1);ok(GuideFocus.watch()!=null&&GuideFocus.watch().body==b2); // stale disarm ignored
  int before=cl[0];GuideFocus.disarm(b2);ok(GuideFocus.watch()==null&&cl[0]==before+1);
  GuideFocus.watch();GuideFocus.clear();ok(GuideFocus.get()==null);
  System.out.println(checks+" guide focus policy checks passed");
 }
}
"""
with tempfile.TemporaryDirectory() as d:
 t=Path(d)/"GuideFocusTest.java";t.write_text(test)
 subprocess.run(["javac","--release","8","-d",d,str(src/"GuideFocus.java"),str(t)],check=True)
 subprocess.run(["java","-cp",d,"com.android.cts.kitsunebihome.GuideFocusTest"],check=True)
g=(src/"LiveGuide.java").read_text()
for needle in ["captureFocus(a, rec, body);","restoreFocus(a, rec, root, body, bar, generation, renderGeneration, channels);","a.hasWindowFocus()","a.getCurrentFocus()","GuideFocus.autoFallback(body)","GuideFocus.disarm(body)","onViewDetachedFromWindow","GuideFocus.mayRestore","setOnFocusChangeListener","DebugOverlay.guideLoading"]:
  assert needle in (g+(src/"GuideRows.java").read_text()), needle
assert "root.findFocus()" not in g
print("LiveGuide wiring verified, load barrier retained")
