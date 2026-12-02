#!/usr/bin/env python3
import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
d=repo/"src/com/android/cts/kitsunebihome"
t=tempfile.mkdtemp()
stubs=Path(t)/"stubs";stubs.mkdir()
(Path(t)/"T.java").write_text('''package com.android.cts.kitsunebihome;
public class T{static int n;static void eq(boolean a,boolean b){n++;if(a!=b)throw new AssertionError("case "+n);}
public static void main(String[] x){
eq(CompactClass.is(240,320,240,240,320,true),true);
eq(CompactClass.is(320,240,240,320,240,true),true);
eq(CompactClass.is(240,320,240,0,0,false),true);
eq(CompactClass.is(320,480,320,320,480,true),false);
eq(CompactClass.is(480,854,320,480,854,true),false);
eq(CompactClass.is(240,320,240,720,1280,true),false);
eq(CompactClass.is(240,320,240,0,0,true),false);
eq(CompactClass.is(240,320,400,240,320,true),false);
eq(CompactClass.is(260,340,240,260,340,true),false);
eq(CompactClass.is(0,320,240,240,320,true),false);
System.out.println("CompactClass "+n+" checks pass");}}''')
sdk=next(repo.glob("sdk/android-*/android.jar"),None) or Path("/home/kit/android-sdk/platforms/android-35/android.jar")
subprocess.check_call(["javac","-cp",str(sdk),"-d",t,str(d/"CompactClass.java"),str(Path(t)/"T.java")])
subprocess.check_call(["java","-cp",t+":"+str(sdk),"com.android.cts.kitsunebihome.T"])
