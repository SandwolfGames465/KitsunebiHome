package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28,application=AdbConnectStatusRobolectricTest.App.class)
public class AdbConnectStatusRobolectricTest {
  public static class App extends Application {
    @Override public String getPackageName(){return AdbLoopback.PACKAGE;}
  }
  Context c(){return RuntimeEnvironment.getApplication();}
  @Test public void disabledAndWrongModeHaveDifferentMessages(){
    assertEquals("Enable the helper first",AdbLoopback.connect(c(),null,null));
    AdbLoopback.setEnabled(c(),true);
    BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
    assertEquals("Select ADB Helper in Setup mode first",AdbLoopback.connect(c(),null,null));
    assertNull(AdbLoopback.current);
  }
  @Test public void unresolvedOperationIsPreservedAndNotCalledRunning(){
    AdbLoopback.setEnabled(c(),true);
    BackendSetup.select(c(),BackendHandoff.Mode.ADB_HELPER);
    String token=BackendSetup.journal(c()).begin(BackendHandoff.Provider.ADB);
    assertTrue(AdbLoopback.connect(c(),null,null).contains("needs reconciliation"));
    BackendSetup.select(c(),BackendHandoff.Mode.NORMAL);
    assertTrue(AdbLoopback.connect(c(),null,null).contains("mode change pending"));
    assertEquals(token,BackendSetup.snapshot(c()).operation);
    assertNull(AdbLoopback.current);
  }
  @Test public void actualJobIsIdentifiedAndOnlyItsOwnerCanCancel(){
    AdbLoopback.setEnabled(c(),true);
    BackendSetup.select(c(),BackendHandoff.Mode.ADB_HELPER);
    Object owner=new Object();
    AdbLoopback.Job job=new AdbLoopback.Job(c(),owner,null);
    AdbLoopback.current=job;
    try{
      assertEquals("The local ADB helper is already working",AdbLoopback.connect(c(),null,null));
      AdbLoopback.cancel(new Object());
      assertSame(job,AdbLoopback.current);
    }finally{AdbLoopback.cancel(owner);}
    assertNull(AdbLoopback.current);
  }
}
