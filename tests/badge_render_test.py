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
   try{ for(java.lang.reflect.Field f:R.drawable.class.getFields()){ if(f.getInt(null)!=id)continue; String n=f.getName(); String repo=System.getProperty("repo.dir");
     if(n.startsWith("audio_flag_")){ android.graphics.Bitmap bm=android.graphics.BitmapFactory.decodeFile(repo+"/res/drawable-nodpi/"+n+".png"); if(bm==null) throw new RuntimeException(n); return new android.graphics.drawable.BitmapDrawable(activity.getResources(),bm); }
     String x=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(repo+"/res/drawable/"+n+".xml")));
     java.util.regex.Matcher w=java.util.regex.Pattern.compile("android:width=\"(\\d+)dp").matcher(x), hh=java.util.regex.Pattern.compile("android:height=\"(\\d+)dp").matcher(x);
     if(!w.find()||!hh.find()) throw new RuntimeException(n);
     android.graphics.Bitmap bm=android.graphics.Bitmap.createBitmap(Integer.parseInt(w.group(1))*10,Integer.parseInt(hh.group(1))*10,android.graphics.Bitmap.Config.ARGB_8888); bm.eraseColor(0xffffffff);
     return new android.graphics.drawable.BitmapDrawable(activity.getResources(),bm); }
   }catch(Exception e){throw new RuntimeException(e);} throw new RuntimeException("no id "+id); } }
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
 void geo(){LinearLayout row=(LinearLayout)b.view.getChildAt(1);View st=row.getChildAt(0),mid=row.getChildAt(1),slot=row.getChildAt(2);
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
print('badge render checks pass; PNG',out/'badges-live.png')
