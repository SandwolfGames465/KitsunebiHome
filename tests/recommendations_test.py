import subprocess,tempfile,os
from pathlib import Path
src=Path(__file__).resolve().parents[1]/'src/com/android/cts/kitsunebihome/RecoPolicy.java'
h="""package com.android.cts.kitsunebihome;public class T{public static void main(String[] a){
 if(RecoPolicy.columns(true)!=2||RecoPolicy.columns(false)!=1)throw new AssertionError("cols");
 var c=RecoPolicy.candidates(null,"file:///data/x","https://a/b","https://a/b","content://p/1","android.resource://x/1","  ");
 if(c.size()!=3||!c.get(0).equals("https://a/b"))throw new AssertionError(c);
 if(RecoPolicy.rows(5,2)!=3||RecoPolicy.rows(0,2)!=0)throw new AssertionError("rows");
 System.out.println("recommendations policy ok");}}"""
d=tempfile.mkdtemp();Path(d,'T.java').write_text(h)
subprocess.check_call(['javac','--release','11','-d',d,str(src),d+'/T.java'])
subprocess.check_call(['java','-cp',d,'com.android.cts.kitsunebihome.T'])
