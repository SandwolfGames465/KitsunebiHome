package com.android.cts.kitsunebihome;
import android.content.*;
import android.app.*;
import android.os.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.robolectric.shadow.api.Shadow;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.app.PendingIntent;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowPackageManager;

/** No real PackageInstaller backend is invoked. Real crypto fixtures live in apk_trust_test.py. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE)
public class UpdaterInstallerTest {
 Context context;UpdaterInstaller engine;byte[][] signers={{1,2,3}};
 @Before public void setup()throws Exception {
  context=RuntimeEnvironment.getApplication();
  delete(context.getNoBackupFilesDir());context.getNoBackupFilesDir().mkdirs();
  // Existing installer tests model an upgraded installation, not unanswered fresh setup.
  context.getSharedPreferences("backend_setup",0).edit().clear().commit();
  context.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();
  engine=new UpdaterInstaller(context);
  PackageInfo p=new PackageInfo();p.packageName="org.example.target";p.versionCode=1;
  p.applicationInfo=new ApplicationInfo();p.applicationInfo.packageName=p.packageName;
  p.signatures=new Signature[]{new Signature(signers[0])};
  installTarget(p);setInstaller("org.example.store");
 }
 void installTarget(PackageInfo p) {
  if(Build.VERSION.SDK_INT>=28) {
   p.signingInfo=Shadow.newInstanceOf(SigningInfo.class);
   Shadows.shadowOf(p.signingInfo).setSignatures(p.signatures);
   Shadows.shadowOf(p.signingInfo).setPastSigningCertificates(new Signature[]{new Signature(new byte[]{8,8})});
  }
  Shadows.shadowOf(context.getPackageManager()).installPackage(p);
 }
 void setInstaller(String owner) {
  if(Build.VERSION.SDK_INT>=30)Shadows.shadowOf(context.getPackageManager()).setInstallSourceInfo("org.example.target",owner,owner);
  else context.getPackageManager().setInstallerPackageName("org.example.target",owner);
 }
 static void delete(File f){if(f.isDirectory())for(File c:f.listFiles())delete(c);f.delete();}
 UpdaterCandidate candidate()throws Exception {
  byte[] bytes="owned bytes".getBytes("UTF-8");File f=File.createTempFile("test-candidate","apk");
  try(FileOutputStream out=new FileOutputStream(f)){out.write(bytes);}
  FileInputStream in=new FileInputStream(f);assertTrue(f.delete());
  Constructor<UpdaterCandidate> c=UpdaterCandidate.class.getDeclaredConstructor(String.class,long.class,long.class,String.class,int.class,byte[][].class,FileInputStream.class);
  c.setAccessible(true);return c.newInstance("org.example.target",2L,(long)bytes.length,
    UpdaterCandidate.hex(MessageDigest.getInstance("SHA-256").digest(bytes)),21,signers,in);
 }
 final class Fake implements UpdaterInstaller.Backend {
  String fail="";boolean abandoned,committed,abandonFails;Runnable afterWrite,duringCommit;
  public int create(UpdaterCandidate c)throws Exception {
   assertTrue(engine.barrier.read().busy());assertEquals(-1,engine.barrier.read().session);
   if(fail.equals("create"))throw new IOException("lost create result");return 42;
  }
  public void write(int id,InputStream in,long size,String hash)throws Exception {
   assertEquals(42,engine.barrier.read().session);
   if(fail.equals("write"))throw new IOException("write failed");
   long n=0;while(in.read()!=-1)n++;assertEquals(size,n);
   if(afterWrite!=null)afterWrite.run();
  }
  public void commit(int id,Intent callback)throws Exception {
   committed=true;assertNotNull(callback.getComponent());
   assertEquals(UpdaterInstallReceiver.class.getName(),callback.getComponent().getClassName());
   if(duringCommit!=null)duringCommit.run();
   if(fail.equals("commit"))throw new IOException("callback timeout");
  }
  public void abandon(int id)throws Exception{abandoned=true;if(abandonFails)throw new IOException("abandon uncertain");}
 }
 Intent result(String token,int session,int status){return UpdaterInstaller.callback(context,token)
   .putExtra(PackageInstaller.EXTRA_SESSION_ID,session).putExtra(PackageInstaller.EXTRA_STATUS,status);}
 @Test public void reservationPrecedesCreateAndSessionPersistedBeforeWrite()throws Exception {
  Fake backend=new Fake();String token=engine.install(candidate(),backend);
  assertTrue(backend.committed);assertFalse(backend.abandoned);assertTrue(engine.barrier.read().busy());
  assertTrue(new UpdaterInstaller(context).barrier.read().busy());
  assertTrue(engine.onResult(result(token,42,PackageInstaller.STATUS_SUCCESS)));assertFalse(engine.barrier.read().busy());
  assertFalse(engine.onResult(result(token,42,PackageInstaller.STATUS_SUCCESS)));
 }
 @Test public void createLostAndCommitLostStayBusy()throws Exception {
  for(String point:new String[]{"create","commit"}){
   delete(context.getNoBackupFilesDir());context.getNoBackupFilesDir().mkdirs();
  // Existing installer tests model an upgraded installation, not unanswered fresh setup.
  context.getSharedPreferences("backend_setup",0).edit().clear().commit();
  context.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();
   Fake backend=new Fake();backend.fail=point;
   try{engine.install(candidate(),backend);fail();}catch(IOException expected){}
   assertTrue(engine.barrier.read().busy());assertFalse(backend.abandoned);assertFalse(engine.reconcile());
  }
 }
 @Test public void confirmedAbandonBeforeCommitCanRelease()throws Exception {
  Fake backend=new Fake();backend.fail="write";
  try{engine.install(candidate(),backend);fail();}catch(IOException expected){}
  assertTrue(backend.abandoned);assertFalse(engine.barrier.read().busy());assertFalse(backend.committed);
 }
 @Test public void wrongNonceSessionActionAndUnknownStatusAreIgnored()throws Exception {
  String token=engine.install(candidate(),new Fake());
  assertFalse(engine.onResult(result("wrong",42,0)));
  assertFalse(engine.onResult(result(token,41,0)));
  assertFalse(engine.onResult(result(token,42,0).setAction("wrong")));
  assertFalse(engine.onResult(result(token,42,Integer.MIN_VALUE)));
  assertFalse(engine.onResult(result(token,42,-2)));assertTrue(engine.barrier.read().busy());
  assertTrue(engine.onResult(result(token,42,PackageInstaller.STATUS_FAILURE_ABORTED)));assertFalse(engine.barrier.read().busy());
 }
 @Test public void pendingUserActionDoesNotRelease()throws Exception {
  String token=engine.install(candidate(),new Fake());
  assertTrue(engine.onResult(result(token,42,PackageInstaller.STATUS_PENDING_USER_ACTION)));
  assertTrue(engine.barrier.read().busy());
 }
 @Test public void exactInstalledVersionAndCurrentSignerAreNotTerminalProof()throws Exception {
  engine.install(candidate(),new Fake());
  PackageInfo p=context.getPackageManager().getPackageInfo("org.example.target",PackageManager.GET_SIGNATURES);
  p.versionCode=2;installTarget(p);
  assertFalse(new UpdaterInstaller(context).reconcile());assertTrue(engine.barrier.read().busy());
  assertNull(engine.barrier.reserveCountdown());
 }
 @Test public void newerVersionOrWrongSignerIsNotSuccessProof()throws Exception {
  engine.install(candidate(),new Fake());
  PackageInfo p=context.getPackageManager().getPackageInfo("org.example.target",PackageManager.GET_SIGNATURES);
  p.versionCode=3;installTarget(p);
  assertFalse(engine.reconcile());
  p.versionCode=2;p.signatures=new Signature[]{new Signature(new byte[]{9})};
  installTarget(p);assertFalse(engine.reconcile());
  assertTrue(engine.barrier.read().busy());
 }
 @Test public void ownedStreamIsSingleUse()throws Exception {
  UpdaterCandidate c=candidate();InputStream in=c.openStream();
  try{c.openStream();fail();}catch(IOException expected){}
  c.close();try{in.read();fail();}catch(IOException expected){}
 }
 @Test public void installedStateIsRecheckedBeforeReservation()throws Exception {
  UpdaterCandidate c=candidate();setInstaller("com.android.vending");
  try{engine.install(c,new Fake());fail();}catch(IOException expected){}
  assertFalse(engine.barrier.read().busy());c.close();
 }
 @Test public void candidateRejectsPlayBeforeReadingNetworkBytes()throws Exception {
  setInstaller("com.android.vending");
  InputStream forbidden=new InputStream(){public int read(){throw new AssertionError("must skip before download");}};
  try{UpdaterCandidate.verify(context,forbidden,"org.example.target",-1,null);fail();}catch(IOException expected){}
 }
 @Test public void candidateHashSizeAndMetadataFailuresFailClosed()throws Exception {
  byte[] bytes="not an APK".getBytes("UTF-8");
  for(long size:new long[]{0,3,200,UpdaterCandidate.MAX_BYTES+1}) {
   try{UpdaterCandidate.verify(context,new ByteArrayInputStream(bytes),"org.example.target",size,null);fail();}catch(IOException expected){}
  }
  try{UpdaterCandidate.verify(context,new ByteArrayInputStream(bytes),"org.example.target",bytes.length,
    "0000000000000000000000000000000000000000000000000000000000000000");fail();}catch(IOException expected){}
 }
 @Test public void mutableExplicitCallbackPendingIntentWithoutInstalling()throws Exception {
  String token="17c2e63e-5b82-44f4-92c5-f10154c45331";
  PendingIntent pending=UpdaterInstaller.pendingCallback(context,42,UpdaterInstaller.callback(context,token));
  org.robolectric.shadows.ShadowPendingIntent shadow=Shadows.shadowOf(pending);
  Intent saved=shadow.getSavedIntent();
  assertEquals(new ComponentName(context,UpdaterInstallReceiver.class),saved.getComponent());
  assertEquals(UpdaterInstaller.ACTION,saved.getAction());assertEquals(token,saved.getData().getLastPathSegment());
  assertEquals(0,shadow.getFlags()&PendingIntent.FLAG_IMMUTABLE);
  if(Build.VERSION.SDK_INT>=31)assertTrue((shadow.getFlags()&PendingIntent.FLAG_MUTABLE)!=0);
 }
 @Test public void malformedUriMissingSessionAndReplayCannotFinishNewInstall()throws Exception {
  String token=engine.install(candidate(),new Fake());
  assertFalse(engine.onResult(result(token,42,0).setData(Uri.parse("wrong://result/"+token))));
  assertFalse(engine.onResult(result(token,42,0).setData(Uri.parse("kitsunebi-update://evil/"+token))));
  assertFalse(engine.onResult(result(token,42,0).setData(Uri.parse("kitsunebi-update://result/"+token+"/extra"))));
  Intent missing=result(token,42,0);missing.removeExtra(PackageInstaller.EXTRA_SESSION_ID);assertFalse(engine.onResult(missing));
  assertTrue(engine.onResult(result(token,42,PackageInstaller.STATUS_FAILURE)));
  String next=engine.install(candidate(),new Fake());assertNotEquals(token,next);
  assertFalse(engine.onResult(result(token,42,0)));assertTrue(engine.barrier.read().busy());
 }
 @Test public void playChangeBeforeCommitAbandonsWithoutCommitting()throws Exception {
  Fake backend=new Fake();backend.afterWrite=new Runnable(){public void run(){setInstaller("com.android.vending");}};
  try{engine.install(candidate(),backend);fail();}catch(IOException expected){}
  assertTrue(backend.abandoned);assertFalse(backend.committed);assertFalse(engine.barrier.read().busy());
 }
 @Test public void signerChangeBeforeCommitAbandonsWithoutCommitting()throws Exception {
  Fake backend=new Fake();backend.afterWrite=new Runnable(){public void run(){
   try {
    PackageInfo p=context.getPackageManager().getPackageInfo("org.example.target",PackageManager.GET_SIGNATURES);
    p.signatures=new Signature[]{new Signature(new byte[]{7})};installTarget(p);
   }catch(Exception e){throw new AssertionError(e);}
  }};
  try{engine.install(candidate(),backend);fail();}catch(IOException expected){}
  assertTrue(backend.abandoned);assertFalse(backend.committed);assertFalse(engine.barrier.read().busy());
 }
 @Test public void failedAbandonRetainsReservation()throws Exception {
  Fake backend=new Fake();backend.fail="write";backend.abandonFails=true;
  try{engine.install(candidate(),backend);fail();}catch(IOException expected){}
  assertTrue(backend.abandoned);assertTrue(engine.barrier.read().busy());assertFalse(backend.committed);
 }
 @Test public void oversizedJournalAndPlayReconciliationStayBusy()throws Exception {
  String token=engine.install(candidate(),new Fake());
  PackageInfo p=context.getPackageManager().getPackageInfo("org.example.target",PackageManager.GET_SIGNATURES);
  p.versionCode=2;installTarget(p);setInstaller("com.android.vending");
  assertFalse(engine.reconcile());setInstaller("org.example.store");
  File journal=new File(context.getNoBackupFilesDir(),"updater-install-"+token+".state");
  try(FileOutputStream out=new FileOutputStream(journal,true)){out.write(new byte[4097]);}
  assertFalse(engine.reconcile());assertTrue(engine.barrier.read().busy());
 }
 @Test public void watchdogAndWorkerFinishExactlyOnceAndDoNotReleaseBarrier()throws Exception {
  engine.install(candidate(),new Fake());
  AtomicInteger calls=new AtomicInteger();
  UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),new Runnable(){public void run(){calls.incrementAndGet();}});
  gate.arm();Shadows.shadowOf(Looper.getMainLooper()).idleFor(8,TimeUnit.SECONDS);
  assertEquals(1,calls.get());assertTrue(gate.isFinished());gate.finish();gate.run();assertEquals(1,calls.get());
  assertTrue(engine.barrier.read().busy());
 }
 @Test public void earlyWorkerFinishRemovesWatchdog() {
  AtomicInteger calls=new AtomicInteger();
  UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),new Runnable(){public void run(){calls.incrementAndGet();}});
  gate.arm();gate.finish();Shadows.shadowOf(Looper.getMainLooper()).idleFor(9,TimeUnit.SECONDS);assertEquals(1,calls.get());
 }
 @Test public void onlyAllowlistedSystemInstallerGetsApprovalNotification()throws Exception {
  String token=engine.install(candidate(),new Fake());
  NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
  Intent approval=new Intent("test.approval");
  ResolveInfo resolve=new ResolveInfo();resolve.activityInfo=new ActivityInfo();
  resolve.activityInfo.name="Approval";resolve.activityInfo.packageName="com.android.packageinstaller";
  resolve.activityInfo.applicationInfo=new ApplicationInfo();resolve.activityInfo.applicationInfo.flags=ApplicationInfo.FLAG_SYSTEM;
  resolve.activityInfo.applicationInfo.packageName="com.android.packageinstaller";
  Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(approval,resolve);
  assertTrue(engine.onResult(result(token,42,PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT,approval)));
  Notification note=Shadows.shadowOf(nm).getNotification(42);assertNotNull(note);
  Intent action=Shadows.shadowOf(note.contentIntent).getSavedIntent();
  assertEquals("com.android.packageinstaller",action.getComponent().getPackageName());
  nm.cancel(42);
  Shadows.shadowOf(context.getPackageManager()).removeResolveInfosForIntent(approval,"com.android.packageinstaller");
  resolve.activityInfo.packageName="org.example.fakeinstaller";
  resolve.activityInfo.applicationInfo.packageName="org.example.fakeinstaller";
  Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(approval,resolve);
  engine.onResult(result(token,42,PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT,approval));
  assertNull(Shadows.shadowOf(nm).getNotification(42));assertTrue(engine.barrier.read().busy());
  Shadows.shadowOf(context.getPackageManager()).removeResolveInfosForIntent(approval,"org.example.fakeinstaller");
  resolve.activityInfo.packageName="com.android.packageinstaller";
  resolve.activityInfo.applicationInfo.packageName="com.android.packageinstaller";
  resolve.activityInfo.applicationInfo.flags=0;
  Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(approval,resolve);
  engine.onResult(result(token,42,PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT,approval));
  assertNull(Shadows.shadowOf(nm).getNotification(42));assertTrue(engine.barrier.read().busy());
 }


 @Test public void callbackRejectsOtherBackendAndDecoratedNonce()throws Exception {
  String token=engine.install(candidate(),new Fake());
  Intent valid=result(token,42,PackageInstaller.STATUS_SUCCESS);
  UpdateRebootBarrier.State state=engine.barrier.read();
  for(String backend:new String[]{"adb","root"}) {
   UpdateRebootBarrier.State other=new UpdateRebootBarrier.State(state.kind,state.token,backend,state.packageName,state.version,state.session);
   assertFalse(UpdaterInstaller.matches(other,valid));
  }
  assertFalse(engine.onResult(new Intent(valid).setData(valid.getData().buildUpon().appendQueryParameter("extra","1").build())));
  assertFalse(engine.onResult(new Intent(valid).setData(valid.getData().buildUpon().fragment("extra").build())));
  assertFalse(engine.onResult(new Intent(valid).setData(valid.getData().buildUpon().appendPath("extra").build())));
  assertTrue(engine.barrier.read().busy());
 }
 @Test public void callbackPendingIntentIsExplicitAndNonceScoped() {
  Intent a=UpdaterInstaller.callback(context,"nonce-a"),b=UpdaterInstaller.callback(context,"nonce-b");
  PendingIntent pa=UpdaterInstaller.pendingCallback(context,42,a);
  PendingIntent pb=UpdaterInstaller.pendingCallback(context,42,b);
  assertNotEquals(pa,pb);
  Intent saved=Shadows.shadowOf(pa).getSavedIntent();
  assertEquals(new ComponentName(context,UpdaterInstallReceiver.class),saved.getComponent());
  assertEquals(UpdaterInstaller.ACTION,saved.getAction());assertEquals(a.getData(),saved.getData());
  try{UpdaterInstaller.pendingCallback(context,42,new Intent(UpdaterInstaller.ACTION));fail();}
  catch(IllegalArgumentException expected){}
 }
 @Test @Config(sdk=31) public void callbackIsMutableOnAndroid31OnlyForPlatformResultExtras() {
  PendingIntent callback=UpdaterInstaller.pendingCallback(context,42,UpdaterInstaller.callback(context,"nonce-31"));
  assertFalse(callback.isImmutable());
  assertNotNull(Shadows.shadowOf(callback).getSavedIntent().getComponent());
 }
 @Test public void finishGateWorkerCompletionCancelsWatchdogExactlyOnce() {
  AtomicInteger calls=new AtomicInteger();
  UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),calls::incrementAndGet);
  gate.arm();gate.finish();gate.finish();
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(9,TimeUnit.SECONDS);
  assertTrue(gate.isFinished());assertEquals(1,calls.get());
 }
 @Test public void watchdogFinishesAtEightSecondsAndLateWorkerCannotFinishTwice() {
  AtomicInteger calls=new AtomicInteger();
  UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),calls::incrementAndGet);
  gate.arm();Shadows.shadowOf(Looper.getMainLooper()).idleFor(7999,TimeUnit.MILLISECONDS);
  assertEquals(0,calls.get());
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.MILLISECONDS);
  assertEquals(1,calls.get());gate.finish();assertEquals(1,calls.get());
 }
 @Test public void simultaneousWorkerAndWatchdogFinishOnlyOnce()throws Exception {
  AtomicInteger calls=new AtomicInteger();CountDownLatch start=new CountDownLatch(1);
  UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),calls::incrementAndGet);
  Thread[] racers=new Thread[8];
  for(int n=0;n<racers.length;n++) {
   racers[n]=new Thread(()->{try{start.await();gate.finish();}catch(InterruptedException e){throw new AssertionError(e);}});
   racers[n].start();
  }
  start.countDown();for(Thread thread:racers)thread.join(2000);
  for(Thread thread:racers)assertFalse(thread.isAlive());
  assertEquals(1,calls.get());
 }
 @Test public void fiveSecondQueuedResultAndExpiredWatchdogDoNotReleaseInstall()throws Exception {
  String token=engine.install(candidate(),new Fake());
  Intent success=result(token,42,PackageInstaller.STATUS_SUCCESS);
  for(long age:new long[]{5000L,5001L,9000L}) {
   AtomicInteger calls=new AtomicInteger();
   UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),calls::incrementAndGet);
   UpdaterInstallReceiver.process(context,success,gate,SystemClock.elapsedRealtime()-age);
   assertTrue(engine.barrier.read().busy());assertEquals(1,calls.get());
  }
  AtomicInteger calls=new AtomicInteger();
  UpdaterInstallReceiver.FinishGate expired=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),calls::incrementAndGet);
  expired.finish();UpdaterInstallReceiver.process(context,success,expired,SystemClock.elapsedRealtime());
  assertTrue(engine.barrier.read().busy());assertEquals(1,calls.get());
 }
 @Test public void freshQueuedResultReleasesAndFinishesBroadcastOnce()throws Exception {
  String token=engine.install(candidate(),new Fake());AtomicInteger calls=new AtomicInteger();
  UpdaterInstallReceiver.FinishGate gate=new UpdaterInstallReceiver.FinishGate(new Handler(Looper.getMainLooper()),calls::incrementAndGet);
  gate.arm();UpdaterInstallReceiver.process(context,result(token,42,PackageInstaller.STATUS_SUCCESS),gate,SystemClock.elapsedRealtime());
  assertFalse(engine.barrier.read().busy());assertEquals(1,calls.get());
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(9,TimeUnit.SECONDS);assertEquals(1,calls.get());
 }
 @Test public void signerEqualityUsesExactCurrentSetNotAnyOverlap()throws Exception {
  assertTrue(UpdaterCandidate.sameSigners(new byte[][]{{1},{2}},new byte[][]{{2},{1}}));
  assertFalse(UpdaterCandidate.sameSigners(new byte[][]{{1},{2}},new byte[][]{{1}}));
  assertFalse(UpdaterCandidate.sameSigners(new byte[][]{{1}},new byte[][]{{1},{2}}));
 }

 @Test public void engineGateRejectsRecursionAndOtherThreadsBeforeOpeningFd()throws Exception {
  UpdaterInstaller.EngineGate gate=UpdaterInstaller.EngineGate.acquire(context);assertNotNull(gate);
  try {
   assertNull(UpdaterInstaller.EngineGate.acquire(context));
   AtomicReference<UpdaterInstaller.EngineGate> other=new AtomicReference<>();
   Thread contender=new Thread(()->other.set(UpdaterInstaller.EngineGate.acquire(context)));
   contender.start();contender.join(2000);assertFalse(contender.isAlive());assertNull(other.get());
   // A competing Java opener/closer must not drop the process's POSIX lock.
   File lock=new File(context.getNoBackupFilesDir(),"updater-barrier/app-installer-engine.lock");
   java.lang.Process child=new ProcessBuilder("python3","-c",
     "import fcntl,sys; f=open(sys.argv[1],'r+');\ntry: fcntl.lockf(f,fcntl.LOCK_EX|fcntl.LOCK_NB); print('UNSAFE')\nexcept BlockingIOError: print('held')",lock.getAbsolutePath()).start();
   String result;try(BufferedReader in=new BufferedReader(new InputStreamReader(child.getInputStream()))){result=in.readLine();}
   assertEquals(0,child.waitFor());assertEquals("held",result);
  } finally {gate.close();}
  UpdaterInstaller.EngineGate reacquired=UpdaterInstaller.EngineGate.acquire(context);
  assertNotNull(reacquired);reacquired.close();
 }
 @Test public void externalExactVersionDuringBlockedWriteCannotReconcileOrReboot()throws Exception {
  Fake backend=new Fake();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  backend.afterWrite=()->{entered.countDown();try{release.await();}catch(InterruptedException e){throw new AssertionError(e);}};
  AtomicReference<Throwable> failure=new AtomicReference<>();UpdaterCandidate owned=candidate();
  Thread worker=new Thread(()->{try{engine.install(owned,backend);}catch(Throwable e){failure.set(e);}});
  worker.start();
  try {
   assertTrue(entered.await(5,TimeUnit.SECONDS));
   PackageInfo p=context.getPackageManager().getPackageInfo("org.example.target",PackageManager.GET_SIGNATURES);
   p.versionCode=2;installTarget(p);
   assertFalse(new UpdaterInstaller(context).reconcile());assertTrue(engine.barrier.read().busy());
   assertNull(engine.barrier.reserveCountdown());assertFalse(backend.committed);
  }finally {release.countDown();worker.join(5000);}
  assertFalse(worker.isAlive());assertTrue(failure.get() instanceof IOException);assertTrue(backend.abandoned);
 }
 @Test public void terminalCallbackDuringCommitWaitsUntilEngineUnwinds()throws Exception {
  Fake backend=new Fake();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  backend.duringCommit=()->{entered.countDown();try{release.await();}catch(InterruptedException e){throw new AssertionError(e);}};
  AtomicReference<Throwable> failure=new AtomicReference<>();UpdaterCandidate owned=candidate();
  Thread worker=new Thread(()->{try{engine.install(owned,backend);}catch(Throwable e){failure.set(e);}});
  worker.start();
  try {
   assertTrue(entered.await(5,TimeUnit.SECONDS));UpdateRebootBarrier.State state=engine.barrier.read();
   assertTrue(engine.onResult(result(state.token,42,PackageInstaller.STATUS_SUCCESS)));
   assertTrue(engine.barrier.read().busy());assertFalse(new UpdaterInstaller(context).reconcile());
   assertNull(engine.barrier.reserveCountdown());
  }finally {release.countDown();worker.join(5000);}
  assertFalse(worker.isAlive());assertNull(failure.get());assertFalse(engine.barrier.read().busy());
 }
 @Test public void durableAuthenticatedProofSurvivesCallbackGateContention()throws Exception {
  String token=engine.install(candidate(),new Fake());
  UpdaterInstaller.EngineGate gate=UpdaterInstaller.EngineGate.acquire(context);assertNotNull(gate);
  try {
   assertTrue(engine.onResult(result(token,42,PackageInstaller.STATUS_FAILURE)));
   assertTrue(engine.barrier.read().busy());assertFalse(engine.reconcile());
  }finally {gate.close();}
  assertTrue(new UpdaterInstaller(context).reconcile());assertFalse(engine.barrier.read().busy());
 }

 @Test public void missingPlatformSessionAndExactInstalledTargetRemainUnknown()throws Exception {
  engine.install(candidate(),new Fake());
  assertNull(context.getPackageManager().getPackageInstaller().getSessionInfo(42));
  PackageInfo p=context.getPackageManager().getPackageInfo("org.example.target",PackageManager.GET_SIGNATURES);
  p.versionCode=2;installTarget(p);
  assertFalse(new UpdaterInstaller(context).reconcile());assertTrue(engine.barrier.read().busy());
  assertNull(engine.barrier.reserveCountdown());
 }
 @Test public void anotherProcessEngineLockDefersWithoutOpeningSession()throws Exception {
  UpdaterInstaller.EngineGate initial=UpdaterInstaller.EngineGate.acquire(context);assertNotNull(initial);initial.close();
  File lock=new File(context.getNoBackupFilesDir(),"updater-barrier/app-installer-engine.lock");
  java.lang.Process child=new ProcessBuilder("python3","-c",
    "import fcntl,sys; f=open(sys.argv[1],'r+'); fcntl.lockf(f,fcntl.LOCK_EX); print('held',flush=True); sys.stdin.readline()",lock.getAbsolutePath()).start();
  try(BufferedReader output=new BufferedReader(new InputStreamReader(child.getInputStream()))) {
   assertEquals("held",output.readLine());
   assertNull(UpdaterInstaller.EngineGate.acquire(context));
   Fake backend=new Fake();
   try{engine.install(candidate(),backend);fail();}catch(IOException expected){}
   assertFalse(backend.committed);assertFalse(engine.barrier.read().busy());
  }finally {child.getOutputStream().write(10);child.getOutputStream().flush();child.getOutputStream().close();child.waitFor();}
  UpdaterInstaller.EngineGate next=UpdaterInstaller.EngineGate.acquire(context);assertNotNull(next);next.close();
 }
}
