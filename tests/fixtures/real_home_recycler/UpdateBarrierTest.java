package com.android.cts.kitsunebihome;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE)
public class UpdateBarrierTest {
 File dir;UpdateRebootBarrier a,b;
 @Before public void setup()throws Exception {dir=Files.createTempDirectory("barrier").toFile();a=new UpdateRebootBarrier(dir);b=new UpdateRebootBarrier(dir);}
 @Test public void installBlocksCountdownAcrossReconstructionAndNoSessionIsStillBusy(){
  String t=a.reserveInstall("adb","org.example.app",4);assertNotNull(t);
  assertNull(b.reserveCountdown());assertEquals(UpdateRebootBarrier.Kind.INSTALL,b.read().kind);
  assertEquals(-1,b.read().session);assertNull(b.reserveInstall("app","org.example.other",2));
  assertFalse(b.finishInstall("wrong"));assertFalse(b.cancelCountdown(t));
  assertTrue(b.recordSession(t,42));assertEquals(42,a.read().session);
  assertFalse(b.recordSession(t,43));assertTrue(b.finishInstall(t));assertFalse(a.finishInstall(t));assertFalse(a.read().busy());
 }
 @Test public void fullSnapshotReleaseRejectsStaleSessionAndMismatchedFields(){
  String t=a.reserveInstall("adb","org.example.app",4);
  UpdateRebootBarrier.State before=a.read();assertTrue(a.recordSession(t,42));
  assertFalse(a.finishInstall(before));
  UpdateRebootBarrier.State current=a.read();
  assertFalse(a.finishInstall(new UpdateRebootBarrier.State(current.kind,t,"root",current.packageName,4,42)));
  assertFalse(a.finishInstall(new UpdateRebootBarrier.State(current.kind,t,"adb","org.example.other",4,42)));
  assertFalse(a.finishInstall(new UpdateRebootBarrier.State(current.kind,t,"adb",current.packageName,5,42)));
  assertTrue(a.finishInstall(current));assertFalse(a.finishInstall(current));
 }
 @Test public void countdownExcludesInstallUntilMatchingCancellation(){
  String t=a.reserveCountdown();assertNotNull(t);assertTrue(b.ownsCountdown(t));
  assertNull(b.reserveInstall("root","org.example.app",1));assertFalse(b.cancelCountdown("wrong"));
  assertFalse(b.recordSession(t,2));assertTrue(b.cancelCountdown(t));assertNotNull(b.reserveInstall("root","org.example.app",1));
 }
 @Test public void corruptTruncatedAndUnknownSchemaNeverAppearIdle()throws Exception {
  for(String text:new String[]{"", "schema=1\nkind=INSTALL\n", "schema=2\nkind=IDLE\n", "schema=1\nkind=BOGUS\n"}) {
   try(FileOutputStream out=new FileOutputStream(new File(dir,"update-reboot.state"))){out.write(text.getBytes("UTF-8"));}
   assertTrue(a.read().busy());assertNull(a.reserveCountdown());assertNull(a.reserveInstall("adb","org.example.app",1));
  }
 }
 @Test public void atomicBackupIsRecoveredNotTreatedIdle()throws Exception {
  String t=a.reserveInstall("adb","org.example.app",3);
  assertTrue(new File(dir,"update-reboot.state").renameTo(new File(dir,"update-reboot.state.bak")));
  assertEquals(t,b.read().token);assertNull(b.reserveCountdown());
 }
 @Test public void competingOwnersExactlyOneWins()throws Exception {
  ExecutorService pool=Executors.newFixedThreadPool(8);List<Future<String>> fs=new ArrayList<>();
  try {
   for(int i=0;i<32;i++)fs.add(pool.submit(new Callable<String>(){public String call(){return new UpdateRebootBarrier(dir).reserveCountdown();}}));
   int winners=0;for(Future<String> f:fs)if(f.get()!=null)winners++;assertEquals(1,winners);
  }finally{pool.shutdownNow();}
 }
 @Test public void actualOtherProcessFileLockSerializesReservation()throws Exception {
  File lock=new File(dir,"update-reboot.lock");
  Process child=new ProcessBuilder("python3","-c","import fcntl,sys; f=open(sys.argv[1],'a+'); fcntl.lockf(f,fcntl.LOCK_EX); print('locked',flush=True); sys.stdin.read()",lock.getPath()).start();
  ExecutorService pool=Executors.newSingleThreadExecutor();
  try {
   assertEquals("locked",new BufferedReader(new InputStreamReader(child.getInputStream())).readLine());
   long start=System.nanoTime();
   assertNull(a.reserveCountdown());assertTrue(b.read().busy());
   assertNull(a.reserveInstall("adb","org.example.app",1));
   assertTrue("contention must not wait for other process",System.nanoTime()-start<TimeUnit.SECONDS.toNanos(1));
   child.getOutputStream().close();assertEquals(0,child.waitFor());
   String token=a.reserveCountdown();assertNotNull(token);assertEquals(token,b.read().token);
  }finally{child.destroy();pool.shutdownNow();}
 }
 @Test public void overlappingSameJvmLockFailsClosedWithoutMonitorWaiting()throws Exception {
  try(RandomAccessFile f=new RandomAccessFile(new File(dir,"update-reboot.lock"),"rw"); java.nio.channels.FileLock held=f.getChannel().lock()) {
   long start=System.nanoTime();assertTrue(a.read().busy());assertNull(b.reserveCountdown());
   assertNull(a.reserveInstall("app","org.example.app",2));assertFalse(a.recordSession("x",2));
   assertFalse(a.cancelCountdown("x"));
   assertTrue(System.nanoTime()-start<TimeUnit.SECONDS.toNanos(1));
  }
  assertNotNull(a.reserveCountdown());
 }
 @Test public void localContentionCannotDropProcessWideOsLock()throws Exception {
  java.lang.reflect.Field field=UpdateRebootBarrier.class.getDeclaredField("JVM_GATE");field.setAccessible(true);
  java.util.concurrent.locks.ReentrantLock gate=(java.util.concurrent.locks.ReentrantLock)field.get(null);
  File lock=new File(dir,"update-reboot.lock");
  ExecutorService pool=Executors.newSingleThreadExecutor();
  gate.lock();
  try(RandomAccessFile fd=new RandomAccessFile(lock,"rw");java.nio.channels.FileLock held=fd.getChannel().lock()) {
   Future<Boolean> contender=pool.submit(new Callable<Boolean>(){public Boolean call(){
    return a.read().busy() && b.reserveCountdown()==null && a.reserveInstall("app","org.example.app",2)==null
      && !b.recordSession("x",2) && !a.finishInstall("x") && !b.cancelCountdown("x");
   }});
   assertTrue(contender.get(1,TimeUnit.SECONDS));
   // Reentrant callers must also fail before opening another descriptor.
   assertTrue(a.read().busy());assertNull(a.reserveCountdown());
   Process probe=new ProcessBuilder("python3","-c",
    "import fcntl,sys\nwith open(sys.argv[1],'a+') as f:\n try:\n  fcntl.lockf(f,fcntl.LOCK_EX|fcntl.LOCK_NB)\n  print('UNSAFE')\n except BlockingIOError:\n  print('held')",lock.getPath()).start();
   String output=new BufferedReader(new InputStreamReader(probe.getInputStream())).readLine();
   assertEquals(0,probe.waitFor());assertEquals("held",output);
  }finally{gate.unlock();pool.shutdownNow();}
  assertNotNull(a.reserveCountdown());
 }
 @Test public void invalidRequestsCannotReserve(){
  assertNull(a.reserveInstall("shell injected","org.example.app",1));assertNull(a.reserveInstall("adb","invalid",1));
  assertNull(a.reserveInstall("app","org.example.app",-1));assertFalse(a.recordSession("x",-1));assertFalse(a.read().busy());
 }
}
