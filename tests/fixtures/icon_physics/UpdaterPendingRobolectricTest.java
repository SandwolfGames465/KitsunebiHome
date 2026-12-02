package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.*;
import java.io.*;
import java.lang.reflect.Constructor;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=27)
public class UpdaterPendingRobolectricTest {
    static final String PKG="test.pending.app";
    Context context()throws Exception{
        final Context base=RuntimeEnvironment.getApplication();
        final File dir=new File(base.getCacheDir(),UUID.randomUUID().toString());assertTrue(dir.mkdirs());
        PackageInfo info=new PackageInfo();info.packageName=PKG;info.versionCode=1;
        info.signatures=new Signature[]{new Signature(new byte[]{1,2,3})};
        Shadows.shadowOf(base.getPackageManager()).installPackage(info);
        return new ContextWrapper(base){
            public Context getApplicationContext(){return this;}
            public File getNoBackupFilesDir(){return dir;}
        };
    }
    UpdaterCandidate candidate(Context c,String text,String hashOverride)throws Exception{
        byte[] bytes=text.getBytes("UTF-8");File f=File.createTempFile("candidate-test-",".apk",c.getCacheDir());
        try(FileOutputStream out=new FileOutputStream(f)){out.write(bytes);}
        StringBuilder hash=new StringBuilder();
        for(byte v:MessageDigest.getInstance("SHA-256").digest(bytes))hash.append(String.format(Locale.US,"%02x",v&255));
        Constructor<UpdaterCandidate> ctor=UpdaterCandidate.class.getDeclaredConstructor(String.class,long.class,long.class,String.class,int.class,byte[][].class,FileInputStream.class);
        ctor.setAccessible(true);
        UpdaterCandidate result=ctor.newInstance(PKG,2L,(long)bytes.length,hashOverride==null?hash.toString():hashOverride,21,
            new byte[][]{new byte[]{1,2,3}},new FileInputStream(f));assertTrue(f.delete());return result;
    }
    @Test public void enqueuePersistsSealedBytesWithoutInstallerReservation()throws Exception{
        Context c=context();UpdaterPending q=new UpdaterPending(c);assertTrue(q.list().isEmpty());
        UpdaterPending.Item item;
        try(UpdaterCandidate candidate=candidate(c,"first",null)){item=q.enqueue(candidate,"revision",1);}
        UpdaterPending.Item restored=new UpdaterPending(c).list().get(0);
        assertEquals(item.id,restored.id);assertEquals(2,restored.version);
        File apk=new File(c.getNoBackupFilesDir(),"updater-pending/"+item.id+".apk");assertTrue(apk.isFile());
        assertFalse(UpdateRebootBarrier.forContext(c).read().busy());
    }
    @Test public void failedReplacementPreservesPreviousIndexedCandidate()throws Exception{
        Context c=context();UpdaterPending q=new UpdaterPending(c);UpdaterPending.Item first;
        try(UpdaterCandidate candidate=candidate(c,"first",null)){first=q.enqueue(candidate,"one",1);}
        try(UpdaterCandidate candidate=candidate(c,"bad",String.join("",Collections.nCopies(64,"0")))){
            try{q.enqueue(candidate,"two",2);fail();}catch(IOException expected){}
        }
        assertEquals(first.id,q.list().get(0).id);
        try(UpdaterCandidate candidate=candidate(c,"second",null)){q.enqueue(candidate,"two",2);}
        assertEquals(1,q.list().size());assertEquals("two",q.list().get(0).revision);
        assertFalse(new File(c.getNoBackupFilesDir(),"updater-pending/"+first.id+".apk").exists());
    }
    @Test public void sourceRevisionChangeNeverHandsOffOldCandidate()throws Exception{
        Context c=context();UpdaterPending q=new UpdaterPending(c);UpdaterPending.Item item;
        try(UpdaterCandidate candidate=candidate(c,"first",null)){item=q.enqueue(candidate,"one",1);}
        try{q.verify(c,item.id,"changed");fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("source changed"));}
        assertEquals(1,q.list().size());assertFalse(UpdateRebootBarrier.forContext(c).read().busy());
    }
    @Test public void corruptedIndexCannotBecomeEmptyQueue()throws Exception{
        Context c=context();new UpdaterPending(c);
        File f=new File(c.getNoBackupFilesDir(),"updater-pending/index.json");
        try(FileOutputStream out=new FileOutputStream(f)){out.write("broken".getBytes("UTF-8"));}
        try{new UpdaterPending(c).list();fail();}catch(IOException expected){}
    }
    @Test public void tamperedBytesAreReverifiedNotInstalled()throws Exception{
        Context c=context();UpdaterPending q=new UpdaterPending(c);UpdaterPending.Item item;
        try(UpdaterCandidate candidate=candidate(c,"first",null)){item=q.enqueue(candidate,"one",1);}
        File f=new File(c.getNoBackupFilesDir(),"updater-pending/"+item.id+".apk");
        assertTrue(f.setWritable(true));try(FileOutputStream out=new FileOutputStream(f)){out.write("other".getBytes("UTF-8"));}
        try{q.verify(c,item.id,"one");fail();}catch(Exception expected){}
        assertFalse(UpdateRebootBarrier.forContext(c).read().busy());assertEquals(1,q.list().size());
    }
    @Test public void explicitRemovalDoesNotTouchUnrelatedFiles()throws Exception{
        Context c=context();UpdaterPending q=new UpdaterPending(c);UpdaterPending.Item item;
        try(UpdaterCandidate candidate=candidate(c,"first",null)){item=q.enqueue(candidate,"one",1);}
        File unrelated=new File(c.getNoBackupFilesDir(),"unrelated");assertTrue(unrelated.createNewFile());
        q.remove(item.id);assertTrue(q.list().isEmpty());assertTrue(unrelated.exists());
    }
}
