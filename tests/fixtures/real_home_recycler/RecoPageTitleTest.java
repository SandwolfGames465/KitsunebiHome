package com.android.cts.kitsunebihome;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** RecoPage TV rows through a real ContentProvider with MatrixCursors. Robolectric API 28, not hardware. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class RecoPageTitleTest {
  static boolean richFails, channelFails, chIdFails; static int chQueries, chRows=1, bigRows=0;
  public static class P extends ContentProvider {
    public boolean onCreate(){ return true; }
    public Cursor query(Uri u,String[] p,String s,String[] a,String o){
      String path=u.toString(); List<String> cols=Arrays.asList(p);
      if(path.contains("watch_next_program")){
        if(richFails && cols.contains("package_name")) throw new IllegalArgumentException("no col");
        MatrixCursor c=new MatrixCursor(p); Object[] r=new Object[p.length];
        for(int i=0;i<p.length;i++) r[i]=p[i].equals("_id")?1L:p[i].equals("title")?"Show A":p[i].equals("intent_uri")?"intent:#Intent;package=tv.app;end":p[i].equals("package_name")?"tv.app":null;
        if(bigRows>0) for(int j=1;j<bigRows;j++){ Object[] q=r.clone(); q[0]=0L+j; c.addRow(q); }
        c.addRow(r); return c;
      }
      if(path.contains("preview_program")){
        if(chIdFails && cols.contains("channel_id")) throw new IllegalArgumentException("no channel_id");
        if(richFails && (cols.contains("package_name"))) throw new IllegalArgumentException("no col");
        MatrixCursor c=new MatrixCursor(p);
        String[] titles={"Preview: Literal Title",null,"Plain"}; long[] ch={5,5,99};
        int cnt=bigRows>0?bigRows:3;
        for(int k=0;k<cnt;k++){ Object[] r=new Object[p.length];
          for(int i=0;i<p.length;i++) r[i]=p[i].equals("_id")?(long)k:p[i].equals("title")?titles[k%3]:p[i].equals("intent_uri")?"intent:#Intent;package=tv.app;end":p[i].equals("package_name")?"tv.app":p[i].equals("channel_id")?(Object)ch[k%3]:null;
          c.addRow(r); }
        return c;
      }
      if(path.contains("channel")){
        if(channelFails) throw new SecurityException("x");
        chQueries++; MatrixCursor c=new MatrixCursor(p); c.addRow(new Object[]{5L,"Movie Channel"}); for(long i=100;i<100+chRows;i++) c.addRow(new Object[]{i,"C"+i}); return c;
      }
      return null;
    }
    public String getType(Uri u){ return null; } public Uri insert(Uri u,ContentValues v){ return null; }
    public int delete(Uri u,String s,String[] a){ return 0; } public int update(Uri u,ContentValues v,String s,String[] a){ return 0; }
  }
  MainActivity a; ContentResolver cr;
  @Before public void before(){
    richFails=false; channelFails=false; chIdFails=false; chQueries=0; chRows=1; bigRows=0;
    ProviderInfo pi=new ProviderInfo(); pi.authority="android.media.tv"; pi.packageName="com.android.cts.kitsunebihome"; pi.name=P.class.getName();
    org.robolectric.Robolectric.buildContentProvider(P.class).create(pi);
    ApplicationInfo ai=new ApplicationInfo(); ai.packageName="tv.app"; ai.nonLocalizedLabel="TV App";
    PackageInfo p=new PackageInfo(); p.packageName="tv.app"; p.applicationInfo=ai; Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(p);
    a=Robolectric.buildActivity(MainActivity.class).setup().visible().get(); cr=a.getContentResolver();
  }
  static void texts(View v,List<String> o){ if(v instanceof TextView) o.add(String.valueOf(((TextView)v).getText())); if(v instanceof ViewGroup){ ViewGroup g=(ViewGroup)v; for(int i=0;i<g.getChildCount();i++) texts(g.getChildAt(i),o);} }
  @Test public void noCategoryPrefixAndChannelOrAppSecond(){
    List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    assertEquals(4,l.size());
    assertEquals("Show A",l.get(0).title); assertEquals("TV App",l.get(0).text);
    assertEquals("Preview: Literal Title",l.get(1).title); assertEquals("Movie Channel",l.get(1).text); // publisher literal kept
    assertEquals("(untitled)",l.get(2).title); assertEquals("Movie Channel",l.get(2).text);
    assertEquals("Plain",l.get(3).title); assertEquals("TV App",l.get(3).text); // unknown channel falls back to app
    for(RecoPage.Card c:l) assertFalse(c.title.startsWith("Watch Next: "));
  }
  @Test public void fallbackProjectionsStillWorkWithoutChannelNames(){
    richFails=true; channelFails=true;
    List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    assertEquals(4,l.size()); assertEquals("Show A",l.get(0).title);
    assertEquals("TV App",l.get(0).text); // minimal projection has no package column, intent package still resolves label
    for(RecoPage.Card c:l) assertFalse(c.title.startsWith("Watch Next: "));
  }
  @Test public void channelIdProjectionFailureKeepsRichArtAndPackage(){
    chIdFails=true; List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    assertEquals(4,l.size()); assertEquals("tv.app",l.get(1).pkg); assertEquals("TV App",l.get(1).text); assertEquals(0,chQueries);
  }
  @Test public void channelQueryRunsOncePerLoadAndIsBoundedTo500(){
    chRows=700; List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    assertEquals(1,chQueries); assertEquals(4,l.size()); assertEquals("Movie Channel",l.get(1).text);
    assertEquals(500,RecoPage.channelNames(cr).size());
  }
  @Test public void eachProviderIsCappedAt40Rows(){
    bigRows=50; List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    assertEquals(80,l.size()); // 40 watch next + 40 preview, not 100
    assertEquals("Show A",l.get(39).title); assertEquals("Preview: Literal Title",l.get(40).title);
  }
  @Test public void channelQueryFailureFallsBackToAppLabel(){
    channelFails=true; List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    assertEquals("TV App",l.get(1).text);
  }
  @Test public void missingPackageUsesPackageNameAndNoLabelMeansEmpty(){
    assertEquals("x.y",RecoPage.appLabel(a.getPackageManager(),"x.y")); assertNull(RecoPage.appLabel(a.getPackageManager(),null));
    assertEquals("",RecoPolicy.secondary(null,null,null));
    assertEquals("App \u00b7 desc",RecoPolicy.secondary(null,"App","desc"));
    assertEquals("App",RecoPolicy.secondary("  ","App","App"));
  }
  @Test public void cardViewHasTitleOnTopAndSecondaryBelow(){
    List<RecoPage.Card> l=RecoPage.readTv(a,cr,a.getPackageManager());
    View v=RecoPage.card(a,l.get(1)); List<String> t=new ArrayList<String>(); texts(v,t);
    assertEquals(Arrays.asList("Preview: Literal Title","Movie Channel"),t);
    t.clear(); texts(RecoPage.card(a,l.get(0)),t); assertEquals(Arrays.asList("Show A","TV App"),t);
    for(RecoPage.Card c:l){ t.clear(); texts(RecoPage.card(a,c),t); assertFalse(t.get(0).startsWith("Watch Next: ")); }
  }
}
