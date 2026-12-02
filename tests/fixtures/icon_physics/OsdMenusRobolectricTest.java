package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

/** Real PermissionMenu.show / RemoteButtonsMenu.show windows: full dim root, panel inside the real window, text wrapped, Back closes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w411dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class OsdMenusRobolectricTest {
  MainActivity a;
  void drain(){for(int i=0;i<4;i++){try{Thread.sleep(20);}catch(Exception x){}Shadows.shadowOf(Looper.getMainLooper()).idle();}}
  @After public void after(){OsdDialog.dismissAll();}
  static OsdDialog.PageFrame frameOf(View v){
    if(v instanceof OsdDialog.PageFrame)return (OsdDialog.PageFrame)v;
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){OsdDialog.PageFrame f=frameOf(g.getChildAt(i));if(f!=null)return f;}}
    return null;
  }
  static void textViews(View v,java.util.List<TextView> out){
    if(v instanceof TextView&&v.getVisibility()==View.VISIBLE&&((TextView)v).getText().length()>0)out.add((TextView)v);
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)textViews(g.getChildAt(i),out);}
  }
  void check(boolean permission){
    RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).commit();
    ShadowSettings.setCanDrawOverlays(true);
    a=Robolectric.buildActivity(MainActivity.class).setup().get();drain();
    if(permission)PermissionMenu.show(a);else RemoteButtonsMenu.show(a);
    drain();
    assertEquals("one dialog open",1,OsdDialog.OPEN.size());
    OsdDialog d=OsdDialog.OPEN.get(0);assertTrue(d.isShowing());
    WindowManager.LayoutParams lp=d.getWindow().getAttributes();
    assertEquals("window width MATCH_PARENT",WindowManager.LayoutParams.MATCH_PARENT,lp.width);
    assertEquals("window height MATCH_PARENT",WindowManager.LayoutParams.MATCH_PARENT,lp.height);
    DisplayMetrics m=a.getResources().getDisplayMetrics();int W=m.widthPixels,H=m.heightPixels;
    View decor=d.getWindow().getDecorView();
    decor.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(H,View.MeasureSpec.EXACTLY));
    decor.layout(0,0,W,H);
    OsdDialog.PageFrame f=frameOf(decor);assertNotNull("page frame in real window",f);
    int[] o=new int[2];f.getLocationInWindow(o);
    assertEquals(W,f.getWidth());assertEquals(H,f.getHeight());
    View panel=f.panel;float dd=m.density;int margin=(int)(16*dd);
    assertTrue("left "+panel.getLeft(),panel.getLeft()>=margin);
    assertTrue("right "+panel.getRight()+" of "+W,panel.getRight()<=W-margin);
    assertTrue("top "+panel.getTop(),panel.getTop()>=margin);
    assertTrue("bottom "+panel.getBottom()+" of "+H,panel.getBottom()<=H-margin);
    assertEquals("centered x",panel.getLeft(),W-panel.getRight());
    java.util.List<TextView> tv=new java.util.ArrayList<TextView>();textViews(panel,tv);assertFalse(tv.isEmpty());
    int[] pl=new int[2];panel.getLocationInWindow(pl);
    for(TextView t:tv){int[] tl=new int[2];t.getLocationInWindow(tl);
      assertTrue("text left "+t.getText(),tl[0]>=pl[0]);
      assertTrue("text right "+t.getText()+" "+(tl[0]+t.getWidth())+" > "+(pl[0]+panel.getWidth()),tl[0]+t.getWidth()<=pl[0]+panel.getWidth());}
    d.back();drain();
    assertFalse("Back closes",d.isShowing());assertTrue(OsdDialog.OPEN.isEmpty());
  }
  static final String PHONE="w411dp-h800dp-xhdpi",TABLET="w1356dp-h847dp-land-mdpi",TV="w960dp-h540dp-land-xhdpi",C_P="w240dp-h320dp-mdpi",C_L="w320dp-h240dp-land-mdpi";
  @Test @Config(qualifiers=PHONE) public void permPhone(){check(true);}
  @Test @Config(qualifiers=PHONE) public void remotePhone(){check(false);}
  @Test @Config(qualifiers=TABLET) public void permTablet(){check(true);}
  @Test @Config(qualifiers=TABLET) public void remoteTablet(){check(false);}
  @Test @Config(qualifiers=TV) public void permTv(){check(true);}
  @Test @Config(qualifiers=TV) public void remoteTv(){check(false);}
  @Test @Config(qualifiers=C_P) public void permCompactPortrait(){check(true);}
  @Test @Config(qualifiers=C_L) public void remoteCompactLandscape(){check(false);}
  @Test @Config(qualifiers=C_P) public void remoteCompactPortrait(){check(false);}
  @Test @Config(qualifiers=C_L) public void permCompactLandscape(){check(true);}
}
