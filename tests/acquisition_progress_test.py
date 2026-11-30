import subprocess,os,tempfile,textwrap
d=tempfile.mkdtemp()
open(d+'/T.java','w').write(textwrap.dedent('''
import com.android.cts.kitsunebihome.AcquisitionProgress;
public class T{static void c(boolean b,String m){if(!b){System.out.println("FAIL "+m);System.exit(1);}}
public static void main(String[] a){
for(long s=0;s<200;s++){AcquisitionProgress p=new AcquisitionProgress();p.reset(s,0);
 for(long t=0;t<60000;t+=100)c(p.update(t,0,false)==0,"zero");
 p.reset(s,0);int prev=0;int big=0;int ones=0;int pr=0;
 for(long t=0;t<120000;t+=100){int raw=(int)Math.min(100,t/600);int v=p.update(t,raw,false);
  c(v<=99&&v<=Math.min(99,raw),"bound");c(v>=prev-3,"dip");if(v-prev>1)big++;if(v-prev==1)ones++;prev=v;}
 c(big>0,"jumps");c(p.update(130000,100,false)<=99,"no100");c(p.update(130100,100,true)==100,"lock");
 p.reset(s,0);for(long t=0;t<30000;t+=100){int v=p.update(t,80,false);c(v<=80,"nocreep");}
 p.reset(s,1000);p.update(2000,50,false);int v=p.update(0,50,false);c(v<=50,"rollback");
 p.reset(s,0);for(long t=0;t<20000;t+=100)p.update(t,70,false);c(p.update(20100,10,false)<=10,"drop");
 p.reset(s,0);p.update(5000,90,false);p.reset(s+1,0);c(p.update(0,0,false)==0,"stale");
}
System.out.println("ok");}}
'''))
r=subprocess.run(f"javac --release 17 -d {d} /home/kit/KitsunebiHome/src/com/android/cts/kitsunebihome/AcquisitionProgress.java {d}/T.java && java -cp {d} T",shell=True,capture_output=True,text=True)
print(r.stdout+r.stderr);raise SystemExit(0 if 'ok' in r.stdout else 1)
