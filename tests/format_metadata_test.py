import subprocess,tempfile,pathlib
repo=pathlib.Path(__file__).resolve().parent.parent
src=repo/"src/com/android/cts/kitsunebihome"
d=tempfile.mkdtemp()
h='''package com.android.cts.kitsunebihome;
import org.videolan.libvlc.interfaces.IMedia;
public class FmHarness { static void chk(boolean b,String m){ if(!b) throw new AssertionError(m);}
 public static void main(String[] a) throws Exception {
  IMedia.AudioTrack a1=new IMedia.AudioTrack("mp4a","aac",0,3,0,0,0,"","",2,48000);
  IMedia.AudioTrack a2=new IMedia.AudioTrack("ac-3","ac3",0,7,0,0,0,"","",6,48000);
  IMedia.Track[] t={a1,a2};
  chk(FormatMetadata.selectedAudio(t,7)==a2,"match selected id");
  chk(FormatMetadata.selectedAudio(t,9)==null,"unmatched selected is unknown, no first guess");
  chk(FormatMetadata.selectedAudio(new IMedia.Track[]{a1},9)==null,"no sole-track guess");
  chk(FormatMetadata.selectedAudio(t,-1)==null&&FormatMetadata.selectedAudio(null,3)==null,"none/null");
  int[] s=FormatMetadata.layoutSize(1920,1088,1920,1080); chk(s[0]==1920&&s[1]==1080,"visible dims");
  s=FormatMetadata.layoutSize(1280,720,0,0); chk(s[0]==1280&&s[1]==720,"fallback to full dims");
  s=FormatMetadata.layoutSize(0,720,1,1); chk(s[0]==0&&s[1]==0,"invalid ignored");
  java.lang.reflect.Method m=org.videolan.libvlc.Media.class.getDeclaredMethod("nativeGetTracks");
  chk(m.getReturnType()==IMedia.Track[].class,"nativeGetTracks signature pinned");
  chk(FormatMetadata.freshTracks(null)==null,"null media unavailable");
  System.out.println("format metadata checks pass"); } }
'''
pathlib.Path(d,"FmHarness.java").write_text(h)
cp=str(repo/"libs/classes.jar")+":"+str(repo/"sdk/android-36/android.jar")
r=subprocess.run(["javac","-nowarn","--release","8","-cp",cp,"-d",d,d+"/FmHarness.java",str(src/"FormatMetadata.java")],capture_output=True,text=True)
print(r.stderr[-1500:]); assert r.returncode==0
subprocess.run(["java","-cp",d+":"+cp,"com.android.cts.kitsunebihome.FmHarness"],check=True)
