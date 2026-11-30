package com.android.cts.kitsunebihome;

import android.app.Application;
import android.app.job.JobParameters;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.*;
import java.io.*;
import java.net.*;
import java.security.Principal;
import java.security.cert.Certificate;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.HttpsURLConnection;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real panel dispatcher + real HTTPS pipeline with a latch-controlled fake connection,
 * and the real index pass coordinator + JobService with an injected bounded scan workload. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class SearchSecurityTest {
  Application app;
  final List<ExecutorService> executors=new ArrayList<>();
  final List<SearchIndex> indexes=new ArrayList<>();
  final List<SearchAutocomplete> controllers=new ArrayList<>();
  @Before public void before(){app=RuntimeEnvironment.getApplication();app.deleteDatabase("universal-search.db");app.getSharedPreferences("search",0).edit().clear().commit();}
  @After public void after(){for(SearchAutocomplete c:controllers)c.close();for(ExecutorService e:executors)e.shutdownNow();for(SearchIndex i:indexes)i.close();}
  static void await(CountDownLatch latch)throws Exception{assertTrue("Timed out waiting for fixture",latch.await(5,TimeUnit.SECONDS));}
  ExecutorService serial(){ExecutorService e=Executors.newSingleThreadExecutor();executors.add(e);return e;}
  ThreadPoolExecutor web(){ThreadPoolExecutor e=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(1),new ThreadPoolExecutor.DiscardOldestPolicy());executors.add(e);return e;}
  void drain(ExecutorService worker)throws Exception{worker.submit(()->{}).get(5,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
  static class Connection extends HttpsURLConnection {
    final AtomicInteger calls; final CountDownLatch entered,release;volatile boolean disconnected;
    Connection(URL u,AtomicInteger calls,CountDownLatch entered,CountDownLatch release){super(u);this.calls=calls;this.entered=entered;this.release=release;}
    public int getResponseCode()throws IOException{
      calls.incrementAndGet();if(entered!=null)entered.countDown();
      // Deliberately ignore interruption/disconnect to model an uncooperative late response.
      if(release!=null){long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);boolean done=false;while(!done&&System.nanoTime()<end){try{done=release.await(100,TimeUnit.MILLISECONDS);}catch(InterruptedException ignored){}}if(!done)throw new IOException("Fixture timed out");}
      return 200;
    }
    public InputStream getInputStream(){return new ByteArrayInputStream("[\"mu\",[\"music\"]]".getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    public int getContentLength(){return -1;}
    public void disconnect(){disconnected=true;}
    public boolean usingProxy(){return false;}
    public void connect(){}
    public String getCipherSuite(){return "fixture";}
    public Certificate[] getLocalCertificates(){return null;}
    public Certificate[] getServerCertificates(){return null;}
    public Principal getPeerPrincipal(){return null;}
    public Principal getLocalPrincipal(){return null;}
  }
  SearchAutocomplete controller(ThreadPoolExecutor executor,Executor publish,SearchWeb.Connections connections){
    SharedPreferences prefs=app.getSharedPreferences("search",0);
    SearchAutocomplete c=new SearchAutocomplete(executor,publish,()->prefs.getBoolean("suggestions",false),(q,g,r)->SearchWeb.fetch(q,g,r,connections));controllers.add(c);return c;
  }
  @Test public void optOutWhileQueuedMakesZeroHttpCallsForCapturedSensitiveQueryAndDropsLateResponse()throws Exception{
    SharedPreferences prefs=app.getSharedPreferences("search",0);prefs.edit().putBoolean("suggestions",true).commit();
    ThreadPoolExecutor executor=web();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger http=new AtomicInteger(),sensitiveOpens=new AtomicInteger(),published=new AtomicInteger();AtomicReference<Connection> active=new AtomicReference<>();
    SearchAutocomplete c=controller(executor,r->new Handler(Looper.getMainLooper()).post(r),url->{if(url.toString().contains("sensitive"))sensitiveOpens.incrementAndGet();Connection connection=new Connection(url,http,entered,release);active.set(connection);return connection;});
    long a=c.reset();c.submit(a,"music",false,values->published.incrementAndGet());await(entered);
    long b=c.reset();c.submit(b,"sensitive filename",false,values->published.incrementAndGet());
    assertEquals(1,executor.getQueue().size());
    prefs.edit().putBoolean("suggestions",false).commit();c.reset();assertTrue(executor.getQueue().isEmpty());assertTrue(active.get().disconnected);
    release.countDown();drain(executor);assertEquals(1,http.get());assertEquals(0,sensitiveOpens.get());assertEquals(0,published.get());
  }
  @Test public void dispatchRechecksConsentEvenBeforePreferenceListenerRuns()throws Exception{
    SharedPreferences prefs=app.getSharedPreferences("search",0);prefs.edit().putBoolean("suggestions",true).commit();ThreadPoolExecutor executor=web();
    CountDownLatch blocker=new CountDownLatch(1),started=new CountDownLatch(1);executor.execute(()->{started.countDown();try{blocker.await(5,TimeUnit.SECONDS);}catch(InterruptedException ignored){}});await(started);
    AtomicInteger opens=new AtomicInteger();SearchAutocomplete c=controller(executor,Runnable::run,url->{opens.incrementAndGet();return new Connection(url,new AtomicInteger(),null,null);});
    c.submit(c.reset(),"sensitive",false,values->fail("Published without consent"));prefs.edit().putBoolean("suggestions",false).commit();blocker.countDown();drain(executor);assertEquals(0,opens.get());
  }
  @Test public void revokeAfterTransportBeforePublicationDropsAlreadyQueuedCallback()throws Exception{
    SharedPreferences prefs=app.getSharedPreferences("search",0);prefs.edit().putBoolean("suggestions",true).commit();ThreadPoolExecutor executor=web();BlockingQueue<Runnable> delivery=new LinkedBlockingQueue<>();AtomicInteger published=new AtomicInteger();
    SearchAutocomplete c=controller(executor,delivery::add,url->new Connection(url,new AtomicInteger(),null,null));
    c.submit(c.reset(),"music",false,values->published.incrementAndGet());Runnable late=delivery.poll(5,TimeUnit.SECONDS);assertNotNull(late);prefs.edit().putBoolean("suggestions",false).commit();c.reset();late.run();assertEquals(0,published.get());drain(executor);
  }
  @Test public void requestChecksConsentImmediatelyBeforeHttp()throws Exception{
    AtomicBoolean allowed=new AtomicBoolean(true);AtomicInteger http=new AtomicInteger();SearchWeb.Request request=new SearchWeb.Request(allowed::get);
    try{SearchWeb.fetch("private",false,request,url->{allowed.set(false);return new Connection(url,http,null,null);});fail("Sent after consent was revoked");}catch(IOException expected){}assertEquals(0,http.get());
  }
  public static class Job extends SearchIndexJob {
    SearchIndex fixture;int finishes;
    @Override SearchIndex index(){return fixture;}
    @Override void finished(JobParameters p){finishes++;}
  }
  Job job(SearchIndex index){Job j=Robolectric.buildService(Job.class).create().get();j.fixture=index;return j;}
  SearchIndex index(ExecutorService executor,SearchIndex.ScanWork work){SearchIndex i=new SearchIndex(app,executor,work);indexes.add(i);return i;}
  @Test public void stoppingSoleJobCancelsActualPassAndActiveProviderWithoutFinishedCallback()throws Exception{
    ExecutorService executor=serial();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicReference<SearchIndex.ScanCancellation> token=new AtomicReference<>();CancellationSignal provider=new CancellationSignal();
    SearchIndex index=index(executor,c->{token.set(c);c.attach(provider);entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{c.detach(provider);}c.check();});
    Job j=job(index);assertTrue(j.onStartJob(null));await(entered);assertTrue(j.onStopJob(null));assertTrue(token.get().cancelled());assertTrue(provider.isCanceled());release.countDown();drain(executor);assertEquals(0,j.finishes);
  }
  @Test public void joiningManualPassWaitsForRealCompletionAndStopDoesNotCancelManualOwner()throws Exception{
    ExecutorService executor=serial();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger passes=new AtomicInteger(),manualDone=new AtomicInteger();AtomicReference<SearchIndex.ScanCancellation> token=new AtomicReference<>();
    SearchIndex index=index(executor,c->{passes.incrementAndGet();token.set(c);entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}c.check();});
    index.refresh(true,manualDone::incrementAndGet);await(entered);Job stopped=job(index),joining=job(index);stopped.onStartJob(null);joining.onStartJob(null);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,joining.finishes);assertEquals(0,manualDone.get());
    stopped.onStopJob(null);assertFalse(token.get().cancelled());release.countDown();drain(executor);assertEquals(1,passes.get());assertEquals(1,manualDone.get());assertEquals(0,stopped.finishes);assertEquals(1,joining.finishes);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,joining.finishes);
  }
  @Test public void cancellationAfterWorkerFinishesButBeforePostedCallbackSuppressesStaleJobCompletion()throws Exception{
    ExecutorService executor=serial();SearchIndex index=index(executor,c->{});Job j=job(index);j.onStartJob(null);executor.submit(()->{}).get(5,TimeUnit.SECONDS);j.onStopJob(null);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,j.finishes);
  }
  @Test public void manualRequestAfterCancelledJobGetsFreshPassRatherThanJoiningStoppedWork()throws Exception{
    ExecutorService executor=serial();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger count=new AtomicInteger(),manualDone=new AtomicInteger();
    SearchIndex index=index(executor,c->{if(count.incrementAndGet()==1){entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}}c.check();});
    Job j=job(index);j.onStartJob(null);await(entered);j.onStopJob(null);index.refresh(true,manualDone::incrementAndGet);release.countDown();drain(executor);assertEquals(2,count.get());assertEquals(1,manualDone.get());assertEquals(0,j.finishes);
  }
  @Test public void cancellationBeforeDirectoryMutationRetainsLastGoodSqliteRows()throws Exception{
    SearchIndex index=index(serial(),c->{});android.database.sqlite.SQLiteDatabase db=index.getWritableDatabase();db.execSQL("INSERT INTO entries VALUES ('last','Last good','/old','/old','/old',1)");
    Class<?> budgetClass=Class.forName("com.android.cts.kitsunebihome.SearchIndex$Budget");Constructor<?> constructor=budgetClass.getDeclaredConstructor(SearchIndex.ScanCancellation.class);constructor.setAccessible(true);SearchIndex.ScanCancellation token=new SearchIndex.ScanCancellation();Object budget=constructor.newInstance(token);
    File root=new File(app.getCacheDir(),"cancelled-root"){@Override public File[] listFiles(){token.cancel();return new File[0];}};
    Method walk=SearchIndex.class.getDeclaredMethod("walkFiles",android.database.sqlite.SQLiteDatabase.class,File.class,budgetClass,long.class);walk.setAccessible(true);
    try{walk.invoke(index,db,root,budget,2L);fail("Ignored cancellation");}catch(InvocationTargetException e){assertTrue(e.getCause() instanceof OperationCanceledException);}
    try(Cursor c=db.rawQuery("SELECT label FROM entries",null)){assertTrue(c.moveToFirst());assertEquals("Last good",c.getString(0));assertEquals(1,c.getCount());}
  }
  @Test public void cancellationInsideRealDirectoryTransactionRollsBackPartialReplacement()throws Exception{
    SearchIndex index=index(serial(),c->{});android.database.sqlite.SQLiteDatabase db=index.getWritableDatabase();
    File root=new File(app.getCacheDir(),"cancelled-transaction");root.mkdirs();
    File first=new File(root,"first.txt");try(FileOutputStream out=new FileOutputStream(first)){out.write(1);}
    SearchIndex.ScanCancellation token=new SearchIndex.ScanCancellation();
    File second=new File(root,"second.txt"){@Override public boolean canRead(){token.cancel();return true;}};try(FileOutputStream out=new FileOutputStream(second)){out.write(2);}
    File listing=new File(root.getPath()){@Override public File[] listFiles(){return new File[]{first,second};}};
    android.content.ContentValues old=new android.content.ContentValues();old.put("id","last");old.put("label","Last good");old.put("target",new File(root,"last.txt").getPath());old.put("source",root.getPath());old.put("parent",root.getPath());old.put("seen",1L);db.insertOrThrow("entries",null,old);
    Class<?> budgetClass=Class.forName("com.android.cts.kitsunebihome.SearchIndex$Budget");Constructor<?> constructor=budgetClass.getDeclaredConstructor(SearchIndex.ScanCancellation.class);constructor.setAccessible(true);Object budget=constructor.newInstance(token);
    Method walk=SearchIndex.class.getDeclaredMethod("walkFiles",android.database.sqlite.SQLiteDatabase.class,File.class,budgetClass,long.class);walk.setAccessible(true);
    try{walk.invoke(index,db,listing,budget,2L);fail("Committed cancelled scan");}catch(InvocationTargetException e){assertTrue(e.getCause() instanceof OperationCanceledException);}
    try(Cursor c=db.rawQuery("SELECT label FROM entries",null)){assertTrue(c.moveToFirst());assertEquals("Last good",c.getString(0));assertEquals(1,c.getCount());}
  }
  @Test public void stoppingOneJoinedJobPreservesOtherOwnerAndLastStopCancelsPass()throws Exception{
    ExecutorService executor=serial();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicReference<SearchIndex.ScanCancellation> token=new AtomicReference<>();
    SearchIndex index=index(executor,c->{token.set(c);entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}c.check();});
    Job first=job(index),second=job(index);first.onStartJob(null);await(entered);second.onStartJob(null);first.onStopJob(null);assertFalse(token.get().cancelled());second.onStopJob(null);assertTrue(token.get().cancelled());release.countDown();drain(executor);assertEquals(0,first.finishes);assertEquals(0,second.finishes);
  }

}
