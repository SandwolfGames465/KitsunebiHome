#!/usr/bin/env python3
"""Real SurfaceView wiring test for PlayerSurfaces (Robolectric API28, fake IVLCVout). Copies only the helper."""
import zipfile, os, shutil, subprocess, tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
out=repo/'out/player-surfaces'; out.mkdir(parents=True,exist_ok=True)
test=r'''
package com.android.cts.kitsunebihome;
import android.app.Activity; import android.view.*; import android.widget.*; import org.junit.*; import static org.junit.Assert.*;
import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*;
import org.videolan.libvlc.interfaces.IVLCVout; import java.lang.reflect.*; import java.util.*; import java.time.Duration; import android.os.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE) @LooperMode(LooperMode.Mode.PAUSED)
public class PlayerSurfacesTest {
 final List<String> calls=new ArrayList<String>(); final List<Object> args=new ArrayList<Object>(); boolean attached;
 IVLCVout fake(){ return (IVLCVout)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{IVLCVout.class},new InvocationHandler(){
  public Object invoke(Object p,Method m,Object[] a){ String n=m.getName();
   if(n.equals("areViewsAttached")) return attached;
   calls.add(n); args.add(a==null?null:a[0]); if(n.equals("attachViews")) attached=true;
   if(m.getReturnType()==boolean.class) return false; return null; }}); }
 Object field(Object o,String n)throws Exception{Field f=SurfaceView.class.getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 int fmt(SurfaceView v)throws Exception{Object h=v.getHolder();for(Class<?> c=h.getClass();c!=null;c=c.getSuperclass()){try{Field f=c.getDeclaredField("requestedFormat");f.setAccessible(true);return f.getInt(h);}catch(NoSuchFieldException e){}}StringBuilder sb=new StringBuilder();for(Class<?> c=h.getClass();c!=null;c=c.getSuperclass())for(Field f:c.getDeclaredFields())sb.append(c.getSimpleName()+"."+f.getName()+" ");throw new AssertionError(sb.toString());}
 @Test public void wiring()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get(); FrameLayout root=new FrameLayout(a); View cover=new View(a); root.addView(cover);
  PlayerSurfaces s=new PlayerSurfaces(a); s.addTo(root);
  assertSame(s.video,root.getChildAt(0)); assertSame(s.subtitles,root.getChildAt(1)); assertSame(cover,root.getChildAt(2));
  for(SurfaceView v:new SurfaceView[]{s.video,s.subtitles}){assertFalse(v.isFocusable());assertFalse(v.isClickable());assertFalse(v.isFocusableInTouchMode());assertEquals(View.VISIBLE,v.getVisibility());}
  assertEquals(-1,((Integer)field(s.subtitles,"mSubLayer")).intValue()); assertTrue(((Integer)field(s.video,"mSubLayer"))<-1);
  assertEquals(android.graphics.PixelFormat.TRANSLUCENT,fmt(s.subtitles));
  IVLCVout out=fake(); IVLCVout.OnNewVideoLayoutListener l=new IVLCVout.OnNewVideoLayoutListener(){public void onNewVideoLayout(IVLCVout v,int w,int h,int vw,int vh,int sn,int sd){}};
  assertTrue(s.attach(out,l));
  assertEquals(Arrays.asList("setVideoView","setSubtitlesView","attachViews"),calls);
  assertSame(s.video,args.get(0)); assertSame(s.subtitles,args.get(1)); assertSame(l,args.get(2));
  assertFalse(s.attach(out,l)); assertEquals(3,calls.size());
  s.resize(640,360);
  for(SurfaceView v:new SurfaceView[]{s.video,s.subtitles}){assertEquals(640,v.getLayoutParams().width);assertEquals(360,v.getLayoutParams().height);assertEquals(Gravity.CENTER,((FrameLayout.LayoutParams)v.getLayoutParams()).gravity);}
 }
 @Test public void repeatedDimensionsDoNotRequestLayoutOrChangeSurfaceParameters()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();FrameLayout root=new FrameLayout(a);
  PlayerSurfaces s=new PlayerSurfaces(a);s.addTo(root);s.resize(640,360);
  Object videoParams=s.video.getLayoutParams(),subtitleParams=s.subtitles.getLayoutParams();
  PlayerSurfaces.configureObservations(1234,60000);
  for(int n=0;n<10000;n++)s.resize(640,360);
  String snap=PlayerSurfaces.observationSnapshot();assertTrue(snap,snap.contains("resize-requests=10000 matched-size-changes=0"));
  assertSame(videoParams,s.video.getLayoutParams());assertSame(subtitleParams,s.subtitles.getLayoutParams());
  s.resize(320,180);snap=PlayerSurfaces.observationSnapshot();assertTrue(snap,snap.contains("matched-size-changes=1"));
  // Reconfiguring the same consent session does not erase its observations.
  PlayerSurfaces.configureObservations(1234,60000);assertEquals(snap,PlayerSurfaces.observationSnapshot());
  PlayerSurfaces.configureObservations(0,0);s.resize(160,90);assertEquals(snap,PlayerSurfaces.observationSnapshot());
  PlayerSurfaces.configureObservations(1235,1);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2));
  s.resize(80,45);assertTrue(PlayerSurfaces.observationSnapshot().contains("resize-requests=0 matched-size-changes=0"));
 }

}
'''
act=(repo/'src/com/android/cts/kitsunebihome/PlayerActivity.java').read_text()
a=act.index('surfaces = new PlayerSurfaces(this); surfaces.addTo(root);')
assert a<act.index('cover = new View(this)') and a<act.index('banner = new PlayerBanner(this, root)')
assert 'surfaces.attach(out, this)' in act and 'surfaces.resize(vw, vh)' in act
assert 'setVideoView' not in act and 'setSubtitlesView' not in act and 'attachViews' not in act
assert '--vout' not in act and 'vout=' not in act.replace('getVLCVout=','')
with tempfile.TemporaryDirectory(prefix='badge-render-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    shutil.copy(repo/'src/com/android/cts/kitsunebihome/PlayerSurfaces.java',pkg)
    (pkg/'PlayerSurfacesTest.java').write_text(test)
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
print('player surfaces checks pass')
