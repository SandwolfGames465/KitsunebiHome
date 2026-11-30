#!/usr/bin/env python3
"""Real Robolectric (API 28) render of PlayerBanner badge stacks; writes PNG of layout."""
import zipfile, os, shutil, subprocess, tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
out=repo/'out/badge-render'; out.mkdir(parents=True,exist_ok=True)
test=r'''
package com.android.cts.kitsunebihome;
import android.app.Activity; import android.view.*; import android.widget.*; import org.junit.*; import static org.junit.Assert.*;
import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE) @LooperMode(LooperMode.Mode.PAUSED) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BadgeRenderTest {

 static class TB extends PlayerBanner{ TB(Activity a,FrameLayout r){super(a,r);}
  @Override android.graphics.drawable.Drawable loadFlag(int id){
   try {
    android.content.res.AssetManager am=android.content.res.AssetManager.class.getDeclaredConstructor().newInstance();
    android.content.res.AssetManager.class.getMethod("addAssetPath",String.class).invoke(am,System.getProperty("repo.dir")+"/out/base.apk");
    android.content.res.Resources res=new android.content.res.Resources(am,activity.getResources().getDisplayMetrics(),activity.getResources().getConfiguration());
    return res.getDrawable(id,null);
   }catch(Exception e){throw new RuntimeException(e);}
  }
 }
 static android.graphics.Bitmap render(android.graphics.drawable.Drawable d){
  android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(570,210,android.graphics.Bitmap.Config.ARGB_8888);
  d.setBounds(0,0,570,210);d.draw(new android.graphics.Canvas(bm));return bm;
 }

 static int[] ink(android.graphics.Bitmap bm,int x0,int y0,int x1,int y1){
  int left=bm.getWidth(),top=bm.getHeight(),right=-1,bot=-1;
  for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)if(android.graphics.Color.alpha(bm.getPixel(x,y))>128){
   left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bot=Math.max(bot,y);
  }
  return new int[]{left,top,right,bot};
 }
 static void save(android.graphics.Bitmap bm,String name) throws Exception{
  try(java.io.FileOutputStream o=new java.io.FileOutputStream(System.getProperty("badge.out")+"/"+name+".png")){bm.compress(android.graphics.Bitmap.CompressFormat.PNG,100,o);}
 }
 static final String[] CODECS={"AAC","AC3","DD+","EAC3","MP2","MP3","Opus","OPUS","PCM","FLAC","Vorbis","DTS"};
 @Test public void actualVectorCapHeightAndOutline() throws Exception {
  setup(); TB loader=new TB(a,new FrameLayout(a));
  android.graphics.Bitmap ref=render(loader.loadFlag(R.drawable.video_flag_hdtv));
  int[] cap=ink(ref,30,30,540,180),outer=ink(ref,0,0,570,210);
  assertArrayEquals("HDTV reference cap geometry",new int[]{60,40,519,169},cap);
  save(ref,"reference-hdtv");
  for(String codec:CODECS){
   int id=PlayerBanner.audioResource(codec+" Stereo");assertTrue(codec,id!=0);
   android.graphics.drawable.Drawable d=loader.loadFlag(id);
   assertTrue("real compiled Android vector",d instanceof android.graphics.drawable.VectorDrawable);
   assertEquals(loader.loadFlag(R.drawable.video_flag_hdtv).getIntrinsicWidth(),d.getIntrinsicWidth());
   assertEquals(loader.loadFlag(R.drawable.video_flag_hdtv).getIntrinsicHeight(),d.getIntrinsicHeight());
   android.graphics.Bitmap bm=render(d);assertEquals(570,bm.getWidth());assertEquals(210,bm.getHeight());
   int[] glyph=ink(bm,30,30,540,180);
   assertEquals(codec+" cap top",40,glyph[1]);assertEquals(codec+" cap baseline",169,glyph[3]);
   assertTrue(codec+" HDTV left inner padding",glyph[0]>=cap[0]);
   assertTrue(codec+" HDTV right inner padding",glyph[2]<=cap[2]);
   assertArrayEquals(codec+" identical outer box",outer,ink(bm,0,0,570,210));
   // Every outer stroke pixel must be identical, not merely one sampled point.
   for(int y=0;y<210;y++)for(int x=0;x<570;x++)if(x<30||x>=540||y<30||y>=180)
    assertEquals(codec+" outline "+x+","+y,ref.getPixel(x,y),bm.getPixel(x,y));
   assertEquals("clear gap above caps",0,android.graphics.Color.alpha(bm.getPixel(285,30)));
   if(codec.equals("AC3")||codec.equals("DD+")||codec.equals("EAC3")){
    // Double D and each of the five DOLBY letters retain the exact HDTV Y extent.
    float fit=0.535714f;int[] starts={0,12,26,38,50,62,74};
    for(int x:starts){
     int[] letter=ink(bm,(int)Math.floor((6+x*fit)*10),30,(int)Math.ceil((6+(x+10)*fit)*10),180);
     assertEquals(codec+" component "+x+" top",40,letter[1]);assertEquals(codec+" component "+x+" baseline",169,letter[3]);
    }
   }
   save(bm,"audio-"+codec.replace("+","plus"));
  }
  assertEquals(0,PlayerBanner.audioResource("mystery"));assertEquals(0,PlayerBanner.audioResource(""));
 }
 @Test public void lqActualVectorMatchesHdtvBoxAndCapHeight() throws Exception {
  setup(); TB loader=new TB(a,new FrameLayout(a));
  android.graphics.drawable.Drawable lq=loader.loadFlag(R.drawable.video_flag_lq),hdtv=loader.loadFlag(R.drawable.video_flag_hdtv);
  assertTrue(lq instanceof android.graphics.drawable.VectorDrawable);
  assertEquals(hdtv.getIntrinsicWidth(),lq.getIntrinsicWidth());assertEquals(hdtv.getIntrinsicHeight(),lq.getIntrinsicHeight());
  android.graphics.Bitmap bm=render(lq),ref=render(hdtv);
  int[] cap=ink(bm,30,30,540,180);assertArrayEquals(new int[]{175,40,394,169},cap);
  for(int y=0;y<210;y++)for(int x=0;x<570;x++)if(x<30||x>=540||y<30||y>=180)assertEquals(ref.getPixel(x,y),bm.getPixel(x,y));
  assertArrayEquals(ink(ref,0,0,570,210),ink(bm,0,0,570,210));save(bm,"reference-lq");
 }
 void lqStacks() throws Exception {
  setup(); b.setLive(true); b.setFormat("[LQ]","AAC Stereo");layout();
  for(LinearLayout c:new LinearLayout[]{b.format,b.floatingFormat}){
   assertEquals(3,c.getChildCount());assertTrue(c.getChildAt(0) instanceof TextView);
   assertEquals("SAT over IP",((TextView)c.getChildAt(0)).getText().toString());
   ImageView audio=(ImageView)c.getChildAt(1),video=(ImageView)c.getChildAt(2);
   assertSame("audio remains second",audio,c.getChildAt(1));assertTrue(video.getDrawable() instanceof android.graphics.drawable.VectorDrawable);
   assertEquals(audio.getWidth(),video.getWidth());assertEquals(audio.getHeight(),video.getHeight());
   assertEquals(Math.round(20*b.scale*dens()),video.getHeight());
   android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(video.getWidth(),video.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
   video.draw(new android.graphics.Canvas(bm));save(bm,"stack-"+Math.round(b.scale*100)+"-LQ"+(c==b.format?"-banner":"-solo"));
   android.graphics.Bitmap ac=android.graphics.Bitmap.createBitmap(audio.getWidth(),audio.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);audio.draw(new android.graphics.Canvas(ac));
   assertArrayEquals(ink(ac,0,0,ac.getWidth(),ac.getHeight()),ink(bm,0,0,bm.getWidth(),bm.getHeight()));
   android.graphics.Bitmap expected=android.graphics.Bitmap.createBitmap(video.getWidth(),video.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
   android.graphics.drawable.Drawable exact=((TB)b).loadFlag(R.drawable.video_flag_lq);exact.setBounds(0,0,video.getWidth(),video.getHeight());exact.draw(new android.graphics.Canvas(expected));
   assertArrayEquals("LQ actual resource pixels",ink(expected,0,0,expected.getWidth(),expected.getHeight()),ink(bm,0,0,bm.getWidth(),bm.getHeight()));
  }
  assertEquals(View.GONE,b.floatingFormat.getVisibility());
  b.floatingFormat.setVisibility(View.VISIBLE);b.setFormat("[LQ]","AAC Stereo");assertEquals(View.VISIBLE,b.floatingFormat.getVisibility());
  b.setFormat("","AAC Stereo");layout();assertEquals(2,b.format.getChildCount());assertEquals(2,b.floatingFormat.getChildCount());
 }
 @Test @Config(qualifiers="w960dp-h540dp-xhdpi") public void lqReferenceBannerAndSolo() throws Exception{lqStacks();}
 @Test @Config(qualifiers="w569dp-h320dp-hdpi") public void lqCompactBannerAndSolo() throws Exception{lqStacks();}
 void codecStacks() throws Exception{
  setup();b.setLive(true);
  for(String codec:CODECS){
   b.setFormat("[HDTV]",codec+" Stereo");layout();
   for(LinearLayout c:new LinearLayout[]{b.format,b.floatingFormat}){
    assertEquals(3,c.getChildCount());assertTrue(c.getChildAt(0) instanceof TextView);
    ImageView audio=(ImageView)c.getChildAt(1),video=(ImageView)c.getChildAt(2);
    assertEquals("same HDTV box width",video.getWidth(),audio.getWidth());
    assertEquals("same HDTV box height",video.getHeight(),audio.getHeight());
    assertEquals(Math.round(20*b.scale*dens()),audio.getHeight());
    android.graphics.Bitmap ab=android.graphics.Bitmap.createBitmap(audio.getWidth(),audio.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
    audio.draw(new android.graphics.Canvas(ab));
    android.graphics.Bitmap vb=android.graphics.Bitmap.createBitmap(video.getWidth(),video.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
    video.draw(new android.graphics.Canvas(vb));
    int[] ai=ink(ab,0,0,ab.getWidth(),ab.getHeight()),vi=ink(vb,0,0,vb.getWidth(),vb.getHeight());
    assertArrayEquals("same scaled outside bounds",vi,ai);
    save(ab,"stack-"+Math.round(b.scale*100)+"-"+codec.replace("+","plus")+(c==b.format?"-banner":"-solo"));
   }
  }
 }
 @Test @Config(qualifiers="w960dp-h540dp-xhdpi") public void codecsReferenceBannerAndSolo() throws Exception{codecStacks();}
 @Test @Config(qualifiers="w569dp-h320dp-hdpi") public void codecsCompactBannerAndSolo() throws Exception{codecStacks();}
 PlayerBanner b; Activity a;
 void setup(){a=Robolectric.buildActivity(Activity.class).setup().get();FrameLayout r=new FrameLayout(a);a.setContentView(r);b=new TB(a,r);}
 void layout(){for(LinearLayout c:new LinearLayout[]{b.format,b.floatingFormat}){c.measure(View.MeasureSpec.UNSPECIFIED,View.MeasureSpec.UNSPECIFIED);c.layout(0,0,c.getMeasuredWidth(),c.getMeasuredHeight());c.getViewTreeObserver().dispatchOnPreDraw();}}
 void same(LinearLayout c,int n){assertEquals(n,c.getChildCount());int h=Math.round(20*a.getResources().getDisplayMetrics().density);for(int i=0;i<n;i++){View v=c.getChildAt(i);assertEquals(h,v.getLayoutParams().height);assertEquals(h,v.getMeasuredHeight());}}

 float dens(){return a.getResources().getDisplayMetrics().density;}
 float hdp(){return a.getResources().getConfiguration().screenHeightDp;}
 float bannerH(){int wpx=Math.round(a.getResources().getConfiguration().screenWidthDp*dens());b.setLive(true);b.setFormat("[HDTV]","AAC Stereo");
  b.update(null,"123","A very long station name that should truncate cleanly","",true);b.programme.setText("An extremely long programme title that goes on and on and on so that it must wrap and ellipsize without overlapping anything");
  b.next.setText("Next: another very long programme title that also goes on and on  9:30 PM");b.status.setText("");
  b.view.measure(View.MeasureSpec.makeMeasureSpec(wpx,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);b.view.layout(0,0,wpx,b.view.getMeasuredHeight());return b.view.getMeasuredHeight()/dens()/hdp();}
 void geo(){LinearLayout row=(LinearLayout)b.view.getChildAt(1);View st=row.getChildAt(0),info=row.getChildAt(1),mid=row.getChildAt(2),slot=row.getChildAt(3);
  assertEquals("controller info must reserve no space",View.GONE,info.getVisibility());
  assertTrue("middle width "+mid.getWidth(),mid.getWidth()>0);assertTrue("station/middle "+st.getRight()+" "+mid.getLeft(),st.getRight()<=mid.getLeft());
  assertTrue("middle/slot "+mid.getRight()+" "+slot.getLeft(),mid.getRight()<=slot.getLeft());
  assertTrue("programme right",b.programme.getRight()<=mid.getWidth());assertTrue("programme/range",b.programme.getBottom()<=b.range.getTop());
  assertTrue("next bottom "+b.next.getBottom()+" "+mid.getHeight(),b.next.getBottom()<=mid.getHeight());
  for(TextView tv:new TextView[]{b.programme,b.next,b.name}){assertEquals(2,tv.getMaxLines());assertEquals(android.text.TextUtils.TruncateAt.END,tv.getEllipsize());}}
 void ratios(float f){assertEquals(f,b.scale,0.001f);assertEquals(36*f,b.number.getTextSize()/dens(),0.8f);assertEquals(22*f,b.programme.getTextSize()/dens(),0.8f);assertEquals(14*f,b.range.getTextSize()/dens(),0.8f);
  int h=Math.round(20*f*dens());for(int i=0;i<b.format.getChildCount();i++)assertEquals(h,b.format.getChildAt(i).getLayoutParams().height);}
 @Test @Config(qualifiers="w960dp-h540dp-xhdpi") public void p1080(){setup();float r=bannerH();geo();ratios(1f);assertEquals(36f,b.number.getTextSize()/dens(),0.5f);assertEquals(20,Math.round(b.format.getChildAt(0).getLayoutParams().height/dens()));assertTrue("1080 rel "+r,Math.abs(r-REL)<0.02f);}
 @Test @Config(qualifiers="w640dp-h360dp-xhdpi") public void p720(){setup();float r=bannerH();geo();ratios(360f/540f);assertTrue("720 rel "+r,Math.abs(r-REL)<0.05f);}
 @Test @Config(qualifiers="w569dp-h320dp-hdpi") public void p480(){setup();float r=bannerH();geo();ratios(320f/540f);assertTrue("480 rel "+r,Math.abs(r-REL)<0.06f);}
 static final float REL=0.272f;
 @Test @Config(qualifiers="w960dp-h540dp-mdpi") public void sameDpOtherDensity(){setup();bannerH();ratios(1f);}
 @Test @Config(qualifiers="w1280dp-h720dp-xhdpi") public void largerCapped(){setup();assertEquals(1f,b.scale,0f);}
 @Test @Config(qualifiers="w360dp-h640dp-xhdpi") public void portraitUnchanged(){setup();assertEquals(1f,b.scale,0f);assertFalse(b.wide);assertEquals(26f,b.number.getTextSize()/dens(),0.5f);}
 @Test public void stack(){setup();b.setLive(true);b.setFormat("[HDTV]","AAC Stereo");layout();
  for(LinearLayout c:new LinearLayout[]{b.format,b.floatingFormat}){same(c,3);assertTrue(c.getChildAt(0) instanceof TextView);assertTrue(c.getChildAt(1) instanceof ImageView);assertTrue(c.getChildAt(2) instanceof ImageView);}
  assertEquals(View.VISIBLE,b.format.getVisibility());assertEquals(View.VISIBLE,b.formatSlot.getVisibility());assertEquals(View.GONE,b.floatingFormat.getVisibility());
  android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(b.format.getWidth(),b.format.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);bm.eraseColor(0xff202020);b.format.draw(new android.graphics.Canvas(bm));
  try(java.io.FileOutputStream o=new java.io.FileOutputStream(System.getProperty("badge.out")+"/badges-live.png")){bm.compress(android.graphics.Bitmap.CompressFormat.PNG,100,o);}catch(Exception e){throw new RuntimeException(e);}
  int W=bm.getWidth(),H=bm.getHeight(),lit=0,audioLit=0,satLit=0; int audioTop=b.format.getChildAt(1).getTop(),audioBot=b.format.getChildAt(1).getBottom();
  for(int y=0;y<H;y++)for(int x=0;x<W;x++){int p=bm.getPixel(x,y); boolean white=((p>>16)&255)>200&&((p>>8)&255)>200&&(p&255)>200; if(white){lit++; if(y>=audioTop&&y<audioBot)audioLit++; if(y<b.format.getChildAt(0).getBottom())satLit++;}}
  assertTrue("white art present "+lit,lit>200); assertTrue("audio art "+audioLit,audioLit>100); 
  assertTrue("SAT text "+satLit,satLit>40);
}
 @Test public void popupOwnedByCaller(){setup();b.setLive(true);assertEquals(View.GONE,b.floatingFormat.getVisibility());
  b.setFormat("[HQ]","AAC Stereo");assertEquals(View.GONE,b.floatingFormat.getVisibility());
  for(int i=0;i<5;i++){b.setFormat("[HQ]","AAC Stereo");assertEquals(View.GONE,b.floatingFormat.getVisibility());}
  b.floatingFormat.setVisibility(View.VISIBLE);View first=b.format.getChildAt(0);
  for(int i=0;i<5;i++){b.setFormat("[HQ]","AAC Stereo");assertEquals(View.VISIBLE,b.floatingFormat.getVisibility());}
  assertSame(first,b.format.getChildAt(0));
  b.setFormat("[HDTV]","AAC Stereo");assertEquals(View.VISIBLE,b.floatingFormat.getVisibility());
  b.floatingFormat.setVisibility(View.GONE);b.setFormat("[SD]","AAC Stereo");assertEquals(View.GONE,b.floatingFormat.getVisibility());
  b.setLive(false);b.setFormat("","");assertEquals(View.GONE,b.floatingFormat.getVisibility());assertEquals(View.GONE,b.formatSlot.getVisibility());
  b.setFormat("[HQ]","");assertEquals(View.GONE,b.floatingFormat.getVisibility());assertEquals(View.VISIBLE,b.formatSlot.getVisibility());}
 @Test public void unknownGone(){setup();b.setLive(true);b.setFormat("","");layout();same(b.format,1);b.setFormat("","MP3 Stereo");layout();same(b.format,2);b.setFormat("[SD]","mystery");layout();same(b.format,2);
  b.setLive(false);b.setFormat("","");layout();assertEquals(0,b.format.getChildCount());assertEquals(View.GONE,b.format.getVisibility());assertEquals(View.GONE,b.formatSlot.getVisibility());assertEquals(View.GONE,b.floatingFormat.getVisibility());
  b.setFormat("[HQ]","");layout();same(b.format,1);assertFalse(b.format.getChildAt(0) instanceof TextView);}
}
'''
with tempfile.TemporaryDirectory(prefix='badge-render-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    for f in (repo/'src/com/android/cts/kitsunebihome').glob('*.java'): shutil.copy(f,pkg)
    for f in (repo/'out/gen').rglob('R.java'):
        q=dst/f.relative_to(repo/'out/gen');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(f,q)
    (pkg/'BadgeRenderTest.java').write_text(test)
    jars=list((repo/'libs/androidx').glob('x/*/classes.jar'))+list((repo/'libs/androidx/jar').glob('*.jar'))+[repo/'libs/classes.jar']
    n0=len(jars)
    dep=lambda i,p:'<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p)
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>').replace('<version>3.2.5</version>','<version>3.2.5</version><configuration><argLine>-Dbadge.out=%s -Drepo.dir=%s</argLine></configuration>'%(out,repo))
    for aar in (Path.home()/'.m2/repository/androidx/test').rglob('*.aar'):
        with zipfile.ZipFile(aar) as z:
            if 'classes.jar' in z.namelist():
                q=work/('aar%d.jar'%len(jars));q.write_bytes(z.read('classes.jar'));jars.append(q)
    pom=pom.replace('</dependencies>',''.join(dep(i,q) for i,q in enumerate(jars) if i>=n0)+'</dependencies>',1)
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-o','-q','test'],cwd=work)
    for report in (work/'target/surefire-reports').glob('*.txt'): print(report.read_text())
print('badge render checks pass; PNG',out/'badges-live.png')
