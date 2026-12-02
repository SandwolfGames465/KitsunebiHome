package com.android.cts.kitsunebihome;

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

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w411dp-h800dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class HeaderToggleRobolectricTest {
  MainActivity a; ActivityController<MainActivity> c;
  void start(Boolean hs,Boolean hf,int widget){
    Context app=RuntimeEnvironment.getApplication();
    android.content.SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("homeApps","");
    if(hs!=null)e.putBoolean("hideSearch",hs);if(hf!=null)e.putBoolean("hideShop",hf);if(widget>=0)e.putInt("searchWidget",widget);e.commit();
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
  }
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  static View find(View v,String s){if(v instanceof TextView && ((TextView)v).getText().toString().contains(s))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=find(g.getChildAt(i),s);if(f!=null)return f;}}return null;}
  boolean searchShown(){return find(a.getWindow().getDecorView(),"Search Device")!=null;}
  boolean inTabRow(View v){for(View p=v;p!=null;p=p.getParent() instanceof View?(View)p.getParent():null)if(p==a.tabScroll)return true;return false;}
  @Test public void defaultsShowSearchAndShop(){start(null,null,-1);assertTrue(searchShown());assertNotNull(a.shopButton);assertNotNull(a.nowPlaying);}
  @Test public void hideShopOnly(){start(false,true,-1);assertTrue(searchShown());assertNull(a.shopButton);}
  @Test public void hideSearchOnlyOneRow(){start(true,false,-1);assertFalse(searchShown());assertNotNull(a.shopButton);
    assertSame(a.tabScroll.getParent(),a.shopButton.getParent());assertTrue(a.shopButton.isShown());}
  @Test public void hideBoth(){start(true,true,-1);assertFalse(searchShown());assertNull(a.shopButton);}
  @Test public void hiddenSearchKeepsWidgetPrefAndStopsNowPlaying(){start(true,false,77);assertEquals(77,a.sp.getInt("searchWidget",-1));assertFalse(a.nowPlaying==null?false:a.nowPlaying.running);
    c.pause().stop();c.start().resume();drain();assertFalse(a.nowPlaying==null?false:a.nowPlaying.running);assertEquals(77,a.sp.getInt("searchWidget",-1));}
  @Test public void toggleBackRestores(){start(false,false,-1);assertTrue(searchShown());
    a.sp.edit().putBoolean("hideSearch",true).commit();a.reloadFromPrefs();drain();assertFalse(searchShown());
    a.sp.edit().putBoolean("hideSearch",false).commit();a.reloadFromPrefs();drain();assertTrue(searchShown());}
  @Test @Config(qualifiers="w240dp-h320dp-mdpi") public void compactDefaultsHideSearchShopAndMenu(){
    start(null,null,-1);assertTrue(a.compact());assertFalse(searchShown());assertNull(a.shopButton);
    assertEquals(1,((ViewGroup)a.tabScroll.getParent()).getChildCount());}
  @Test @Config(qualifiers="w240dp-h320dp-mdpi") public void compactExplicitShopStaysVisibleNoMenu(){
    start(null,false,-1);assertTrue(a.compact());assertNotNull(a.shopButton);assertEquals(2,((ViewGroup)a.tabScroll.getParent()).getChildCount());}
  @Test @Config(qualifiers="w360dp-h640dp-mdpi") public void nonCompactSmallPhoneKeepsSearch(){start(null,null,-1);assertFalse(a.compact());assertTrue(searchShown());}
}
