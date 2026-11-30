package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Actual production classes, no copied ranking/parser/index implementation and no network access. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class SearchProductionTest {
  Application app;
  SearchIndex index;
  @Before public void before() {
    app=RuntimeEnvironment.getApplication(); app.deleteDatabase("universal-search.db");
    app.getSharedPreferences("k",0).edit().clear().commit(); index=new SearchIndex(app);
    org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);
  }
  @After public void after() { index.close(); }
  SearchModel.Entry entry(int kind,String id,String name,String pkg) { return new SearchModel.Entry(kind,id,name,"fixture",id,pkg); }
  @Test public void relevanceMixesSourcesWithLocalBiasNotKindBuckets() {
    List<SearchModel.Entry> sorted=SearchModel.rank(Arrays.asList(entry(3,"web","mus",""),entry(2,"file","Music notes",""),entry(0,"app","Music","music.app"),entry(1,"short","Play Music","music.app")),"mus");
    assertEquals("app",sorted.get(0).id); assertEquals("file",sorted.get(1).id); assertEquals(4,sorted.size());
  }
  @Test public void initialDeliveryInterleavesByScoreAndLaterNeverResorts() {
    SearchModel.Session s=new SearchModel.Session();long q=s.begin();
    s.deliver(q,Arrays.asList(entry(3,"web","mus",""),entry(0,"app","Music","music.app")),"mus");
    assertEquals("app",s.values().get(0).id);
    s.deliver(q,Arrays.asList(entry(2,"exact","mus","")),"mus");
    assertEquals("app",s.values().get(0).id);assertEquals("exact",s.values().get(2).id);
  }
  @Test public void staleQueryCannotPublishOrStealNewGeneration() {
    SearchModel.Session s=new SearchModel.Session();long old=s.begin(),fresh=s.begin();
    assertTrue(s.deliver(old,Arrays.asList(entry(0,"old","old","pkg")),"old").isEmpty());
    s.deliver(fresh,Arrays.asList(entry(0,"new","new","pkg")),"new");assertEquals("new",s.values().get(0).id);
  }
  @Test public void duplicateArrivalsDoNotReplaceExistingObjectsOrExceedCap() {
    SearchModel.Session s=new SearchModel.Session();long q=s.begin();SearchModel.Entry original=entry(0,"a","app","pkg");
    s.deliver(q,Arrays.asList(original),"app");s.deliver(q,Arrays.asList(entry(0,"a","app changed","pkg")),"app");assertSame(original,s.values().get(0));
    List<SearchModel.Entry> more=new ArrayList<>();for(int i=0;i<120;i++)more.add(entry(2,"f"+i,"app "+i,""));s.deliver(q,more,"app");assertEquals(60,s.values().size());
  }
  @Test public void lateViewsAppendWithoutMovingFocusOrReplacingNodes() {
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();SearchRows rows=new SearchRows(a,e->{});a.setContentView(rows);
    rows.append(Arrays.asList(entry(0,"first","Music","music.app"))); View focused=rows.getChildAt(0); focused.requestFocus();int id=focused.getId();
    rows.append(Arrays.asList(entry(3,"late","music web","")));assertSame(focused,rows.getChildAt(0));assertEquals(id,focused.getId());assertTrue(focused.hasFocus());
    assertTrue(rows.getChildAt(1).isFocusable());
  }
  @Test public void hideRemovesAppsAndParentShortcutsImmediatelyNotUnrelatedFocus() {
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();SearchRows rows=new SearchRows(a,e->{});a.setContentView(rows);
    rows.append(Arrays.asList(entry(0,"hidden","Example","hidden.pkg"),entry(1,"shortcut","Compose","hidden.pkg"),entry(2,"file","notes","")));
    View file=rows.getChildAt(2);file.requestFocus();rows.hide(Collections.singleton("hidden.pkg"));assertEquals(1,rows.getChildCount());assertSame(file,rows.getChildAt(0));assertTrue(file.hasFocus());
  }
  @Test public void visibilityIsQueryTimeAndDoesNotMutatePersistableResults() {
    List<SearchModel.Entry> persisted=Arrays.asList(entry(0,"app","App","pkg"),entry(1,"shortcut","Shortcut","pkg"),entry(2,"file","file",""));
    assertEquals(1,SearchModel.visible(persisted,Collections.singleton("pkg")).size());assertEquals(3,persisted.size());assertEquals(3,SearchModel.visible(persisted,Collections.<String>emptySet()).size());
  }
  @Test public void localTreePermissionsExcludeNetworkPrivateAndTraversal() {
    assertTrue(SearchIndex.treeAllowed(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")));
    assertTrue(SearchIndex.treeAllowed(Uri.parse("content://com.android.externalstorage.documents/tree/1234-ABCD%3A")));
    for(String uri:new String[]{"content://nas.example/tree/primary%3AMusic","file:///storage/Music","content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata","content://com.android.externalstorage.documents/tree/primary%3A..%2Fprivate","content://com.android.externalstorage.documents/tree/primary%3A.hidden"})assertFalse(uri,SearchIndex.treeAllowed(Uri.parse(uri)));
  }
  @Test public void subtreeMatchingUsesComponentBoundaryNotPrefix() {
    assertTrue(SearchIndex.descendant("primary:Music","primary:Music/song.mp3"));assertFalse(SearchIndex.descendant("primary:Music","primary:MusicPrivate/song.mp3"));assertFalse(SearchIndex.descendant("primary:Music","other:Music/song.mp3"));
  }
  @Test public void noMarkupIsInterpretedAndDirectionalControlsStripped() {
    assertEquals("<b>Music</b>",SearchModel.clean("<b>Music</b>")); assertEquals("ab",SearchModel.clean("a\u202eb\u0000"));
    assertEquals(256,SearchModel.clean(new String(new char[400]).replace('\0','x')).length());
  }
  @Test public void httpsSearchEncodesQueryRatherThanAcceptingArbitraryUrl() {
    Uri u=SearchWeb.search("a&url=file:///private",false);assertEquals("https",u.getScheme());assertEquals("duckduckgo.com",u.getHost());assertEquals("a&url=file:///private",u.getQueryParameter("q"));assertEquals("www.google.com",SearchWeb.search("test",true).getHost());
  }
  @Test public void publicJsonFixturesAndMalformedSuggestionsAreBounded() throws Exception {
    List<SearchModel.Entry> r=SearchWeb.parse("[\"mu\",[\"music\",\"music player\",7,{\"phrase\":\"not a string\"}]]","mu");assertEquals(2,r.size());assertEquals("music",r.get(0).target);
    assertTrue(SearchWeb.parse("[\"q\",{}]","q").isEmpty());
    try{SearchWeb.parse("<html>offline</html>","q");fail();}catch(Exception expected){}
  }
  @Test public void hiddenInstalledAppsStayInPersistedCacheButNeverAppearInResults() throws Exception {
    ApplicationInfo info=new ApplicationInfo();info.packageName="test.hidden";info.enabled=true;info.nonLocalizedLabel="Hidden Fixture";
    PackageInfo p=new PackageInfo();p.packageName=info.packageName;p.applicationInfo=info;org.robolectric.Shadows.shadowOf(app.getPackageManager()).installPackage(p);
    app.getSharedPreferences("k",0).edit().putStringSet("hiddenApps",new HashSet<>(Arrays.asList(info.packageName))).commit();
    assertTrue(index.apps(Arrays.asList(info),Collections.<String>emptySet()).isEmpty());
    try(Cursor c=index.getReadableDatabase().rawQuery("SELECT pkg FROM app_cache",null)){assertTrue(c.moveToFirst());assertEquals(info.packageName,c.getString(0));}
    app.getSharedPreferences("k",0).edit().remove("hiddenApps").commit();assertEquals(1,index.apps(Arrays.asList(info),Collections.singleton(info.packageName)).size());
  }
  @Test public void uninstallStaleAppSnapshotCannotReappear() {
    ApplicationInfo stale=new ApplicationInfo();stale.packageName="test.not.installed";stale.nonLocalizedLabel="Old app";stale.enabled=true;
    assertTrue(index.apps(Arrays.asList(stale),Collections.<String>emptySet()).isEmpty());
  }
  @Test public void staleMissingFileAndRevokedSafTreeAreRejectedBeforeOpen() {
    assertFalse(index.available(entry(SearchModel.FILE,"/storage/emulated/0/definitely-missing-search-fixture.mp3","Missing","")));
    assertFalse(index.available(entry(SearchModel.FILE,"content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fa.mp3","Revoked","")));
    assertFalse(index.available(entry(SearchModel.FILE,"content://nas.example/document/a","Remote","")));
  }
  @Test public void canonicalContainmentExcludesSymlinksAndSensitiveDirectories() throws Exception {
    File root=new File(app.getCacheDir(),"public-fixture");root.mkdirs();File inside=new File(root,"song.mp3");inside.createNewFile();File sensitive=new File(root,"Android/data");sensitive.mkdirs();File privateFile=new File(sensitive,"secret");privateFile.createNewFile();
    assertTrue(SearchModel.allowedFile(root,inside));assertFalse(SearchModel.allowedFile(root,privateFile));assertFalse(SearchModel.allowedFile(root,new File(root,"../outside")));
    File link=new File(root,"shortcut.mp3");java.nio.file.Files.createSymbolicLink(link.toPath(),inside.toPath());assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()));assertFalse(SearchModel.allowedFile(root,link));
  }
  @Test public void queryWildcardsAreLiteralAndNotSql() {
    assertTrue(index.files("%' OR 1=1 --").isEmpty());assertTrue(index.files("_%").isEmpty());
  }
  @Test public void realFilesystemPassAddsUpdatesAndRetiresOnlySuccessfullyListedChildren() throws Exception {
    File root=new File(app.getCacheDir(),"scan-fixture");root.mkdirs();File one=new File(root,"one.mp3");one.createNewFile();
    File excluded=new File(root,"Android/data");excluded.mkdirs();new File(excluded,"secret.mp3").createNewFile();
    Class<?> budgetClass=Class.forName("com.android.cts.kitsunebihome.SearchIndex$Budget");Constructor<?> ctor=budgetClass.getDeclaredConstructor();ctor.setAccessible(true);
    Method walk=SearchIndex.class.getDeclaredMethod("walkFiles",android.database.sqlite.SQLiteDatabase.class,File.class,budgetClass,long.class);walk.setAccessible(true);
    assertEquals(Boolean.TRUE,walk.invoke(index,index.getWritableDatabase(),root,ctor.newInstance(),100L));
    try(Cursor c=index.getReadableDatabase().rawQuery("SELECT label FROM entries",null)){assertEquals(1,c.getCount());assertTrue(c.moveToFirst());assertEquals("one.mp3",c.getString(0));}
    assertTrue(one.delete());File two=new File(root,"two.mp3");two.createNewFile();
    walk.invoke(index,index.getWritableDatabase(),root,ctor.newInstance(),200L);
    try(Cursor c=index.getReadableDatabase().rawQuery("SELECT label FROM entries",null)){assertEquals(1,c.getCount());assertTrue(c.moveToFirst());assertEquals("two.mp3",c.getString(0));}
  }
  @Test public void broadReadPermissionRevocationIsRechecked() {
    assertTrue(SearchIndex.broadAccess(app));org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);assertFalse(SearchIndex.broadAccess(app));
  }

  @Test public void actualAsyncMainQueueAppendsLateBatchAndDropsOldQueryKeepingFocus() throws Exception {
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();SearchRows rows=new SearchRows(a,e->{});a.setContentView(rows);
    SearchModel.Session session=new SearchModel.Session();long token=session.begin();Handler main=new Handler(Looper.getMainLooper());
    rows.append(session.deliver(token,Arrays.asList(entry(0,"music","Music","music.app")),"mus"));View focused=rows.getChildAt(0);focused.requestFocus();
    Thread late=new Thread(()->main.post(()->rows.append(session.deliver(token,Arrays.asList(entry(3,"web","music web","")),"mus"))));late.start();late.join();
    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(2,rows.getChildCount());assertSame(focused,rows.getChildAt(0));assertTrue(focused.hasFocus());
    long fresh=session.begin();rows.removeAllViews();rows.append(session.deliver(fresh,Arrays.asList(entry(0,"new","New app","new.app")),"new"));
    Thread stale=new Thread(()->main.post(()->rows.append(session.deliver(token,Arrays.asList(entry(3,"old","music old","")),"mus"))));stale.start();stale.join();org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,rows.getChildCount());assertEquals("new",((SearchModel.Entry)rows.getChildAt(0).getTag()).id);
  }

}
