package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.io.*;
import java.lang.reflect.Field;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconDiskIdentityRobolectricTest {
  Context context;AppIconDiskCache disk;ExecutorService worker;
  @Before public void setup()throws Exception{
    context=RuntimeEnvironment.getApplication();disk=new AppIconDiskCache(context,1024*1024,4);worker=Executors.newSingleThreadExecutor();
  }
  @After public void cleanup(){disk.writer.shutdownNow();worker.shutdownNow();}
  <T>T bg(Callable<T> task)throws Exception{return worker.submit(task).get(10,TimeUnit.SECONDS);}
  ApplicationInfo install(){
    PackageInfo p=new PackageInfo();p.packageName="compat.icon";p.versionCode=9;p.lastUpdateTime=300;
    p.applicationInfo=new ApplicationInfo();p.applicationInfo.packageName=p.packageName;p.applicationInfo.uid=10078;
    Shadows.shadowOf(context.getPackageManager()).installPackage(p);return p.applicationInfo;
  }
  @Test public void guardedIdentityAndSafeNamesWorkBeforeApi28()throws Exception{
    ApplicationInfo app=install();AppIconDiskCache.Key a=bg(()->disk.key(app,80,"portrait"));
    assertNotNull(a);assertTrue(AppIconDiskCache.name(a.name));
    assertNotEquals(a.name,bg(()->disk.key(app,80,"landscape")).name);
    assertNotEquals(a.name,bg(()->disk.key(app,81,"portrait")).name);
    app.uid+=100000;assertNotEquals(a.name,bg(()->disk.key(app,80,"portrait")).name);
    assertFalse(AppIconDiskCache.name("../escape"));assertNull(bg(()->disk.read(a)));
  }
  @Test public void immediateEpochInvalidationNeedsNoUiDiskAccess()throws Exception{
    AppIconDiskCache.Key key=bg(()->disk.key(install(),80,"c"));assertTrue(disk.valid(key));
    disk.invalidatePackage(key.pkg);assertFalse(disk.valid(key));
    disk.writer.submit(()->{}).get(10,TimeUnit.SECONDS);
    AppIconDiskCache.Key current=bg(()->disk.key(install(),80,"c"));assertTrue(disk.valid(current));
    disk.invalidatePackage(null);assertFalse(disk.valid(current));
  }
  @Test public void fileGuardRejectsTraversalAndPrivateRootIsLazy()throws Exception{
    assertNull(disk.directory);
    try{disk.root();fail();}catch(IllegalStateException expected){}
    assertNull(disk.directory);
    assertTrue(bg(()->disk.root()).getCanonicalPath().startsWith(context.getCacheDir().getCanonicalPath()+File.separator));
    assertFalse(bg(()->{try{disk.file("../elsewhere");return true;}catch(IOException good){return false;}}));
  }
}
