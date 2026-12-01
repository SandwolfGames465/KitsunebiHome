package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,30},manifest=Config.NONE,shadows={VlcFullLogsRobolectricTest.Native.class,VlcFullLogsRobolectricTest.Post.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class VlcFullLogsRobolectricTest {
  VlcFullLogs logs;
  static final ArrayDeque<byte[]> rows=new ArrayDeque<>();
  static final ArrayList<byte[]> posts=new ArrayList<>();
  @Implements(PlayerLog.class) public static class Native {
    @Implementation protected static byte[] fullDrain(long session){return rows.poll();}
    @Implementation protected static void fullConfigure(long session,long until){}
    @Implementation protected static void fullEvent(boolean tune,String value){}
  }
  @Implements(PerformanceReportPost.class) public static class Post {
    @Implementation protected static boolean sendLog(String endpoint,byte[] body,long timeout){
      assertTrue(timeout>0&&timeout<=15000);posts.add(body);return false;
    }
  }
  @Before public void before()throws Exception {
    rows.clear();posts.clear();
    Constructor<VlcFullLogs> c=VlcFullLogs.class.getDeclaredConstructor(Context.class,String.class);c.setAccessible(true);
    logs=c.newInstance(RuntimeEnvironment.getApplication(),"https://invalid.example/");
    set("session",1L);set("deadline",SystemClock.elapsedRealtime()+60_000);
    spool().clear();
  }
  @After public void after()throws Exception {
    ((ExecutorService)get("upload")).shutdownNow();((ExecutorService)get("drain")).shutdownNow();spool().clear();
  }
  Object get(String name)throws Exception{Field f=VlcFullLogs.class.getDeclaredField(name);f.setAccessible(true);return f.get(logs);}
  void set(String name,Object value)throws Exception{Field f=VlcFullLogs.class.getDeclaredField(name);f.setAccessible(true);f.set(logs,value);}
  void call(String name)throws Exception{Method m=VlcFullLogs.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(logs);}
  void finish()throws Exception{Method m=VlcFullLogs.class.getDeclaredMethod("stop",boolean.class);m.setAccessible(true);m.invoke(logs,true);}
  VlcLogSpool spool()throws Exception{return (VlcLogSpool)get("spool");}
  void joined()throws Exception{((ExecutorService)get("upload")).submit(()->{}).get(10,TimeUnit.SECONDS);}
  void row(int tune,int level,String module,String value){rows.add(("1000\n"+tune+"\n"+level+"\n"+module+"\n"+value).getBytes(StandardCharsets.UTF_8));}
  @Test public void fullChunkSealsAndRetriesIdenticalBytes()throws Exception{
    row(1,-1,"player","Tune name=日本語 id=42");
    String payload=new String(new char[8000]).replace('\0','a');
    for(int n=0;n<800;n++)row(1,0,"decoder",payload);
    for(int n=0;n<6;n++)call("collect");
    joined();assertEquals(1,posts.size());assertTrue(posts.get(0).length>=6_000_000);assertTrue(posts.get(0).length<16_000_000);
    String header=new String(posts.get(0),0,512,StandardCharsets.UTF_8);
    assertTrue(header.contains("Sequence=1"));assertTrue(header.contains("日本語"));assertTrue(header.contains("id=42"));
    File saved=spool().claim();assertArrayEquals(posts.get(0),VlcLogSpool.read(saved));spool().release(saved,false);
    Method send=VlcFullLogs.class.getDeclaredMethod("send",boolean.class);send.setAccessible(true);send.invoke(logs,false);joined();
    assertEquals(2,posts.size());assertArrayEquals(posts.get(0),posts.get(1));
  }
  @Test public void stopFlushesShortTailWithRedactionAndNoCaptureDeadline()throws Exception{
    row(1,-1,"player","Tune name=Channel id=42");
    row(1,0,"http","GET https://name:LEAK@host/path?auth=LEAK HTTP/1.1\r\nX-Custom: LEAK");
    row(1,-1,"player","EndReached");row(1,-1,"player","Subscription card shown");
    finish();joined();
    assertEquals(0L,get("deadline"));assertEquals(1,posts.size());
    String body=new String(posts.get(0),StandardCharsets.UTF_8);
    assertFalse(body.contains("LEAK"));assertTrue(body.contains("EndReached"));assertTrue(body.contains("Subscription card shown"));
    assertTrue(body.contains("final flush=true"));assertTrue(rows.isEmpty());
  }
  @Test public void noNetworkAttemptAfterDeadline()throws Exception{
    row(1,0,"decoder","hello");call("collect");call("seal");set("deadline",0L);
    Method send=VlcFullLogs.class.getDeclaredMethod("send",boolean.class);send.setAccessible(true);send.invoke(logs,false);joined();
    assertEquals(0,posts.size());assertNotNull(spool().claim());
  }
  @Test public void eachTuneGetsOwnSectionAndChunkContinuesMetadata()throws Exception{
    row(1,-1,"player","Tune name=First id=1");row(1,0,"decoder","data");
    call("collect");call("seal");
    row(1,0,"decoder","continuation");row(2,-1,"player","Tune name=Second id=2");
    call("collect");call("seal");
    File f=spool().claim();spool().release(f,true);f=spool().claim();
    String text=new String(VlcLogSpool.read(f),StandardCharsets.UTF_8);
    assertTrue(text.contains("First id=1"));assertTrue(text.contains("Second id=2"));assertTrue(text.contains("Sequence=2"));
  }
  @Test public void stoppedSessionCannotBeReactivatedByStaleConfig()throws Exception{
    set("stoppedSession",1L);set("deadline",0L);
    Method apply=VlcFullLogs.class.getDeclaredMethod("apply",long.class,long.class,boolean.class);apply.setAccessible(true);
    apply.invoke(logs,1L,SystemClock.elapsedRealtime()+10_000,false);
    assertEquals(0L,get("deadline"));assertNull(get("tick"));
  }
}
