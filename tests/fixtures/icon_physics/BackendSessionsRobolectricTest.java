package com.android.cts.kitsunebihome;

import android.content.Context;
import org.robolectric.RuntimeEnvironment;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=28)
public class BackendSessionsRobolectricTest {
  static class T implements BackendSessions.Transport {
    int uid; boolean alive=true,closed;
    T(int u){uid=u;}
    public int uid(){return uid;}
    public boolean valid(){return alive&&!closed;}
    public void close(){closed=true;}
  }
  static class F implements BackendSessions.Factory {
    int roots,shizukus; T root=new T(0), shizuku=new T(2000);
    public BackendSessions.Transport openRoot(){roots++;return root;}
    public BackendSessions.Transport openAuthorizedShizuku(){shizukus++;return shizuku;}
  }
  @Test public void constructionAndStatusNeverProbe(){
    F f=new F(); BackendSessions b=new BackendSessions(f);
    assertEquals(BackendSessions.Provider.NONE,b.snapshot().provider);
    assertEquals(BackendSessions.Status.UNAVAILABLE,b.snapshot().status);
    assertEquals(0,f.roots); assertEquals(0,f.shizukus);
  }
  @Test public void rootRequiresExplicitAction(){
    F f=new F(); BackendSessions b=new BackendSessions(f);
    assertEquals(BackendSessions.Status.READY,b.authorizeRootExplicitly().status);
    assertEquals(1,f.roots); assertEquals(0,f.shizukus);
    assertTrue(b.snapshot().supports(BackendSessions.Capability.IDENTITY));
  }
  @Test public void noUnprivilegedRootFallback(){
    F f=new F(); f.root.uid=2000; BackendSessions b=new BackendSessions(f);
    assertEquals(BackendSessions.Status.DENIED,b.authorizeRootExplicitly().status);
    assertTrue(f.root.closed); assertEquals(0,f.shizukus);
    assertEquals(-1,b.snapshot().uid);
  }
  @Test public void rootFailureNeverUsesShizuku(){
    F f=new F(){public BackendSessions.Transport openRoot(){roots++;throw new IllegalStateException();}};
    BackendSessions b=new BackendSessions(f);
    assertEquals(BackendSessions.Status.UNAVAILABLE,b.authorizeRootExplicitly().status);
    assertEquals(0,f.shizukus);
  }
  @Test public void shizukuConnectNeverUsesRoot(){
    F f=new F(); BackendSessions b=new BackendSessions(f);
    assertEquals(2000,b.connectAuthorizedShizuku().uid);
    assertEquals(0,f.roots); assertEquals(1,f.shizukus);
  }
  @Test public void shizukuSupportsRootStartedServerWithoutSu(){
    F f=new F();f.shizuku.uid=0; BackendSessions b=new BackendSessions(f);
    assertEquals(0,b.connectAuthorizedShizuku().uid); assertEquals(0,f.roots);
  }
  @Test public void rejectsUnknownIdentity(){
    F f=new F();f.shizuku.uid=10001; BackendSessions b=new BackendSessions(f);
    assertEquals(BackendSessions.Status.DENIED,b.connectAuthorizedShizuku().status);
    assertTrue(f.shizuku.closed);assertEquals(0,f.roots);
  }
  @Test public void deathInvalidatesIdentityCapability(){
    F f=new F();BackendSessions b=new BackendSessions(f);b.connectAuthorizedShizuku();
    f.shizuku.alive=false;
    assertFalse(b.snapshot().supports(BackendSessions.Capability.IDENTITY));
    assertEquals(-1,b.snapshot().uid);assertTrue(f.shizuku.closed);assertEquals(0,f.roots);
  }
  @Test public void switchingClosesOldSession(){
    F f=new F();BackendSessions b=new BackendSessions(f);b.authorizeRootExplicitly();b.connectAuthorizedShizuku();
    assertTrue(f.root.closed);b.close();assertTrue(f.shizuku.closed);
    assertEquals(BackendSessions.Status.CLOSED,b.snapshot().status);
  }
  @Test public void unavailableIsNotCapability(){
    F f=new F();f.shizuku=null;BackendSessions b=new BackendSessions(f);
    assertFalse(b.connectAuthorizedShizuku().supports(BackendSessions.Capability.IDENTITY)); assertEquals(0,f.roots);
  }
  @Test @Config(sdk={21,22,23}) public void pre24FactoryFailsClosedWithoutLoadingShizuku() throws Exception {
    final Context c=RuntimeEnvironment.getApplication();
    final Throwable[] result={null};
    Thread t=new Thread(()->{
      try {new BackendSessionFactory(c).openAuthorizedShizuku();}
      catch(Throwable e){result[0]=e;}
    });
    t.start();t.join(10000);assertFalse(t.isAlive());
    assertTrue(String.valueOf(result[0]),result[0] instanceof UnsupportedOperationException);
  }
  @Test @Config(sdk={21,22,23,24}) public void factoryConstructionNeedsNoPrivilegedService(){
    assertNotNull(new BackendSessionFactory(RuntimeEnvironment.getApplication()));
  }
  @Test @Config(sdk={21,22,23}) public void providerShimPre24DoesNotInitializeLibraries(){
    BackendShizukuProvider p=new BackendShizukuProvider();
    assertFalse(p.onCreate());
    assertNull(p.call("sendBinder",null,null));
  }
  @Test public void mainThreadRootRejectedBeforeLibraryEntry(){
    try {new BackendSessionFactory(RuntimeEnvironment.getApplication()).openRoot();fail();}
    catch(IllegalStateException expected){}
  }
}
