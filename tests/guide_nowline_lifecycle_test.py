#!/usr/bin/env python3
"""GuideNowLine lifecycle and draw-time accent reads under explicit dependency doubles.
The real accent policy and wallpaper integration live in accent_test.py. Not a device test.
"""
from pathlib import Path
import subprocess, tempfile
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
stubs={
# Explicit mutable seam for the shared accent, not a replacement for its policy tests.
"com/android/cts/kitsunebihome/Accent.java":"package com.android.cts.kitsunebihome; final class Accent { static int color=0xffff9900; static int get(){return color;} }",
"android/content/Context.java":"package android.content; public class Context {}",
"android/graphics/Canvas.java":"package android.graphics; public class Canvas { public int draws,color; public void drawRect(float a,float b,float c,float d,Paint p){draws++;color=p.color;} }",
"android/graphics/Paint.java":"package android.graphics; public class Paint { public int color; public enum Style{FILL} public void setColor(int c){color=c;} public void setStyle(Style s){} }",
"android/os/Looper.java":"package android.os; public class Looper { public static Looper getMainLooper(){return new Looper();} }",
"android/os/Handler.java":"""package android.os;
import java.util.*;
public class Handler {
 public static List<Runnable> queue=new ArrayList<Runnable>(); public static List<Long> delays=new ArrayList<Long>();
 public Handler(Looper l){}
 public boolean postDelayed(Runnable r,long d){queue.add(r);delays.add(d);return true;}
 public void removeCallbacksAndMessages(Object o){queue.clear();delays.clear();}
}""",
"android/view/View.java":"""package android.view;
import android.content.Context;
public class View {
 public static final int VISIBLE=0,INVISIBLE=4,IMPORTANT_FOR_ACCESSIBILITY_NO=2;
 public int vis,imp; public float tx; public boolean focusable=true,clickable=true,touchFocus=true;
 public View(Context c){}
 public void setFocusable(boolean b){focusable=b;} public void setClickable(boolean b){clickable=b;}
 public void setFocusableInTouchMode(boolean b){touchFocus=b;}
 public void setImportantForAccessibility(int i){imp=i;} public void setWillNotDraw(boolean b){}
 public void setVisibility(int v){vis=v;} public void setTranslationX(float x){tx=x;}
 public int getWidth(){return 2;} public int getHeight(){return 10;}
 protected void onAttachedToWindow(){} protected void onDetachedFromWindow(){} protected void onDraw(android.graphics.Canvas c){}
}""",
}
test="""package com.android.cts.kitsunebihome;
import android.os.Handler;
public class NowLineTest {
 static int n; static void ok(boolean v){n++;if(!v)throw new AssertionError("check "+n);}
 static int ticks;
 static class L extends GuideNowLine { L(long t0,Runnable r){super(new android.content.Context(),t0,3.5f,6,r);}
  void att(){onAttachedToWindow();} void det(){onDetachedFromWindow();}
  void draw(android.graphics.Canvas c){onDraw(c);} }
 public static void main(String[] x){
  long now=System.currentTimeMillis(); long t0=GuideTimeline.floorSlot(now);
  L l=new L(t0,new Runnable(){public void run(){ticks++;}});
  ok(!l.focusable&&!l.clickable&&!l.touchFocus&&l.imp==2);
  ok(l.vis==0&&l.tx>=0);
  ok(Handler.queue.isEmpty());
  l.att(); ok(Handler.queue.size()==1);
  long d=Handler.delays.get(0); ok(d>0&&d<=60050);
  Runnable r=Handler.queue.remove(0); Handler.delays.remove(0); r.run();
  ok(ticks==1&&Handler.queue.size()==1);
  l.att(); // reattach bumps generation; old callback must not tick
  Runnable stale=Handler.queue.get(0); Runnable fresh=Handler.queue.get(Handler.queue.size()-1);
  l.det(); ok(Handler.queue.isEmpty());
  int before=ticks; stale.run(); fresh.run(); ok(ticks==before&&Handler.queue.isEmpty());
  // Keep all lifecycle checks above; also exercise the newly required accent seam.
  android.graphics.Canvas canvas=new android.graphics.Canvas();
  l.draw(canvas); ok(canvas.draws==1&&canvas.color==Accent.color);
  Accent.color=0xff336699;
  l.draw(canvas); ok(canvas.draws==2&&canvas.color==Accent.color);
  L old=new L(t0-7*3600000L,null); ok(old.vis==4);
  System.out.println(n+" now line lifecycle double checks passed");
 }}
"""
with tempfile.TemporaryDirectory() as d:
 ps=[]
 for k,v in stubs.items():
  f=Path(d)/k; f.parent.mkdir(parents=True,exist_ok=True); f.write_text(v); ps.append(str(f))
 t=Path(d)/"NowLineTest.java"; t.write_text(test); ps.append(str(t))
 ps+= [str(src/"GuideNowLine.java"),str(src/"GuideTimeline.java")]
 subprocess.run(["javac","--release","8","-d",d,*ps],check=True)
 subprocess.run(["java","-cp",d,"com.android.cts.kitsunebihome.NowLineTest"],check=True)
