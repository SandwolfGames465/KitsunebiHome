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
  StreamFormat f=new StreamFormat();
  chk(!FormatMetadata.applyLayout(f,1920,1088,1920,1080)&&f.height==1080,"valid layout");
  chk(!FormatMetadata.applyLayout(f,0,0,0,0)&&f.width==0&&f.height==0&&f.video().isEmpty(),"zero layout clears");
  chk(!FormatMetadata.applyLayout(f,640,480,0,0)&&f.video().equals("[SD]"),"valid again");
  chk(FormatMetadata.applyLayout(f,1280,720,0,0),"tier change after reacquire");
  chk(!FormatMetadata.applyAudio(f,t,3)&&f.audioLabel.equals("AAC Stereo"),"known audio");
  chk(FormatMetadata.applyAudio(f,t,7)&&f.audioLabel.equals("AC3 5.1"),"selected change");
  chk(FormatMetadata.applyAudio(f,t,9)&&f.audioLabel.isEmpty(),"unmatched clears");
  chk(!FormatMetadata.applyAudio(f,null,9)&&f.audioLabel.isEmpty(),"unavailable stays unknown");
  chk(!FormatMetadata.applyAudio(f,t,3)&&f.audioLabel.equals("AAC Stereo"),"known after unknown, no popup");
  chk(FormatMetadata.applyAudio(f,new IMedia.Track[0],3)&&f.audioLabel.isEmpty(),"empty tracks clear");
  IMedia.AudioTrack adts=new IMedia.AudioTrack("ADTS","",0x53544441,1,0,0,0,"","",2,48000);
  chk(!FormatMetadata.applyAudio(f,new IMedia.Track[]{adts},1)&&f.audioLabel.equals("AAC Stereo"),"exact probe selected ADTS ES recognized");
  chk(FormatMetadata.applyAudio(f,new IMedia.Track[]{adts},7)&&f.audioLabel.isEmpty(),"ADTS unmatched selection still clears");
  IMedia.VideoTrack v=new IMedia.VideoTrack("generic","avc1",0,7,0,0,0,"","",1080,1920,1,1,30,1,0,0);
  chk(FormatMetadata.selectedVideo(new IMedia.Track[]{a1,v},7)==v,"unique selected video");
  chk(FormatMetadata.selectedVideo(new IMedia.Track[]{v,v},7)==null,"duplicate is unavailable");
  chk(FormatMetadata.selectedVideo(new IMedia.Track[]{v},99)==null,"no sole-video guess");
  chk(FormatMetadata.videoLabel(v).equals("H.264 / AVC"),"original codec fallback");
  chk(StreamFormat.video(0x63766568,"generic",null).equals("H.265 / HEVC"),"little endian fourcc");
  System.out.println("format metadata checks pass"); } }
'''
pathlib.Path(d,"FmHarness.java").write_text(h)
cp=str(repo/"libs/classes.jar")+":"+str(repo/"sdk/android-36/android.jar")
r=subprocess.run(["javac","-nowarn","--release","8","-cp",cp,"-d",d,d+"/FmHarness.java",str(src/"FormatMetadata.java"),str(src/"StreamFormat.java")],capture_output=True,text=True)
print(r.stderr[-1500:]); assert r.returncode==0
subprocess.run(["java","-cp",d+":"+cp,"com.android.cts.kitsunebihome.FmHarness"],check=True)
