package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class DockColumnsRobolectricTest {
  // Real production overlay menus deliberately fail closed without one of their actual capabilities.
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}

  MainActivity a; ActivityController<MainActivity> c;
  void start(boolean hide,Integer cols){
    Context app=RuntimeEnvironment.getApplication();
    android.content.SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",hide).putString("homeApps","");
    if(cols!=null)e.putInt("dockCols",cols);e.commit();boot();
  }
  void boot(){c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();}
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);Dialog d=ShadowDialog.getLatestDialog();if(d!=null)d.dismiss();}
  static View find(View v,String s){if(v instanceof TextView && ((TextView)v).getText().toString().contains(s))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=find(g.getChildAt(i),s);if(f!=null)return f;}}return null;}
  void click(String s){Dialog d=ShadowDialog.getLatestDialog();View t=find(d.getWindow().getDecorView(),s);assertNotNull(s,t);View r=t;while(r!=null&&!r.isClickable())r=(View)r.getParent();assertNotNull("clickable "+s,r);r.performClick();drain();}
  void setViaOsd(int n){TabManagement.show(a);drain();click("Dock columns");assertNotNull(find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),"Dock columns"));click(n+"");}
  void rows(int n){assertEquals(n,a.dockRow1.getColumnCount());assertEquals(n,a.dockRow2.getColumnCount());assertEquals(n,a.dockRow1.getChildCount());assertEquals(n,a.dockRow2.getChildCount());}
  void key(View v,int k){assertTrue(v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,k)));drain();}
  @Test public void defaultIsFive(){start(false,null);assertEquals(5,a.dockCols());rows(5);}
  @Test public void boundariesThreeAndEightViaOsd(){
    start(false,null);setViaOsd(3);assertEquals(3,a.sp.getInt("dockCols",0));rows(3);
    setViaOsd(8);assertEquals(8,a.sp.getInt("dockCols",0));rows(8);
    for(int n=3;n<=8;n++){setViaOsd(n);rows(n);}
  }
  @Test public void outOfRangeStoredValuesClamp(){start(false,2);assertEquals(3,a.dockCols());rows(3);c.pause().stop().destroy();a.sp.edit().putInt("dockCols",99).commit();boot();assertEquals(8,a.dockCols());rows(8);}
  @Test public void persistsAcrossRecreation(){start(false,null);setViaOsd(7);c.pause().stop().destroy();boot();assertEquals(7,a.dockCols());rows(7);}
  @Test public void osdMarksCurrentChoice(){
    start(false,6);TabManagement.show(a);drain();assertNotNull(find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),"Dock columns: 6"));
    click("Dock columns");View d=ShadowDialog.getLatestDialog().getWindow().getDecorView();assertNotNull(find(d,"6 (current)"));assertNotNull(find(d,"3"));assertNotNull(find(d,"8"));assertNull(find(d,"9"));assertNull(find(d,"2 "));
  }
  @Test public void upDownKeepsSameColumnAllCounts(){
    for(int n=3;n<=8;n++){
      if(c!=null){c.pause().stop().destroy();c=null;}
      start(false,n);rows(n);
      for(int col=0;col<n;col++){
        View top=a.dockRow1.getChildAt(col);top.requestFocus();drain();assertTrue(top.isFocused());
        key(top,KeyEvent.KEYCODE_DPAD_DOWN);View below=a.dockRow2.getChildAt(col);assertTrue("n"+n+" down col"+col,below.isFocused());
        key(below,KeyEvent.KEYCODE_DPAD_UP);assertTrue("n"+n+" up col"+col,a.dockRow1.getChildAt(col).isFocused());
      }
    }
  }
  @Test public void partialRowsStillMapSameColumn(){
    start(false,6);a.sp.edit().putString("dock","x.a,,x.b").commit();c.pause().stop().destroy();boot();rows(6);
    for(int col=0;col<6;col++){
      View top=a.dockRow1.getChildAt(col);top.requestFocus();drain();key(top,KeyEvent.KEYCODE_DPAD_DOWN);assertTrue(a.dockRow2.getChildAt(col).isFocused());
      key(a.dockRow2.getChildAt(col),KeyEvent.KEYCODE_DPAD_UP);assertTrue(a.dockRow1.getChildAt(col).isFocused());
    }
  }
  @Test public void storedSlotsBeyondVisibleSurviveColumnChange(){
    start(false,8);a.sp.edit().putString("dock","a,b,c,d,e,f,g,h,i,j,k,l,m,n,o,p").commit();c.pause().stop().destroy();boot();setViaOsd(3);
    assertEquals("a,b,c,d,e,f,g,h,i,j,k,l,m,n,o,p",a.sp.getString("dock",""));rows(3);
  }
  @Test public void hiddenDockStaysHiddenAndKeepsChoice(){
    start(true,7);assertNull(a.dockRow1);assertNull(a.dockRow2);assertEquals(7,a.dockCols());
    TabManagement.show(a);drain();click("Dock columns");click("4");assertNull(a.dockRow1);assertEquals(4,a.sp.getInt("dockCols",0));assertTrue(a.sp.getBoolean("hideDock",false));
  }
}
