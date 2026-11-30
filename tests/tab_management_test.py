#!/usr/bin/env python3
import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
d=repo/"src/com/android/cts/kitsunebihome"
t=tempfile.mkdtemp()
(Path(t)/"T.java").write_text('''package com.android.cts.kitsunebihome;import java.util.*;
public class T{static int n;static void eq(Object a,Object b){n++;if(!a.equals(b))throw new AssertionError(a+" != "+b);}
static List<String> L(String s){return new ArrayList<String>(Arrays.asList(s.split(",")));}
public static void main(String[] x){
eq(TabOrder.resolve(null,false,false,true).contains("files"),false);
eq(TabOrder.resolve(TabOrder.LEGACY,false,false,true).contains("files"),false);
List<String> t=L("home,music,video");
eq(TabOrder.available(t,true).contains("files"),false);
eq(TabOrder.setFiles(t,true),true);eq(t.toString(),"[home, music, video, files]");
TabOrder.setFiles(t,true);eq(t.size(),4);
eq(TabOrder.setFiles(t,false),true);eq(t.toString(),"[home, music, video]");
eq(TabOrder.setFiles(t,false),false);
eq(TabOrder.remove(t,"music","video"),"music");eq(t.toString(),"[home, music]");
eq(TabOrder.remove(t,"music","music"),"home");
eq(TabOrder.remove(t,"home","home"),"home");eq(t.toString(),"[home]");
List<String> u=L("home,a,b,c");eq(TabOrder.remove(u,"b","b"),"a");eq(TabOrder.remove(u,"c","zzz"),"c");
eq(TabOrder.remove(L("home"),"home","home"),"home");
eq(TabOrder.available(L("home"),false).contains("widgets"),false);
// custom order preserved by resolve
eq(TabOrder.resolve("home,files,music",true,false,true).toString(),"[home, files, music]");
System.out.println("TabManagement "+n+" checks pass");}}''')
subprocess.check_call(["javac","--release","8","-d",t,str(d/"TabOrder.java"),str(Path(t)/"T.java")])
subprocess.check_call(["java","-cp",t,"com.android.cts.kitsunebihome.T"])
lc=(d/"LauncherControls.java").read_text();ma=(d/"MainActivity.java").read_text()
assert "TabManagement.show(a)" in lc and "Tab Management" in lc
gi=lc[lc.index("static void general("):lc.index("static void toggle(")]
assert "Add tab" not in gi and "Recents row" not in gi
assert "plus.setText" not in ma
assert "Current bandwidth use:" in (d/"DataUnits.java").read_text() and "setSingleLine(false)" in ma
print("OSD wiring ok")
