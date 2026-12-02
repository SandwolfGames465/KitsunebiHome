package com.android.cts.kitsunebihome;

import android.content.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;

/** Real shared preferences and real settings row callbacks, not native queue-depth assertions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveBufferSettingsRobolectricTest {
  Context c;SharedPreferences prefs;MainActivity a;ActivityController<MainActivity> controller;
  @Before public void boot(){c=RuntimeEnvironment.getApplication();prefs=c.getSharedPreferences("k",0);prefs.edit().clear().putBoolean("permOnboarded",true).commit();ShadowSettings.setCanDrawOverlays(true);controller=Robolectric.buildActivity(MainActivity.class).setup();a=controller.get();}
  @After public void close(){OsdDialog.dismissAll();controller.pause().stop().destroy();}
  TextView find(View v,String text){if(v instanceof TextView&&((TextView)v).getText().toString().contains(text))return (TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView t=find(g.getChildAt(i),text);if(t!=null)return t;}}return null;}
  OsdDialog open(){LivePlaybackSettings.show(a);assertEquals(1,OsdDialog.OPEN.size());return OsdDialog.OPEN.get(0);}
  @Test public void freshAndNeverChosenUpgradeRead7500WithoutWriting(){
    assertFalse(prefs.contains("liveCacheMs"));assertEquals(7500,LivePlaybackSettings.cache(c));
    prefs.edit().putString("tabs","home,apps,live").putBoolean("debugOverlay",true).commit();
    assertEquals(7500,LivePlaybackSettings.cache(c));assertFalse(prefs.contains("liveCacheMs"));
    OsdDialog d=open();assertNotNull(find(d.body,"7500 ms (default)"));assertTrue(d.selectedRow==find(d.body,"7500 ms (default)"));
    d.back();assertFalse(prefs.contains("liveCacheMs"));assertEquals(7500,LivePlaybackSettings.cache(c));
  }
  @Test public void everyPreviouslyExplicitChoiceIncludingOldDefaultIsPreserved(){
    for(int ms:new int[]{1000,3000,5000,7500,10000}){
      prefs.edit().putInt("liveCacheMs",ms).commit();assertEquals(ms,LivePlaybackSettings.cache(c));
      OsdDialog d=open();assertTrue(d.selectedRow==find(d.body,ms+" ms"));d.back();
      assertEquals(ms,prefs.getInt("liveCacheMs",-1));assertEquals(ms,LivePlaybackSettings.cache(c));
    }
  }
  @Test public void actualRowCallbackPersists7500AndRemainsAcrossRecreation(){
    prefs.edit().putInt("liveCacheMs",3000).commit();OsdDialog d=open();
    assertTrue(find(d.body,"7500 ms (default)").performClick());assertEquals(7500,prefs.getInt("liveCacheMs",-1));assertFalse(d.isShowing());
    controller.pause().stop().destroy();controller=Robolectric.buildActivity(MainActivity.class).setup();a=controller.get();
    assertEquals(7500,LivePlaybackSettings.cache(a));d=open();assertTrue(d.selectedRow==find(d.body,"7500 ms (default)"));
    assertTrue(find(d.body,"3000 ms").performClick());assertEquals(3000,LivePlaybackSettings.cache(a));
  }
}
