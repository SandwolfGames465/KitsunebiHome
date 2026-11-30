#!/usr/bin/env python3
"""Actual GuidePager under layout doubles, including raw-key and mapped routing."""
from pathlib import Path
import subprocess
import tempfile
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
sdk=repo/"sdk/android-36/android.jar"
stubs={
"android/content/Context.java":"package android.content; public class Context {}",
"android/view/KeyEvent.java":"""package android.view;
public class KeyEvent {
 public static final int KEYCODE_CHANNEL_UP=166,KEYCODE_CHANNEL_DOWN=167,KEYCODE_PAGE_UP=92,KEYCODE_PAGE_DOWN=93,KEYCODE_MEDIA_REWIND=89,KEYCODE_MEDIA_FAST_FORWARD=90,ACTION_UP=1;
 public int action,key;public boolean canceled;
 public int getKeyCode(){return key;}public int getAction(){return action;}public boolean isCanceled(){return canceled;}
}""",
"android/view/View.java":"""package android.view;
import java.util.*;
public class View {
 public static final int FOCUS_FORWARD=2;
 public int height=500,width=100,x,y; public boolean focus,attached=true,shown=true;
 public int getHeight(){return height;} public int getWidth(){return width;}
 public boolean hasFocus(){return focus;} public boolean requestFocus(){focus=true;return true;}
 public boolean isAttachedToWindow(){return attached;}public boolean isShown(){return shown;}
 public View findFocus(){return this;}public void getLocationOnScreen(int[] out){out[0]=x;out[1]=y;}
 public ArrayList<View> getFocusables(int dir){return new ArrayList<View>();}
}""",
"android/widget/ScrollView.java":"""package android.widget;
import android.view.View;
public class ScrollView extends View {
 public View child=new View();public int sx,sy,top,bottom;
 public ScrollView(android.content.Context c){}
 public int getPaddingTop(){return top;}public int getPaddingBottom(){return bottom;}
 public int getChildCount(){return child==null?0:1;}public View getChildAt(int i){return child;}
 public int getScrollY(){return sy;}public int getScrollX(){return sx;}
 public void scrollTo(int x,int y){sx=x;sy=y;}
}""",
"com/android/cts/kitsunebihome/MainActivity.java":"""package com.android.cts.kitsunebihome;
public class MainActivity extends android.content.Context {
 static MainActivity foreground;String cur="livetv";GuidePager guidePager;boolean window=true;
 boolean hasWindowFocus(){return window;}
}""",
"com/android/cts/kitsunebihome/GuidePagingTest.java":"""
package com.android.cts.kitsunebihome;
import android.view.*;
public class GuidePagingTest {
 static int checks;static void ok(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 public static void main(String[] args) {
  ok(GuidePager.direction(166)==-1);ok(GuidePager.direction(167)==1);
  ok(GuidePager.direction(89)==-1);ok(GuidePager.direction(90)==1);
  ok(GuidePager.direction(92)==-1);ok(GuidePager.direction(93)==1);
  ok(GuidePager.direction(19)==0);ok(GuidePager.pageRows(500,66)==7);
  ok(GuidePager.pageRows(10,66)==1);ok(GuidePager.pageRows(0,0)==1);
  MainActivity a=new MainActivity();MainActivity.foreground=a;
  GuidePager p=new GuidePager(a,66);a.guidePager=p;p.child.height=32+30*66;
  for(int i=0;i<30;i++){p.channelCells.add(new View());p.programmeRows.add(new View());}
  ok(GuidePager.current()==p);a.window=false;ok(GuidePager.current()==null);a.window=true;
  a.cur="home";ok(GuidePager.current()==null);a.cur="livetv";
  p.attached=false;ok(GuidePager.current()==null);p.attached=true;
  KeyEvent e=new KeyEvent();e.key=167;
  ok(GuidePager.dispatch(e));ok(p.sy==0);e.action=1;ok(GuidePager.dispatch(e));ok(p.sy==7*66);
  p.sx=97;p.page(1);ok(p.sy==14*66 && p.sx==97);
  p.page(-1);ok(p.sy==7*66);p.page(-1);p.page(-1);ok(p.sy==0);
  for(int i=0;i<20;i++)p.page(1);
  ok(p.sy==p.child.height-p.height);p.page(1);ok(p.sy==p.child.height-p.height);
  e.canceled=true;e.key=166;GuidePager.dispatch(e);ok(p.sy==p.child.height-p.height);
  p.sy=0;p.channelCells.get(2).focus=true;p.page(1);ok(p.channelCells.get(9).hasFocus());
  p.height=0;p.page(1);ok(p.sy==7*66);
  p.channelCells.clear();p.page(1);
  System.out.println(checks+" guide key/viewport/edge/focus checks passed");
 }
}
"""
}
with tempfile.TemporaryDirectory() as d:
 paths=[]
 for n,s in stubs.items():
  f=Path(d)/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);paths.append(str(f))
 subprocess.run(["javac","--release","8","-cp",str(sdk),"-d",d,*paths,str(src/"GuidePager.java")],check=True)
 subprocess.run(["java","-cp",f"{d}:{sdk}","com.android.cts.kitsunebihome.GuidePagingTest"],check=True)
routes=(src/"RemoteActions.java").read_text()
assert 'p.go(1)' in routes and 'p.go(-1)' in routes
assert 'p.mp.setTime' in routes and 'guide.page(' in routes
assert '&& p == null && GuidePager.current() != null' in routes
assert 'if (GuidePager.dispatch(e)) return true;' in (src/"MainActivity.java").read_text()
assert 'GuidePager vs = new GuidePager(a, rowH + 2)' in (src/"LiveGuide.java").read_text()
print("Native and learned/service routes verified; player zap/transport routes preserved")
