package com.android.cts.kitsunebihome;

import android.graphics.Insets;
import android.view.WindowInsets;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

/** Same launcher scenarios on API 34 using WindowInsetsController. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w960dp-h540dp-land-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ImmersiveBarsApi34Test extends ImmersiveBarsRobolectricTest {
  /** Framework limit: Robolectric cannot synthesize OS inset traversal; insets are dispatched by hand, decorFits is read from the real PhoneWindow. */
  WindowInsets full(int status,int nav,int ime,int cutTop){
    return new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(),Insets.of(0,status,0,0)).setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,nav))
      .setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,ime)).setVisible(WindowInsets.Type.ime(),ime>0).setSystemWindowInsets(Insets.of(0,Math.max(status,cutTop),0,Math.max(nav,ime))).setInsets(WindowInsets.Type.displayCutout(),Insets.of(0,cutTop,0,0)).build();
  }
  void kind(String k){RuntimeEnvironment.getApplication().getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,k).commit();a.updateHint();}
  @Test public void decorFitsTransitionsFalseThenRestoredTrueAcrossCycles(){
    start("touch");
    for(int i=0;i<3;i++){
      kind("generic");assertTrue(hidden());
      // Real window state: decor no longer fits system windows while hidden (read back from the actual Window attributes).
      assertFalse(decorFits());
      touch();assertFalse(hidden());assertTrue(decorFits());
    }
  }
  boolean decorFits(){try{java.lang.reflect.Field f=Class.forName("com.android.internal.policy.PhoneWindow").getDeclaredField("mDecorFitsSystemWindows");f.setAccessible(true);return f.getBoolean(a.getWindow());}catch(Exception e){throw new AssertionError(e);}}
  @Test public void imeAndCutoutInsetsStillPadRootWhileImmersive(){
    start("touch");kind("generic");assertTrue(hidden());
    a.root.dispatchApplyWindowInsets(full(0,0,400,60));layout();
    assertTrue("ime bottom must reach root, was "+a.root.getPaddingBottom(),a.root.getPaddingBottom()>=400);
    assertTrue("cutout top must reach root, was "+a.root.getPaddingTop(),a.root.getPaddingTop()>=60);
    a.root.dispatchApplyWindowInsets(full(0,0,0,0));layout();
    assertEquals(0,a.root.getPaddingBottom());assertEquals(0,a.root.getPaddingTop());
  }
  @Test public void imeAndCutoutPreservedAfterRestoreToo(){
    start("generic");touch();assertFalse(hidden());
    a.root.dispatchApplyWindowInsets(full(48,96,400,60));layout();
    assertTrue(a.root.getPaddingBottom()>=400);assertTrue(a.root.getPaddingTop()>=60);
  }
  @Test public void controlHarnessInsetsReachAPlainFitsRoot(){
    start("touch");android.widget.FrameLayout f=new android.widget.FrameLayout(a);f.setFitsSystemWindows(true);
    f.dispatchApplyWindowInsets(full(0,0,400,60));
    assertEquals(60,f.getPaddingTop());assertEquals(400,f.getPaddingBottom());
  }
}
