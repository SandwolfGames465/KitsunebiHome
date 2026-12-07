package com.android.cts.kitsunebihome;

import android.content.Intent;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;

/** Fresh selected metadata fixtures. Not a device stream or native decoder assertion. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class VideoCodecRobolectricTest {
  ActivityController<PlayerRestartRobolectricTest.Fake> controller;
  PlayerRestartRobolectricTest.Fake p;
  static int cc(String s){return s.charAt(0)|(s.charAt(1)<<8)|(s.charAt(2)<<16)|(s.charAt(3)<<24);}
  static IMedia.VideoTrack video(int id,String codec,String original,int fourcc){return new IMedia.VideoTrack(codec,original,fourcc,id,0,0,0,"","",1080,1920,1,1,30,1,0,0);}
  static IMedia.AudioTrack audio(int id){return new IMedia.AudioTrack("aac","",0,id,0,0,0,"","",2,48000);}
  PlayerRestartRobolectricTest.Fake player() throws Exception {
    Intent i=new Intent().putExtra("uris",new String[]{"http://host.invalid/a"}).putExtra("titles",new String[]{"One"}).putExtra("live",true);
    controller=Robolectric.buildActivity(PlayerRestartRobolectricTest.Fake.class,i).create();p=controller.get();
    p.mp=PlayerRestartRobolectricTest.withoutConstructor(MediaPlayer.class);p.active=true;p.pendingTune=false;return p;
  }
  PlayerSnapshot snapshot(int selected,IMedia.Track... tracks){PlayerSnapshot s=new PlayerSnapshot();s.video=selected;s.tracks=tracks;return s;}
  String label(){return p.signalInput().videoCodec;}
  @After public void close(){if(p!=null){p.mp=null;p.release.countDown();p.initRelease.countDown();p.hardExit();if(p.netMonitor!=null)p.netMonitor.dispose();}if(controller!=null)controller.destroy();PlayerActivity.current=null;}
  @Test public void choosesSelectedVideoNotFirstOrAudio(){IMedia.VideoTrack a=video(3,"h264","",0),b=video(7,"hevc","",0);assertSame(b,FormatMetadata.selectedVideo(new IMedia.Track[]{a,audio(2),null,b},7));}
  @Test public void absentNegativeAndMissingNeverGuess(){IMedia.Track[] a={video(3,"h264","",0)};assertNull(FormatMetadata.selectedVideo(null,3));assertNull(FormatMetadata.selectedVideo(a,-1));assertNull(FormatMetadata.selectedVideo(a,99));assertEquals("",FormatMetadata.videoLabel(null));}
  @Test public void duplicateVideoIdsAreAmbiguousInEitherOrder(){IMedia.VideoTrack a=video(3,"h264","",0),b=video(3,"hevc","",0);assertNull(FormatMetadata.selectedVideo(new IMedia.Track[]{a,b},3));assertNull(FormatMetadata.selectedVideo(new IMedia.Track[]{b,a},3));}
  @Test public void duplicateDifferentTypeAndRepeatedObjectAreAmbiguous(){IMedia.VideoTrack a=video(3,"h264","",0);assertNull(FormatMetadata.selectedVideo(new IMedia.Track[]{a,audio(3)},3));assertNull(FormatMetadata.selectedVideo(new IMedia.Track[]{audio(3),a},3));assertNull(FormatMetadata.selectedVideo(new IMedia.Track[]{a,a},3));}
  @Test public void printableLittleEndianFourccBeatsGenericDescription(){assertEquals("H.264 / AVC",StreamFormat.video(cc("h264"),"generic video",""));assertEquals("H.265 / HEVC",StreamFormat.video(cc("hevc"),"h264",""));}
  @Test public void codecFallbackWhenFourccZeroInvalidOrUnknown(){for(int f:new int[]{0,-1,0x01637661,cc("zzzz")})assertEquals("H.265 / HEVC",StreamFormat.video(f,"hvc1",""));}
  @Test public void originalCodecFallback(){assertEquals("VP9",StreamFormat.video(0,"generic video","vp09"));assertEquals("AV1",StreamFormat.video(0,null,"av01"));}
  @Test public void canonicalCommonBroadcastAndWebCodecs(){String[] in={"mpgv","mp2v","mp1v","mp4v","VP80","VP90","av01","theo","WVC1","mjpg","apch"};String[] out={"MPEG-2 Video","MPEG-2 Video","MPEG-1 Video","MPEG-4 Video","VP8","VP9","AV1","Theora","VC-1","MJPEG","ProRes"};for(int i=0;i<in.length;i++)assertEquals(out[i],StreamFormat.video(cc(in[i].length()==4?in[i]:"zzzz"),in[i],""));}
  @Test public void absentOrUnsupportedMetadataStaysUnknown(){for(String x:new String[]{null,"","undf","unknown","1080p","http://secret.invalid","token=secret","h264\nsecret"})assertEquals("",StreamFormat.video(0,x,null));}
  @Test @Config(sdk={21,24}) public void oldApiHelpersUseSameMetadata(){assertEquals("H.264 / AVC",FormatMetadata.videoLabel(video(5,"unknown","",cc("avc1"))));}
  @Test public void signalInputUsesFreshSelectedTrackAndFourcc() throws Exception {player();p.applySnapshot(p.generation,snapshot(7,video(3,"h264","",0),video(7,"generic","",cc("hevc"))));assertEquals("H.265 / HEVC",label());assertTrue(SignalInfo.lines(p.signalInput())[1].contains("H.265 / HEVC"));}
  @Test public void switchingCodecThenMissingSelectionClearsOldLabel() throws Exception {player();p.applySnapshot(p.generation,snapshot(7,video(7,"h264","",0)));assertEquals("H.264 / AVC",label());p.applySnapshot(p.generation,snapshot(7,video(7,"vp9","",0)));assertEquals("VP9",label());p.applySnapshot(p.generation,snapshot(-1,video(7,"h264","",0)));assertEquals("",label());assertEquals("Video  Unavailable",SignalInfo.lines(p.signalInput())[1]);}
  @Test public void ambiguousSnapshotCannotShowLastMatchingVideo() throws Exception {player();p.applySnapshot(p.generation,snapshot(7,video(7,"h264","",0),video(7,"hevc","",0)));assertEquals("",label());}
  @Test public void cachedTrackAndDimensionsCannotInventCodec() throws Exception {player();PlayerSnapshot s=snapshot(99,video(7,"h264","",0));s.cachedVideo=video(99,"hevc","",0);p.videoWidth=3840;p.videoHeight=2160;p.applySnapshot(p.generation,s);assertEquals("",label());}
  @Test public void rejectedGenerationCannotOverwriteCurrentCodec() throws Exception {player();p.applySnapshot(p.generation,snapshot(7,video(7,"h264","",0)));p.applySnapshot(p.generation-1,snapshot(7,video(7,"hevc","",0)));assertEquals("H.264 / AVC",label());}
  @Test public void pendingTuneOrDestroyedOrNoPlayerHidesOldCodec() throws Exception {player();p.applySnapshot(p.generation,snapshot(7,video(7,"h264","",0)));p.pendingTune=true;assertEquals("",label());p.pendingTune=false;p.destroyed=true;assertEquals("",label());p.destroyed=false;p.mp=null;assertEquals("",label());}
}
