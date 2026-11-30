#!/usr/bin/env python3
"""Actual clock placement code with Android layout doubles, not an emulator test."""
from pathlib import Path
import subprocess
import tempfile

repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
sdk=repo/"sdk/android-36/android.jar"
stubs={
"android/content/Context.java": """package android.content; public class Context { public SharedPreferences getSharedPreferences(String n,int m){return null;} }""",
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
 public int height=800,width=1200,x,y,visibility,pl,pt,pr,pb;
 public boolean focusable=true,clickable=true,longClickable=true,attached=true;
 public Object params;
 public WindowInsets insets;
 final ViewTreeObserver tree=new ViewTreeObserver();
 public int getHeight(){return height;} public int getWidth(){return width;}
 public int getPaddingLeft(){return pl;} public int getPaddingTop(){return pt;}
 public int getPaddingRight(){return pr;} public int getPaddingBottom(){return pb;}
 public void setPadding(int a,int b,int c,int d){pl=a;pt=b;pr=c;pb=d;}
 public void setVisibility(int v){visibility=v;}
 public int getVisibility(){return visibility;}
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
"android/widget/TextView.java": """package android.widget;
public class TextView extends android.view.View {
 public void setText(CharSequence t){}
 public float size; public int color; public boolean single;
 public TextView(android.content.Context c){}
 public void setTextSize(float s){size=s;} public void setTextColor(int c){color=c;}
 public void setSingleLine(boolean b){single=b;}
 public void setTypeface(android.graphics.Typeface t){}
 public void setShadowLayer(float r,float x,float y,int c){}
 public void setFormat12Hour(CharSequence s){}
 public void setFormat24Hour(CharSequence s){}
 public void setIncludeFontPadding(boolean b){}
}""",
"android/graphics/Typeface.java": "package android.graphics; public class Typeface { public static Typeface createFromAsset(android.content.res.AssetManager a,String s){return new Typeface();} }",
"android/app/Activity.java": """package android.app;
public class Activity extends android.content.Context {
 public final Pref sp=new Pref();
 public android.content.SharedPreferences getSharedPreferences(String n,int m){return sp;}
 public android.content.res.AssetManager getAssets(){return null;}
 public android.content.res.Resources getResources(){return new android.content.res.Resources();}
 public static class Pref implements android.content.SharedPreferences,android.content.SharedPreferences.Editor {
  public int position;
  public int getInt(String k,int d){return position;}
  public android.content.SharedPreferences.Editor edit(){return this;}
  public android.content.SharedPreferences.Editor putInt(String k,int v){position=v;return this;}
  public void apply(){}
 }
}""",
"android/content/res/Resources.java": "package android.content.res; public class Resources { public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();} }",
"android/util/DisplayMetrics.java": "package android.util; public class DisplayMetrics { public float density=1; }",
"com/android/cts/kitsunebihome/OsdDialog.java": """
package com.android.cts.kitsunebihome;
import android.content.DialogInterface;
/** Builder double with the real OsdDialog.Builder signatures used by LiveClock.menu; records configuration. */
public class OsdDialog {
  public static int shown; public static CharSequence lastTitle; public static CharSequence[] lastItems; public static int lastSelected=-2;
  public static DialogInterface.OnClickListener lastItemListener; public static CharSequence lastNegative;
  public static class Builder {
    final android.content.Context ctx;
    CharSequence title; CharSequence[] items; int sel=-2; DialogInterface.OnClickListener il; CharSequence neg;
    public Builder(android.content.Context c) { ctx=c; }
    public Builder setTitle(CharSequence t) { title=t; return this; }
    public Builder setSingleChoiceItems(CharSequence[] i,int s,DialogInterface.OnClickListener l) { items=i; sel=s; il=l; return this; }
    public Builder setNegativeButton(CharSequence t,DialogInterface.OnClickListener l) { neg=t; return this; }
    public OsdDialog show() { shown++; lastTitle=title; lastItems=items; lastSelected=sel; lastItemListener=il; lastNegative=neg; return new OsdDialog(); }
  }
}""",
"com/android/cts/kitsunebihome/LauncherSync.java": "package com.android.cts.kitsunebihome; final class LauncherSync {static void changed(android.content.Context c){}}",
"com/android/cts/kitsunebihome/PlayerActivity.java": "package com.android.cts.kitsunebihome; public class PlayerActivity extends android.app.Activity { static PlayerActivity current; LiveClock cornerClock; Banner banner; void updateBanner(){} static class Banner {android.view.View view;} }",
"com/android/cts/kitsunebihome/LiveClockTest.java": """
package com.android.cts.kitsunebihome;
import android.view.*;import android.widget.*;import android.app.Activity;
public class LiveClockTest {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 static FrameLayout.LayoutParams p(LiveClock c){return (FrameLayout.LayoutParams)c.clock.getLayoutParams();}
 public static void main(String[] args) {
  Activity a=new Activity();FrameLayout host=new FrameLayout();LiveClock c=new LiveClock(a,host);
  ok(c.corner==0 && !c.clock.isShown());ok(c.clock.size==16);
  ok(!c.clock.clickable && !c.clock.focusable && !c.clock.longClickable);
  ok(LiveClock.valid(-1)==0 && LiveClock.valid(5)==0);
  for(int n=1;n<=4;n++){
   a.sp.position=n;c.refresh();ok(c.clock.isShown());
   int gravity=(n<=2?Gravity.TOP:Gravity.BOTTOM)|(n==1||n==3?Gravity.LEFT:Gravity.RIGHT);
   ok(p(c).gravity==gravity);ok(p(c).topMargin>=28);ok(p(c).leftMargin>=42);
  }
  android.os.Build.VERSION.SDK_INT=28;
  host.insets=new WindowInsets();host.insets.top=32;host.insets.bottom=60;
  host.insets.cutout=new DisplayCutout();host.insets.cutout.left=40;host.insets.cutout.right=12;
  a.sp.position=1;c.refresh();
  ok(p(c).topMargin==60 && p(c).leftMargin==82 && p(c).rightMargin==54);
  host.width=800;host.height=1200;c.onGlobalLayout();
  ok(p(c).topMargin==74 && p(c).leftMargin==68);
  Object old=c.clock.getLayoutParams();c.onGlobalLayout();ok(old==c.clock.getLayoutParams());
  a.sp.position=0;c.refresh();ok(!c.clock.isShown());
  c.detach();ok(host.child==null && host.getViewTreeObserver().listeners==0);
  System.out.println(checks+" Live TV clock geometry/lifecycle checks passed");
 }
}"""
}
# Event scheduling/formatting are tested against real Android classes in shared_clock_test.py.
stubs["android/os/Looper.java"]="package android.os; public class Looper {public static Looper getMainLooper(){return new Looper();}}"
stubs["android/os/Handler.java"]="package android.os; public class Handler {public Handler(Looper l){} public void removeCallbacks(Runnable r){} public void postDelayed(Runnable r,long n){}}"
stubs["com/android/cts/kitsunebihome/ClockEvents.java"]="package com.android.cts.kitsunebihome; final class ClockEvents {ClockEvents(android.content.Context c,Runnable r){} void start(){} void stop(){}}"
stubs["com/android/cts/kitsunebihome/ClockFormat.java"]='package com.android.cts.kitsunebihome; final class ClockFormat {static String time(android.content.Context c,long now){return "time";} static long delay(android.content.Context c,long now){return 60000;}}'
with tempfile.TemporaryDirectory() as d:
    tmp=Path(d);files=[]
    for n,s in stubs.items():
        f=tmp/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);files.append(str(f))
    subprocess.run(["javac","--release","8","-cp",str(sdk),"-d",d,*files,str(src/"LiveClock.java")],check=True)
    subprocess.run(["java","-cp",f"{d}:{sdk}","com.android.cts.kitsunebihome.LiveClockTest"],check=True)
controls=(src/"LauncherControls.java").read_text()
assert '"Launcher Settings"' not in controls and '"General Settings"' in controls
assert 'LiveClock.menu(a)' in controls.split("static void liveSettings",1)[1]
general=controls.split('static void liveSettings',1)[0]
assert 'LiveClock.menu' not in general
main=(src/"MainActivity.java").read_text()
assert "LauncherClock" not in main and "cornerClock" not in main
player=(src/"PlayerActivity.java").read_text()
assert "if (live) cornerClock = new LiveClock(this, root)" in player
assert "cornerClock.detach()" in player and "cornerClock.refresh()" in player
clock=(src/"LiveClock.java").read_text()
assert 'ClockFormat.time(a,' in clock and 'handler.removeCallbacks(tick)' in clock
assert 'fonts/PressStart2P-Regular.ttf' in clock
assert (repo/'assets/fonts/PressStart2P-Regular.ttf').read_bytes()[:4]==b'\x00\x01\x00\x00'
license=(repo/'assets/licenses/PressStart2P-OFL.txt').read_text()
assert 'Copyright 2012' in license and 'SIL OPEN FONT LICENSE Version 1.1' in license
print("Live TV only, persisted default-off preference and bundled font/license verified")
