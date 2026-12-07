package com.android.cts.kitsunebihome;
import android.content.*;
import android.os.Bundle;
import android.os.Parcel;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,28},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerPlaylistRobolectricTest {
  Context app;
  File dir;
  static <T> T io(Callable<T> job) throws Exception {
    FutureTask<T> task=new FutureTask<T>(job);Thread t=new Thread(task,"test-playlist-io");t.setDaemon(true);t.start();
    try{return task.get(20,TimeUnit.SECONDS);}catch(ExecutionException e){Throwable cause=e.getCause();if(cause instanceof Exception)throw(Exception)cause;throw new AssertionError(cause);}
  }
  @Before public void setup(){app=RuntimeEnvironment.getApplication();dir=new File(app.getFilesDir(),"player_playlists");}
  LiveData.Channel channel(int n){
    LiveData.Channel c=new LiveData.Channel();c.id="duplicate";c.name="Station "+n;c.url="https://example.invalid/"+n;
    c.number="N"+n;c.logo="logo"+n;c.group="Group";c.tvgId="epg-"+n;c.slot=n%3;
    c.userAgent="UA"+n;c.referrer="https://example.invalid/";c.headers.put("Authorization","private-"+n);c.headers.put("X-Fixture","private-"+n);
    c.options.put("http-user-agent","option"+n);c.properties.put("inputstream.adaptive.license_key","license"+n);
    c.warning="warning"+n;c.playlistSource="source"+n;c.guideConfiguration="guide"+n;return c;
  }
  PlayerPlaylist.Data data(int count,int selected)throws Exception{
    PlayerPlaylist.Item[] items=new PlayerPlaylist.Item[count];for(int i=0;i<count;i++)items[i]=new PlayerPlaylist.Item(channel(i),"Now "+i);
    return new PlayerPlaylist.Data(items,selected,true,false);
  }
  Intent write(PlayerPlaylist.Data data)throws Exception{return io(()->PlayerPlaylist.write(app,data));}
  PlayerPlaylist.Data read(Intent i)throws Exception{return io(()->PlayerPlaylist.read(app,i));}
  void cancel(Intent i)throws Exception{io(()->{PlayerPlaylist.cancel(app,i);return null;});}
  File snap(Intent i){return new File(dir,i.getStringExtra(PlayerPlaylist.REF)+".snap");}
  int parcel(Intent i){Parcel p=Parcel.obtain();try{i.writeToParcel(p,0);return p.dataSize();}finally{p.recycle();}}
  void rejected(Callable<?> job,String message)throws Exception{
    try{job.call();fail("Should reject "+message);}catch(IOException expected){assertNotNull(expected.getMessage());}
  }
  @Test public void smallAndTenThousandListsHaveConstantBoundedBinderAndSavedState()throws Exception{
    int min=Integer.MAX_VALUE,max=0;
    for(int count:new int[]{500,2500,10000}){
      Intent i=write(data(count,27));assertNull(i.getStringArrayExtra("uris"));assertNull(i.getStringArrayExtra("channel_ids"));
      assertEquals(new HashSet<String>(Arrays.asList(PlayerPlaylist.REF,PlayerPlaylist.SELECTED,PlayerPlaylist.FALLBACK,"index","live","music")),i.getExtras().keySet());
      int bytes=parcel(i);assertTrue(bytes<16384);min=Math.min(min,bytes);max=Math.max(max,bytes);
      PlayerPlaylist.Data restored=read(i);assertEquals(count,restored.items.length);assertEquals(27,restored.index);
      assertEquals("https://example.invalid/26",restored.items[26].channel.url);assertEquals("https://example.invalid/28",restored.items[28].channel.url);
      Bundle state=new Bundle();state.putInt("channel_index",28);state.putInt("previous_index",27);
      Parcel parcel=Parcel.obtain();state.writeToParcel(parcel,0);assertTrue(parcel.dataSize()<1024);parcel.recycle();
    }
    assertEquals("Catalog size has zero effect on intent bytes for the same selected item",min,max);
  }
  @Test public void exactMetadataAndDuplicateIdsSurviveWithoutLiveCache()throws Exception{
    Intent i=write(data(3,2));LiveData.channels.clear();LiveData.progs.clear();
    PlayerPlaylist.Data d=read(i);assertEquals(2,d.index);assertEquals(3,d.items.length);
    for(int x=0;x<3;x++){
      LiveData.Channel c=d.items[x].channel;assertEquals("duplicate",c.id);assertEquals("https://example.invalid/"+x,c.url);
      assertEquals("private-"+x,c.headers.get("Authorization"));assertEquals("option"+x,c.options.get("http-user-agent"));
      assertEquals("license"+x,c.properties.get("inputstream.adaptive.license_key"));assertEquals("UA"+x,c.userAgent);
      assertEquals("source"+x,c.playlistSource);assertEquals("guide"+x,c.guideConfiguration);assertEquals("warning"+x,c.warning);assertEquals(x%3,c.slot);
      assertEquals("Now "+x,d.items[x].subtitle);assertEquals("N"+x,c.number);assertEquals("epg-"+x,c.tvgId);
    }
  }
  @Test public void snapshotIsImmutableAfterOriginalModelMutation()throws Exception{
    LiveData.Channel original=channel(4);PlayerPlaylist.Data d=new PlayerPlaylist.Data(new PlayerPlaylist.Item[]{new PlayerPlaylist.Item(original,"original")},0,true,false);
    original.url="https://changed.invalid/";original.headers.clear();Intent i=write(d);
    assertEquals("https://example.invalid/4",read(i).items[0].channel.url);assertEquals("private-4",read(i).items[0].channel.headers.get("Authorization"));
  }
  @Test public void coldIndependentJvmReadsRealPrivateSnapshotWithoutStaticOrPreferences()throws Exception{
    Intent i=write(data(2500,137));cancel(i);LiveData.channels.clear();LiveData.progs.clear();
    Process child=child("read",dir.getAbsolutePath(),i.getStringExtra(PlayerPlaylist.REF),"137",i.getStringExtra(PlayerPlaylist.SELECTED),"true","false");
    String output=finish(child);assertTrue(output,output.contains("READ 2500 137 "+i.getStringExtra(PlayerPlaylist.SELECTED)));
    assertTrue(output,output.contains("private-137"));
  }
  Process child(String...args)throws Exception{
    String cp=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
    List<String> command=new ArrayList<String>();command.add(new File(System.getProperty("java.home"),"bin/java").toString());
    command.add("-cp");command.add(cp);command.add("com.android.cts.kitsunebihome.PlayerPlaylistProcess");Collections.addAll(command,args);
    ProcessBuilder builder=new ProcessBuilder(command);builder.redirectError(ProcessBuilder.Redirect.INHERIT);return builder.start();
  }
  String finish(Process child)throws Exception{
    assertTrue("Child must finish",child.waitFor(15,TimeUnit.SECONDS));StringBuilder out=new StringBuilder();
    try(BufferedReader in=new BufferedReader(new InputStreamReader(child.getInputStream(),"UTF-8"))){String line;while((line=in.readLine())!=null)out.append(line).append('\n');}
    assertEquals(out.toString(),0,child.exitValue());return out.toString();
  }
  @Test public void ttlCleanupCannotDeleteLiveSenderLeaseEvenAcrossHugeClockJump()throws Exception{
    Intent i=write(data(2,1));File f=snap(i);assertTrue(f.setLastModified(1));
    io(()->{PlayerPlaylist.cleanup(app,System.currentTimeMillis()+PlayerPlaylist.TTL*10);return null;});assertTrue(f.exists());
    assertEquals(1,read(i).index);
    io(()->{PlayerPlaylist.cleanup(app,System.currentTimeMillis()+PlayerPlaylist.TTL*10);return null;});assertFalse(f.exists());
  }
  @Test public void separateProcessLeaseBlocksCleanupAndColdReaderAcknowledges()throws Exception{
    Intent i=write(data(3,1));cancel(i);
    File lease=new File(dir,i.getStringExtra(PlayerPlaylist.REF)+".lease");
    Process child=child("lease",lease.getAbsolutePath());
    try{
      BufferedReader output=new BufferedReader(new InputStreamReader(child.getInputStream(),"UTF-8"));assertEquals("LOCKED",output.readLine());
      assertTrue(snap(i).setLastModified(1));
      io(()->{PlayerPlaylist.cleanup(app,System.currentTimeMillis()+PlayerPlaylist.TTL*10);return null;});assertTrue(snap(i).exists());
      assertEquals(1,read(i).index);
    }finally{child.getOutputStream().write(1);child.getOutputStream().flush();assertTrue(child.waitFor(10,TimeUnit.SECONDS));}
    io(()->{PlayerPlaylist.cleanup(app,System.currentTimeMillis()+PlayerPlaylist.TTL*10);return null;});assertFalse(snap(i).exists());
  }
  @Test public void senderDeathOrCancelledLaunchReleasesLeaseForCleanup()throws Exception{
    Intent i=write(data(1,0));cancel(i);snap(i).setLastModified(1);
    io(()->{PlayerPlaylist.cleanup(app,System.currentTimeMillis());return null;});assertFalse(snap(i).exists());
  }
  @Test public void deletedSnapshotHasUsefulErrorAndBoundedExplicitFallback()throws Exception{
    Intent i=write(data(10,7));assertTrue(snap(i).delete());rejected(()->read(i),"missing snapshot");
    PlayerPlaylist.Data d=PlayerPlaylist.selectedOnly(i);assertEquals(1,d.items.length);assertEquals(0,d.index);
    assertEquals("https://example.invalid/7",d.items[0].channel.url);assertEquals("private-7",d.items[0].channel.headers.get("Authorization"));
    assertTrue(i.getByteArrayExtra(PlayerPlaylist.FALLBACK).length<=PlayerPlaylist.MAX_FALLBACK);
    cancel(i);
  }
  @Test public void staleUnleasedSnapshotIsRejectedRatherThanRetunedById()throws Exception{
    Intent i=write(data(2,1));cancel(i);
    try(RandomAccessFile f=new RandomAccessFile(snap(i),"rw")){f.seek(8);f.writeLong(1);}
    rejected(()->read(i),"expired");
  }
  @Test public void corruptBytesChecksumTruncationAndRetryAreDeterministic()throws Exception{
    Intent i=write(data(3,1));byte[] saved=java.nio.file.Files.readAllBytes(snap(i).toPath());
    try(RandomAccessFile f=new RandomAccessFile(snap(i),"rw")){f.seek(40);f.write(7);}
    rejected(()->read(i),"checksum");java.nio.file.Files.write(snap(i).toPath(),saved);assertEquals(1,read(i).index);assertEquals(1,read(i).index);
    try(RandomAccessFile f=new RandomAccessFile(snap(i),"rw")){f.setLength(62);}rejected(()->read(i),"truncated");
  }
  @Test public void pathTraversalAndMismatchedSelectionNeverResolveFiles()throws Exception{
    Intent i=write(data(3,1));
    for(String bad:new String[]{"../private","/etc/passwd","",i.getStringExtra(PlayerPlaylist.REF).toUpperCase(Locale.US)}){
      Intent broken=new Intent(i).putExtra(PlayerPlaylist.REF,bad);rejected(()->read(broken),"reference");
    }
    rejected(()->read(new Intent(i).putExtra("index",2)),"index mismatch");
    rejected(()->read(new Intent(i).putExtra(PlayerPlaylist.SELECTED,"000")),"selected id mismatch");
    rejected(()->read(new Intent(i).putExtra("live",false)),"mode mismatch");
    assertEquals(1,read(i).index);
  }
  @Test public void invalidFallbackNeverTruncatesUrlHeadersOrSilentlyChangesSelection()throws Exception{
    Intent i=write(data(2,1));
    rejected(()->PlayerPlaylist.selectedOnly(new Intent(i).putExtra(PlayerPlaylist.FALLBACK,new byte[PlayerPlaylist.MAX_FALLBACK+1])),"size");
    rejected(()->PlayerPlaylist.selectedOnly(new Intent(i).putExtra(PlayerPlaylist.SELECTED,"wrong")),"selection");
    rejected(()->PlayerPlaylist.selectedOnly(new Intent(i).putExtra("index",-1)),"index");
    cancel(i);
  }
  @Test public void veryLargeSelectedMetadataDisablesFallbackButNotValidSnapshot()throws Exception{
    LiveData.Channel c=channel(1);char[] chars=new char[20000];Arrays.fill(chars,'x');c.headers.put("Authorization",new String(chars));
    Intent i=write(new PlayerPlaylist.Data(new PlayerPlaylist.Item[]{new PlayerPlaylist.Item(c,"")},0,true,false));
    assertNull(i.getByteArrayExtra(PlayerPlaylist.FALLBACK));assertTrue(parcel(i)<2048);assertEquals(20000,read(i).items[0].channel.headers.get("Authorization").length());
  }
  @Test public void malformedCountCannotAllocateAnUnboundedArray()throws Exception{
    Intent i=write(data(1,0));try(RandomAccessFile f=new RandomAccessFile(snap(i),"rw")){f.seek(22);f.writeInt(Integer.MAX_VALUE);}
    rejected(()->read(i),"entry count");cancel(i);
  }
  @Test public void parallelLaunchesHaveIndependentSnapshotsAndSelections()throws Exception{
    ExecutorService executor=Executors.newFixedThreadPool(6);
    try{
      List<Future<Intent>> futures=new ArrayList<Future<Intent>>();
      for(int i=0;i<12;i++){final int n=i;futures.add(executor.submit(()->PlayerPlaylist.write(app,data(100,n))));}
      Set<String> refs=new HashSet<String>();
      for(int i=0;i<futures.size();i++){Intent launch=futures.get(i).get(20,TimeUnit.SECONDS);assertTrue(refs.add(launch.getStringExtra(PlayerPlaylist.REF)));assertEquals(i,read(launch).index);}
    }finally{executor.shutdownNow();}
  }
  @Test public void staleTempFilesAreRemovedOnlyUnderWriterLock()throws Exception{
    dir.mkdirs();File stale=new File(dir,"abandoned.tmp");try(FileOutputStream out=new FileOutputStream(stale)){out.write(1);}
    Intent i=write(data(1,0));assertFalse(stale.exists());assertEquals(1,read(i).items.length);
  }
  @Test public void diskIoCannotRunOnUiThread()throws Exception{
    rejected(()->PlayerPlaylist.write(app,data(1,0)),"main thread");rejected(()->{PlayerPlaylist.cleanup(app,0);return null;},"main cleanup");
  }
  @Test public void invalidIndexEmptyUrlAndInvalidOptionCountsFailWithoutPartialSnapshot()throws Exception{
    rejected(()->data(2,2),"index");
    LiveData.Channel c=channel(1);c.url="";final LiveData.Channel empty=c;rejected(()->write(new PlayerPlaylist.Data(new PlayerPlaylist.Item[]{new PlayerPlaylist.Item(empty,"")},0,true,false)),"empty URL");
    c=channel(2);for(int n=0;n<65;n++)c.headers.put("k"+n,"v");
    final LiveData.Channel tooMany=c;rejected(()->write(new PlayerPlaylist.Data(new PlayerPlaylist.Item[]{new PlayerPlaylist.Item(tooMany,"")},0,true,false)),"options");
    File[] files=dir.listFiles();if(files!=null)for(File f:files)assertFalse(f.getName(),f.getName().endsWith(".tmp"));
  }
  @Test public void capacityNeverEvictsPendingHandoffAndAckMakesRoomForRepeatedZapping()throws Exception{
    List<Intent> active=new ArrayList<Intent>();
    try{
      for(int n=0;n<PlayerPlaylist.MAX_FILES;n++)active.add(write(data(1,0)));
      rejected(()->write(data(1,0)),"all snapshots leased");
      for(Intent launch:active)assertTrue("active handoff survives pressure",snap(launch).exists());
      Intent oldest=active.remove(0);assertEquals(0,read(oldest).index);assertTrue(snap(oldest).setLastModified(1));
      Intent next=write(data(1,0));active.add(next);assertFalse("ACKed oldest is evicted at safety bound",snap(oldest).exists());
      for(int n=0;n<5;n++){
        Intent old=active.remove(0);read(old);snap(old).setLastModified(1);active.add(write(data(1,0)));assertFalse(snap(old).exists());
      }
      assertEquals(PlayerPlaylist.MAX_FILES,Arrays.stream(dir.listFiles()).filter(f->f.getName().endsWith(".snap")).count());
    }finally{for(Intent launch:active)cancel(launch);}
  }
  @Test public void totalByteAdmissionStreamsAndEvictsOnlyUnleasedFiles()throws Exception{
    Intent active=write(data(2,1));
    for(int n=0;n<4;n++){
      File f=new File(dir,UUID.randomUUID().toString().replace("-","")+".snap");
      try(RandomAccessFile sparse=new RandomAccessFile(f,"rw")){sparse.setLength(PlayerPlaylist.MAX_BYTES);}
      f.setLastModified(System.currentTimeMillis()-10000+n);
    }
    Intent next=write(data(1,0));long total=0;for(File f:dir.listFiles())if(f.getName().endsWith(".snap"))total+=f.length();
    assertTrue(total<=PlayerPlaylist.MAX_TOTAL);assertTrue(snap(active).exists());assertEquals(1,read(active).index);assertEquals(0,read(next).index);
  }

}
