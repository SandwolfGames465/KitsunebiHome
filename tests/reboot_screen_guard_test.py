"""Pure production parser and framing checks. No Android/device access."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[1]
source=root/'src/com/android/cts/kitsunebihome/RebootScreenGuard.java'
test=r'''package com.android.cts.kitsunebihome;
import java.io.*;
public class RebootScreenGuardTest {
 static int checks;
 static void eq(Object a,Object b){checks++;if(!a.equals(b))throw new AssertionError(a+" != "+b);}
 static RebootScreenGuard.Reply reply(String s){return new RebootScreenGuard.Reply(s,true);}
 static String power(String level){return "POWER MANAGER (dumpsys power)\nWake Locks: size="+(level==null?"0":"1")+"\n"+(level==null?"":"  "+level+" 'some:app' ACQ=-1s (uid=10042 pid=42)\n")+"Suspend Blockers: size=0\n";}
 static String window(String holder){return "WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)\nDisplay: mDisplayId=0\nmHoldScreenWindow="+holder+"\nWINDOW MANAGER WINDOWS (dumpsys window windows)\n";}
 static void bad(String p,String w){eq(RebootScreenGuard.State.UNKNOWN,RebootScreenGuard.evaluate(reply(p),reply(w)).state);}
 public static void main(String[] args)throws Exception{
  String p=power(null),w=window("null");
  eq(RebootScreenGuard.State.CLEAR,RebootScreenGuard.evaluate(reply(p),reply(w)).state);
  for(String level:new String[]{"SCREEN_DIM_WAKE_LOCK","SCREEN_BRIGHT_WAKE_LOCK","FULL_WAKE_LOCK"}){
   eq(RebootScreenGuard.State.HELD,RebootScreenGuard.evaluate(reply(power(level)),reply(w)).state);
   eq(RebootScreenGuard.State.HELD,RebootScreenGuard.evaluate(reply(power(level)),reply("Permission Denial\n")).state);
  }
  for(String level:new String[]{"PARTIAL_WAKE_LOCK","DOZE_WAKE_LOCK","DRAW_WAKE_LOCK","PROXIMITY_SCREEN_OFF_WAKE_LOCK"})eq(RebootScreenGuard.State.CLEAR,RebootScreenGuard.evaluate(reply(power(level)),reply(w)).state);
  eq(RebootScreenGuard.State.HELD,RebootScreenGuard.evaluate(reply(p),reply(window("Window{123abc u0 com.other/video-PIP}"))).state);
  eq(RebootScreenGuard.State.HELD,RebootScreenGuard.evaluate(reply(p),reply(window("Window{123abc u0 com.android.cts.kitsunebihome/Main}"))).state);
  for(String fault:new String[]{"Permission Denial\n","Permission denied\n","SecurityException\n","",p.substring(0,p.length()-1),p.replace("size=0","size=1"),p.replace("Suspend Blockers", "Removed"),p+p,p.replace("POWER MANAGER", "OEM POWER")})bad(fault,w);
  for(String fault:new String[]{"Permission Denial\n","",w.substring(0,w.length()-1),w.replace("mHoldScreenWindow=null\n", ""),w.replace("mDisplayId=0","mDisplayId=bad"),w.replace("mHoldScreenWindow=null","mHoldScreenWindow=bad"),w.replace("mHoldScreenWindow=null","mHoldScreenWindow=null\nmHoldScreenWindow=null"),w+w})bad(p,fault);
  bad(power("OEM_WAKE_LOCK"),w);bad(p,"mScreenOn=true\nmInteractive=true\n");
  eq(RebootScreenGuard.State.UNKNOWN,RebootScreenGuard.evaluate(new RebootScreenGuard.Reply(p,false),reply(w)).state);
  eq(RebootScreenGuard.State.UNKNOWN,RebootScreenGuard.evaluate(reply(p),new RebootScreenGuard.Reply(w,false)).state);
  String multi=w.replace("WINDOW MANAGER WINDOWS", "Display: mDisplayId=4\nmHoldScreenWindow=Window{b u0 org.other/PIP}\nWINDOW MANAGER WINDOWS");
  eq(RebootScreenGuard.State.HELD,RebootScreenGuard.evaluate(reply(p),reply(multi)).state);
  ByteArrayOutputStream data=new ByteArrayOutputStream();data.write(1);byte[] text=p.getBytes("UTF-8");int n=text.length;for(int i=0;i<4;i++)data.write((n >>> (i*8)) & 255);data.write(text);data.write(new byte[]{3,1,0,0,0,0});
  eq(p,RebootScreenGuard.readShellV2(new ByteArrayInputStream(data.toByteArray())).output);
  for(byte[] frame:new byte[][]{new byte[]{1,-1,-1,-1,127},new byte[]{2,1,0,0,0,65},new byte[]{3,2,0,0,0,0,0},new byte[]{1,1,0,0,0},new byte[]{0,0,0,0,0}}){checks++;try{RebootScreenGuard.readShellV2(new ByteArrayInputStream(frame));throw new AssertionError("accepted malformed frame");}catch(IOException expected){}}
  checks++;try{RebootScreenGuard.decode(new byte[]{(byte)0xc3,0x28});throw new AssertionError();}catch(IOException expected){}
  final long[] now={0};final boolean[] closed={false};
  RebootScreenGuard.Transport slow=new RebootScreenGuard.Transport(){public boolean allowed(){return true;}public RebootScreenGuard.Reply read(RebootScreenGuard.Command c,long remaining){now[0]+=4500;return reply(power(null));}public void close(){closed[0]=true;}};
  eq(RebootScreenGuard.State.UNKNOWN,RebootScreenGuard.sample(slow,new RebootScreenGuard.Clock(){public long now(){return now[0];}}).state);eq(true,closed[0]);
  System.out.println("PASS "+checks+" pure screen guard checks");
 }
}'''
with tempfile.TemporaryDirectory(prefix='reboot-screen-guard-') as td:
    work=Path(td); pkg=work/'com/android/cts/kitsunebihome';pkg.mkdir(parents=True)
    (pkg/source.name).write_text(source.read_text())
    (pkg/'RebootScreenGuardTest.java').write_text(test)
    subprocess.run(['javac','--release','8']+[str(p) for p in pkg.glob('*.java')],check=True)
    subprocess.run(['java','-Xmx128m','-cp',td,'com.android.cts.kitsunebihome.RebootScreenGuardTest'],check=True)
