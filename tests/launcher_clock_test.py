#!/usr/bin/env python3
"""Actual clock placement code with Android layout doubles, not an emulator test."""
from pathlib import Path
import subprocess
import tempfile

repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
sdk=repo/"sdk/android-36/android.jar"
stubs={
"android/content/Context.java": "package android.content; public class Context {}",
"android/content/SharedPreferences.java": """package android.content;
public interface SharedPreferences {
 int getInt(String k,int d); Editor edit();
 interface Editor { Editor putInt(String k,int v); void apply(); }
}""",
"android/os/Build.java": "package android.os; public class Build { public static class VERSION { public static int SDK_INT=21; } }",
"android/view/ViewTreeObserver.java": """package android.view;
public class ViewTreeObserver {
 public interface OnGlobalLayoutListener { void onGlobalLayout(); }
 public int listeners;
 public boolean isAlive() { return true; }
 public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { listeners++; }
 public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { listeners--; }
}""",
"android/view/View.java": """package android.view;
public class View {
 public static final int VISIBLE=0,GONE=8;
 public int height=800,x,y,visibility,pl,pt,pr,pb;
 public boolean focusable=true,clickable=true,longClickable=true,attached=true;
 public Object params;
 public WindowInsets insets;
 final ViewTreeObserver tree=new ViewTreeObserver();
 public int getHeight(){return height;}
 public int getPaddingLeft(){return pl;} public int getPaddingTop(){return pt;}
 public int getPaddingRight(){return pr;} public int getPaddingBottom(){return pb;}
 public void setPadding(int a,int b,int c,int d){pl=a;pt=b;pr=c;pb=d;}
 public void setVisibility(int v){visibility=v;}
 public boolean isShown(){return visibility==VISIBLE;}
 public boolean isAttachedToWindow(){return attached;}
 public void setFocusable(boolean v){focusable=v;} public void setClickable(boolean v){clickable=v;}
 public void setLongClickable(boolean v){longClickable=v;}
 public void getLocationInWindow(int[] out){out[0]=x;out[1]=y;}
 public Object getLayoutParams(){return params;} public void setLayoutParams(Object p){params=p;}
 public WindowInsets getRootWindowInsets(){return insets;}
 public ViewTreeObserver getViewTreeObserver(){return tree;}
}""",
"android/view/WindowInsets.java": """package android.view;
public class WindowInsets {
 public int left,top,right,bottom; public DisplayCutout cutout;
 public int getSystemWindowInsetLeft(){return left;} public int getSystemWindowInsetTop(){return top;}
 public int getSystemWindowInsetRight(){return right;} public int getSystemWindowInsetBottom(){return bottom;}
 public DisplayCutout getDisplayCutout(){return cutout;}
}""",
"android/view/DisplayCutout.java": """package android.view;
public class DisplayCutout {
 public int left,top,right,bottom;
 public int getSafeInsetLeft(){return left;} public int getSafeInsetTop(){return top;}
 public int getSafeInsetRight(){return right;} public int getSafeInsetBottom(){return bottom;}
}""",
"android/widget/FrameLayout.java": """package android.widget;
import android.view.View;
public class FrameLayout extends View {
 public View child;
 public void addView(View v,LayoutParams p){child=v;v.params=p;}
 public void removeView(View v){if(child==v)child=null;}
 public static class LayoutParams {
   public int gravity,leftMargin,topMargin,rightMargin,bottomMargin;
   public LayoutParams(int w,int h){}
 }
}""",
"android/widget/TextClock.java": """package android.widget;
public class TextClock extends android.view.View {
 public float size; public int color; public boolean single;
 public TextClock(android.content.Context c){}
 public void setTextSize(float s){size=s;} public void setTextColor(int c){color=c;}
 public void setSingleLine(boolean b){single=b;}
}""",
"com/android/cts/kitsunebihome/MainActivity.java": """package com.android.cts.kitsunebihome;
import android.view.View;
public class MainActivity extends android.content.Context {
 public View root=new View(),hint=new View(),dockAvoidance;
 public LauncherClock cornerClock;
 public final Pref sp=new Pref(); public boolean shadow;
 public int dp(int v){return v;}
 public void shadow(android.widget.TextClock c){shadow=true;}
 public static class Pref implements android.content.SharedPreferences,android.content.SharedPreferences.Editor {
   int position;
   public int getInt(String k,int d){return position;}
   public android.content.SharedPreferences.Editor edit(){return this;}
   public android.content.SharedPreferences.Editor putInt(String k,int v){position=v;return this;}
   public void apply(){}
 }
}""",
"com/android/cts/kitsunebihome/LauncherClockTest.java": """
package com.android.cts.kitsunebihome;
import android.view.*;
import android.widget.*;
public class LauncherClockTest {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 static FrameLayout.LayoutParams p(LauncherClock c){return (FrameLayout.LayoutParams)c.clock.getLayoutParams();}
 public static void main(String[] args) {
   MainActivity a=new MainActivity();FrameLayout host=new FrameLayout();
   a.root.setPadding(3,24,5,48);a.hint.height=30;a.hint.y=770;
   LauncherClock c=new LauncherClock(a,host);
   ok(c.corner==0 && !c.clock.isShown());ok(a.shadow && c.clock.size==14);
   ok(!c.clock.clickable && !c.clock.focusable && !c.clock.longClickable);
   ok(LauncherClock.valid(-1)==0 && LauncherClock.valid(5)==0);
   for(int n=1;n<=4;n++){
     a.sp.position=n;c.refresh();ok(c.clock.isShown());
     int gravity=(n<=2?Gravity.TOP:Gravity.BOTTOM)|(n==1||n==3?Gravity.LEFT:Gravity.RIGHT);
     ok(p(c).gravity==gravity);ok(p(c).topMargin>=24+8);ok(p(c).bottomMargin>=48+8);
   }
   // Expanded dock geometry, in host-local coordinates, not fixed row counts.
   View dock=new View();dock.height=180;dock.y=620;a.dockAvoidance=dock;
   a.sp.position=4;c.refresh();ok(p(c).bottomMargin>=host.height-dock.y+8);
   dock.y=510;c.onGlobalLayout();ok(p(c).bottomMargin>=host.height-dock.y+8);
   dock.y=620;c.onGlobalLayout();ok(p(c).bottomMargin==host.height-dock.y+8);
   a.dockAvoidance=null;c.onGlobalLayout();ok(p(c).bottomMargin==48+8); // Other tabs.
   a.root.pb=0;c.onGlobalLayout();ok(p(c).bottomMargin==host.height-a.hint.y+8);
   // Real insets and display cutouts on modern Android, plus a window offset.
   android.os.Build.VERSION.SDK_INT=28;
   host.insets=new WindowInsets();host.insets.top=32;host.insets.bottom=60;
   host.insets.cutout=new DisplayCutout();host.insets.cutout.left=40;host.insets.cutout.right=12;
   a.sp.position=1;c.refresh();
   ok(p(c).topMargin>=32+8 && p(c).leftMargin>=40+8 && p(c).rightMargin>=12+8);
   host.y=20;a.dockAvoidance=dock;a.sp.position=3;c.refresh();
   ok(p(c).bottomMargin==host.height-(dock.y-host.y)+8);
   a.sp.position=0;c.refresh();ok(!c.clock.isShown());
   c.detach();ok(host.child==null && host.getViewTreeObserver().listeners==0);
   System.out.println(checks+" launcher clock geometry/lifecycle checks passed");
 }
}"""
}
with tempfile.TemporaryDirectory() as d:
    tmp=Path(d);files=[]
    for n,s in stubs.items():
        f=tmp/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);files.append(str(f))
    subprocess.run(["javac","--release","8","-cp",str(sdk),"-d",d,*files,str(src/"LauncherClock.java")],check=True)
    subprocess.run(["java","-cp",f"{d}:{sdk}","com.android.cts.kitsunebihome.LauncherClockTest"],check=True)
controls=(src/"LauncherControls.java").read_text()
assert '"Launcher Settings"' not in controls and '"General Settings"' in controls
assert '"Corner clock"' in controls and "LauncherClock.menu(a)" in controls
main=(src/"MainActivity.java").read_text()
assert "cornerClock.detach()" in main and "new LauncherClock(this, wallpaper.layer)" in main
print("General Settings entry, persisted Corner clock option and rebuild cleanup verified")
