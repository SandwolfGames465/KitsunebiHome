package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.Insets;
import android.os.Looper;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Tablet landscape: hidden navigation bar must reserve zero bottom inset; shown bar reserves exactly its size. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=30,manifest=Config.NONE,shadows=LauncherReturnRobolectricTest.Storage.class,qualifiers="w1356dp-h847dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class TabletImmersiveInsetsTest {
  MainActivity a; ActivityController<MainActivity> c;
  @Before public void boot(){
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("homeApps","").commit();
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
  }
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  /** navShown: bar visible; stable/ignoring-visibility value stays 48 either way, as on a real tablet. */
  WindowInsets insets(boolean navShown,int top){
    WindowInsets.Builder b=new WindowInsets.Builder()
      .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,top,0,0))
      .setInsets(WindowInsets.Type.navigationBars(),navShown?Insets.of(0,0,0,48):Insets.NONE)
      .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,48))
      .setVisible(WindowInsets.Type.navigationBars(),navShown)
      .setVisible(WindowInsets.Type.statusBars(),top>0);
    return b.build();
  }
  View target(){return a.shell!=null?a.shell:a.root;}
  @Test public void hiddenNavReservesZeroThenShownThenHiddenAgain(){
    View v=target();
    v.dispatchApplyWindowInsets(insets(true,24));assertEquals(48,v.getPaddingBottom());assertEquals(24,v.getPaddingTop());
    v.dispatchApplyWindowInsets(insets(false,0));assertEquals(0,v.getPaddingBottom());assertEquals(0,v.getPaddingTop());
    v.dispatchApplyWindowInsets(insets(true,24));assertEquals(48,v.getPaddingBottom());
    v.dispatchApplyWindowInsets(insets(false,0));assertEquals(0,v.getPaddingBottom());
  }
  @Test public void hiddenNavDoesNotUseStableValue(){
    View v=target();v.dispatchApplyWindowInsets(insets(false,0));
    assertEquals(0,v.getPaddingBottom());assertEquals(0,v.getPaddingLeft());assertEquals(0,v.getPaddingRight());
  }
  @Test public void tabletStaysTabletAcrossHideShow(){
    int p=TabletLayout.profile(a.getResources().getConfiguration().smallestScreenWidthDp,false);
    target().dispatchApplyWindowInsets(insets(false,0));
    assertEquals(p,TabletLayout.profile(a.getResources().getConfiguration().smallestScreenWidthDp,false));
  }
}
