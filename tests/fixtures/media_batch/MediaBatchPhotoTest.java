package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadow.api.Shadow;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class MediaBatchPhotoTest {
 @Test public void boundsSamplingAndCaseInsensitiveImageTypes(){
  assertEquals(1,PhotoActivity.sample(640,480));
  assertTrue(PhotoActivity.sample(12000,9000)>=8);
  assertTrue(PhotoActivity.sample(1000000,1000000)>=512);
  assertTrue(PhotoActivity.imageFile(new java.io.File("A.JPEG")));assertFalse(PhotoActivity.imageFile(new java.io.File("A.MP3")));
 }
 @Test public void rechecksActualFilesRootsDeletionAndTraversal()throws Exception{
  java.io.File root=new java.io.File(RuntimeEnvironment.getApplication().getCacheDir(),"photo-test");root.mkdirs();
  java.io.File file=new java.io.File(root,"photo.jpg");try(java.io.FileOutputStream o=new java.io.FileOutputStream(file)){o.write(1);}
  java.util.List<java.io.File> roots=java.util.Arrays.asList(root);
  assertEquals(file.getCanonicalFile(),PhotoActivity.checked(file.getPath(),roots));
  java.io.File outside=new java.io.File(root.getParentFile(),"private.jpg");try(java.io.FileOutputStream o=new java.io.FileOutputStream(outside)){o.write(1);}
  try{PhotoActivity.checked(new java.io.File(root,"../private.jpg").getPath(),roots);fail();}catch(java.io.IOException expected){}
  assertTrue(file.delete());try{PhotoActivity.checked(file.getPath(),roots);fail();}catch(java.io.IOException expected){}
  outside.delete();
 }
 @Test public void invalidIntentLifecycleDoesNotDecodeOrCrash(){
  org.robolectric.android.controller.ActivityController<PhotoActivity> c=Robolectric.buildActivity(PhotoActivity.class,new Intent()).create().start();
  assertTrue(c.get().isFinishing());c.stop().destroy();
 }
}
