package com.android.cts.kitsunebihome;
import android.content.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
public class GuideDiskProcessTest {
 @Test public void freshProcessReadsAtomicChannelFile()throws Exception{
  final File dir=new File(System.getProperty("guide.disk.dir"));assertTrue(dir.isDirectory());
  Context ctx=new ContextWrapper(RuntimeEnvironment.getApplication()){@Override public File getFilesDir(){return dir;}};
  String mode=System.getProperty("guide.disk.mode");
  if("write".equals(mode)){
   assertEquals("",LiveData.lastTuned(ctx));LiveData.rememberTuned(ctx,"stable-channel-from-player");
   assertEquals("stable-channel-from-player",LiveData.lastTuned(ctx));
  }else{
   assertEquals("read",mode);GuideFocus.clear();
   assertEquals("stable-channel-from-player",LiveData.lastTuned(ctx));
   File[] leftovers=dir.listFiles();assertEquals(1,leftovers.length);assertEquals("live_last_channel",leftovers[0].getName());
  }
 }
}
