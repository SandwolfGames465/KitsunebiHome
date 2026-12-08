package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.view.*;
import android.widget.TextView;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
public class FileVisibilityRobolectricTest {
  Context c;
  @Before public void setup(){c=RuntimeEnvironment.getApplication();c.getSharedPreferences("k",0).edit().clear().commit();}
  @After public void cleanup(){OsdDialog.dismissAll();}
  static final class Fake extends File {
    boolean readable=true, directory=true, regular=false, denied=false;
    File[] children=new File[0];int reads;
    Fake(String name){super("/storage/"+name);}
    public boolean canRead(){if(denied)throw new SecurityException();return readable;}
    public boolean isDirectory(){return directory;}
    public boolean isFile(){return regular;}
    public File[] listFiles(){reads++;if(denied)throw new SecurityException();return children;}
  }
  Fake content(String name){Fake f=new Fake(name);f.children=new File[]{new Fake("Download")};return f;}
  List<File> visible(boolean hidden,File...f){return FileVisibility.roots(Arrays.asList(f),hidden);}
  @Test public void emptyMountsAreHiddenWithoutTypeExceptions(){for(String n:new String[]{"enc_emulated","Internal storage","sdcard","usb"}){Fake f=new Fake(n);assertTrue(visible(false,f).isEmpty());assertEquals(Arrays.asList(f),visible(true,f));}}
  @Test public void standardFoldersKeepFreshSdVisible(){Fake sd=content("sdcard");assertEquals(Arrays.asList(sd),visible(false,sd));}
  @Test public void nullListingIsInaccessibleNotEmpty(){Fake f=new Fake("broken");f.children=null;assertEquals(FileVisibility.RootState.INACCESSIBLE,FileVisibility.probe(f));assertTrue(visible(false,f).isEmpty());assertEquals(Arrays.asList(f),visible(true,f));}
  @Test public void deniedReadIsInaccessibleWithoutListing(){Fake f=new Fake("denied");f.readable=false;assertEquals(FileVisibility.RootState.INACCESSIBLE,FileVisibility.probe(f));assertEquals(0,f.reads);assertEquals(Arrays.asList(f),visible(true,f));}
  @Test public void securityExceptionIsInaccessible(){Fake f=new Fake("secure");f.denied=true;assertEquals(FileVisibility.RootState.INACCESSIBLE,FileVisibility.probe(f));assertTrue(visible(false,f).isEmpty());assertEquals(Arrays.asList(f),visible(true,f));}
  @Test public void dotAndDotdotNeverCount(){Fake f=new Fake("root");f.children=new File[]{new Fake("."),new Fake("..")};assertEquals(FileVisibility.RootState.EMPTY,FileVisibility.probe(f));assertFalse(FileVisibility.named(new Fake("."),true));assertFalse(FileVisibility.named(new Fake(".."),true));}
  @Test public void readableDotfileCountsAsContentButIsHiddenInListing(){Fake f=new Fake("root");Fake dot=new Fake(".nomedia");dot.directory=false;dot.regular=true;f.children=new File[]{dot};assertEquals(Arrays.asList(f),visible(false,f));assertFalse(FileVisibility.named(dot,false));assertTrue(FileVisibility.named(dot,true));}
  @Test public void unreadableChildrenDoNotCount(){Fake f=new Fake("root"),child=new Fake("locked");child.readable=false;f.children=new File[]{child};assertEquals(FileVisibility.RootState.EMPTY,FileVisibility.probe(f));}
  @Test public void probeIsOneLevelAndStopsOnFirstReadableEntry(){Fake child=content("dir"),f=new Fake("root");f.children=new File[]{child};assertEquals(FileVisibility.RootState.CONTENT,FileVisibility.probe(f));assertEquals(0,child.reads);}
  @Test public void showsHiddenDoesNotNeedOrGrantRead(){Fake f=new Fake("locked");f.denied=true;assertEquals(Arrays.asList(f),visible(true,f));assertEquals(0,f.reads);assertTrue(f.denied);}
  @Test public void directoryEntriesKeepOrderAndAlwaysDropPseudoEntries(){
    List<FileOps.Entry> es=new ArrayList<FileOps.Entry>();for(String n:new String[]{"dir",".hidden",".","..","z.txt"})es.add(new FileOps.Entry(new Fake(n),false,0,0,false));
    assertEquals(2,FileVisibility.entries(es,false).size());assertEquals(3,FileVisibility.entries(es,true).size());assertEquals("z.txt",FileVisibility.entries(es,false).get(1).file.getName());
  }
  @Test public void visibilityNeverMutatesAuthorizationRoots(){Fake f=new Fake("empty");List<File> roots=new ArrayList<File>(Arrays.asList(f));assertTrue(FileVisibility.roots(roots,false).isEmpty());assertEquals(Arrays.asList(f),roots);}
  boolean click(View v){if(v instanceof TextView&&((TextView)v).getText().toString().startsWith("Show hidden files and disks"))return v.performClick();if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++)if(click(g.getChildAt(n)))return true;}return false;}
  void settings(){
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    try {
      boolean found=false;for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(a))if("File Manager Settings".equals(e.label)){assertEquals("files",e.section);found=true;}
      assertTrue(found);assertTrue(GlobalOsd.allowedSection("files"));assertFalse(a.getSharedPreferences("k",0).getBoolean(FileVisibility.KEY,false));
      LauncherControls.open(a,"files");assertFalse(OsdDialog.OPEN.isEmpty());
      assertTrue(click(OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1).getWindow().getDecorView()));
      assertTrue(a.getSharedPreferences("k",0).getBoolean(FileVisibility.KEY,false));
      assertTrue(click(OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1).getWindow().getDecorView()));
      assertFalse(a.getSharedPreferences("k",0).getBoolean(FileVisibility.KEY,true));
    } finally {a.finish();}
  }
  @Test public void actualMenuAndTogglePersistBothDirections(){settings();}
  @Test @Config(sdk=21) public void api21MenuUsesSameDefaultOffAndToggle(){settings();}
  @Test @Config(sdk=24) public void api24MenuUsesSameDefaultOffAndToggle(){settings();}

  int gen(FilesPage p) throws Exception {java.lang.reflect.Field f=FilesPage.class.getDeclaredField("generation");f.setAccessible(true);return f.getInt(p);}
  void drainFiles() throws Exception {
    java.lang.reflect.Field f=FilesPage.class.getDeclaredField("IO");f.setAccessible(true);
    ((java.util.concurrent.ExecutorService)f.get(null)).submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
  }
  boolean text(View v,String exact){if(v instanceof TextView && exact.equals(((TextView)v).getText().toString()))return true;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++)if(text(g.getChildAt(n),exact))return true;}return false;}
  @Test @Config(shadows=LauncherReturnRobolectricTest.Storage.class)
  public void actualPageRefreshesAttachedPreferenceMediaResumeAndUnregisters() throws Exception {
    c.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).commit();
    new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    BackendSetup.select(c,BackendHandoff.Mode.NORMAL);
    org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup().visible();
    MainActivity a=controller.get();FilesPage page=new FilesPage(a);a.setContentView(page);
    File root=android.os.Environment.getExternalStorageDirectory();root.mkdirs();
    File hidden=new File(root,".visibility-fixture");hidden.createNewFile();
    try {
      java.lang.reflect.Field d=FilesPage.class.getDeclaredField("dir");d.setAccessible(true);d.set(page,root);
      page.refresh();drainFiles();assertFalse(text(page,".visibility-fixture   0 B"));
      int before=gen(page);a.sp.edit().putBoolean(FileVisibility.KEY,true).commit();
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertTrue(gen(page)>before);drainFiles();
      assertTrue(text(page,".visibility-fixture   0 B"));
      before=gen(page);page.onHostResume();assertTrue(gen(page)>before);drainFiles();
      before=gen(page);a.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_MEDIA_MOUNTED,android.net.Uri.fromFile(root)));
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertTrue(gen(page)>before);drainFiles();
      page.refresh();page.detach();int detachedGen=gen(page);drainFiles();
      a.sp.edit().putBoolean(FileVisibility.KEY,false).commit();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(detachedGen,gen(page));
      page.onAttachedToWindow();drainFiles();assertFalse(text(page,".visibility-fixture   0 B"));
    } finally {hidden.delete();page.detach();controller.pause().stop().destroy();}
  }
}
