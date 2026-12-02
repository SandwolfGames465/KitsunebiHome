"""Exhaustive pure truth table. Runtime observations are tested separately."""
import pathlib, subprocess, tempfile
repo = pathlib.Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as tmp:
    h = pathlib.Path(tmp)/"ClassificationHarness.java"
    h.write_text('''package com.android.cts.kitsunebihome;
import static com.android.cts.kitsunebihome.DeviceFormFactor.*;
public class ClassificationHarness {
 static int n; static void eq(Object a,Object b){n++;if(a!=b)throw new AssertionError(a+" != "+b);}
 public static void main(String[] x){
  for(State nav:State.values())for(State status:State.values())for(State widgets:State.values())
  for(State pkg:State.values())for(State authority:State.values())for(State permission:State.values()){
   Evidence e=new Evidence();e.navigation=nav;e.status=status;e.widgets=widgets;
   e.providerPackage=pkg;e.providerAuthority=authority;e.listingsPermission=permission;
   boolean provider=pkg==State.PRESENT||authority==State.PRESENT;
   boolean providerAbsent=pkg==State.ABSENT&&authority==State.ABSENT;
   State r=permission==State.ABSENT||providerAbsent?State.ABSENT:
       permission==State.PRESENT&&provider?State.PRESENT:State.UNKNOWN;
   eq(e.recommendations(),r);
   Kind expected=Kind.AMBIGUOUS;
   if(nav==State.PRESENT&&widgets==State.PRESENT&&r==State.PRESENT)expected=Kind.HYBRID;
   if(nav==State.PRESENT&&widgets==State.PRESENT&&r==State.ABSENT)expected=Kind.HANDHELD;
   if(nav==State.ABSENT&&status==State.ABSENT&&widgets==State.ABSENT&&r==State.PRESENT)expected=Kind.TV;
   eq(classify(e),expected);
   for(int flag=0;flag<4;flag++){
    e.televisionUi=flag==0;e.televisionFeature=flag==1;e.leanback=flag==2;e.leanbackOnly=flag==3;
    eq(classify(e),Kind.TV);
   }
  }
  Evidence unknown=new Evidence();eq(classify(unknown),Kind.AMBIGUOUS);
  System.out.println(n+" classifier checks passed");
 }
}''')
    subprocess.run(["javac","--release","8","-d",tmp,str(repo/"src/com/android/cts/kitsunebihome/DeviceFormFactor.java"),str(h)],check=True)
    subprocess.run(["java","-cp",tmp,"com.android.cts.kitsunebihome.ClassificationHarness"],check=True)
