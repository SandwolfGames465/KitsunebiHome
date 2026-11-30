package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.os.Looper;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Live accent change on the real MainActivity must not rebuild: root, focus and open OSD survive. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class AccentLiveRefreshRobolectricTest {
  @Before public void p(){ShadowSettings.setCanDrawOverlays(true);}
  @After public void r(){Accent.publish(Accent.ORANGE,false);}
  static View firstFocusable(View v){if(v.isFocusable()&&v.getVisibility()==View.VISIBLE)return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=firstFocusable(g.getChildAt(i));if(f!=null)return f;}}return null;}
  @Test @Config(sdk=28) public void wallpaperChangeKeepsRootFocusAndOsd(){
    RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("homeApps","").commit();
    ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup().visible();MainActivity a=c.get();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    View root=a.root;View f=firstFocusable(root);assertNotNull(f);f.requestFocus();View focused=a.getCurrentFocus();
    TabManagement.show(a);Shadows.shadowOf(Looper.getMainLooper()).idle();Dialog d=ShadowDialog.getLatestDialog();assertNotNull(d);
    assertTrue(Accent.publish(0xff44aa88,true));a.accentChanged();Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertSame("no rebuild",root,a.root);assertSame(focused,a.getCurrentFocus());assertSame(d,ShadowDialog.getLatestDialog());assertTrue(d.isShowing());
    c.pause().stop().destroy();
  }
  @Test public void systemAccentWinsOnApi31AndWallpaperIsFallbackOnly(){
    assertEquals(0xff112233,Accent.choose(34,0x00112233,0xff0b2a6b));
    assertNotEquals(Accent.ORANGE,Accent.choose(34,0,0xff0b2a6b));assertEquals(Accent.ORANGE,Accent.choose(30,0xff112233,0xff0b2a6b));
    Accent.publish(0xff44aa88,true);assertEquals(Accent.lighten(0xff44aa88),Accent.light());
    Accent.publish(Accent.ORANGE,false);assertEquals(0xffffb54a,Accent.light());
  }
}
