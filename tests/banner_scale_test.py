import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
package com.android.cts.kitsunebihome;
public class T{ static void eq(float a,float b){ if(Math.abs(a-b)>0.001f) throw new AssertionError(a+" != "+b);}
 public static void main(String[] x){
  eq(1f,BannerScale.factor(960,540)); eq(1f,BannerScale.factor(1280,720)); eq(360f/540f,BannerScale.factor(640,360));
  eq(320f/540f,BannerScale.factor(569,320)); eq(1f,BannerScale.factor(360,640)); eq(1f,BannerScale.factor(600,0));
  eq(0.5f,BannerScale.factor(300,100)); eq(36f,BannerScale.size(36f,1f)); eq(8f,BannerScale.size(11f,0.5f)); eq(18f,BannerScale.size(36f,0.5f));
  float prev=0; for(int h=200;h<=540;h+=10){ float f=BannerScale.factor(h*2,h); if(f<prev) throw new AssertionError("monotonic"); prev=f; }
 }}
""")
subprocess.run(["javac","-nowarn","--release","8","-d",d,str(src/"BannerScale.java"),d+"/T.java"],check=True)
subprocess.run(["java","-cp",d,"com.android.cts.kitsunebihome.T"],check=True)
print("banner scale checks pass")
