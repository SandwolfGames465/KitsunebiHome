package com.android.cts.kitsunebihome;

import android.content.*;
import android.graphics.*;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="land")
@LooperMode(LooperMode.Mode.PAUSED)
public class HintStripRobolectricTest {
  MainActivity a; ActivityController<MainActivity> ctl;
  @Before public void boot() {
    Context c=RuntimeEnvironment.getApplication();
    android.content.res.Configuration config = new android.content.res.Configuration(c.getResources().getConfiguration());
    config.uiMode = (config.uiMode & ~android.content.res.Configuration.UI_MODE_TYPE_MASK)
        | android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
    c.getResources().updateConfiguration(config,c.getResources().getDisplayMetrics());
    org.robolectric.Shadows.shadowOf((android.app.UiModeManager)c.getSystemService(Context.UI_MODE_SERVICE))
        .setCurrentModeType(android.content.res.Configuration.UI_MODE_TYPE_TELEVISION);
    c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).commit();
    ShadowSettings.setCanDrawOverlays(true);
    ctl=Robolectric.buildActivity(MainActivity.class).setup(); a=ctl.get();
    assertEquals(android.content.res.Configuration.UI_MODE_TYPE_TELEVISION,
        a.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK);
  }
  @After public void close(){OsdDialog.dismissAll();ctl.pause().stop().destroy();}
  TextView show(String kind) {
    a.getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,kind).commit();
    a.updateHint(); assertEquals(View.VISIBLE,a.hint.getVisibility());
    assertEquals(1,a.hint.getChildCount());return (TextView)a.hint.getChildAt(0);
  }
  ImageSpan[] icons(TextView t) {
    assertTrue(t.getText() instanceof Spanned);
    return ((Spanned)t.getText()).getSpans(0,t.length(),ImageSpan.class);
  }
  @Test public void activeRemoteProfilesUseOwnedVectorsInRealTvStrip() {
    for(String k:new String[]{"firetv","googletv","onn_old","generic"}) {
      TextView t=show(k);
      assertEquals(LastInput.hints(a),t.getText().toString());
      ImageSpan[] spans=icons(t);assertEquals(k.equals("generic")?2:k.equals("firetv")?4:5,spans.length);
      for(ImageSpan s:spans) {
        assertTrue(s.getDrawable() instanceof android.graphics.drawable.VectorDrawable);
        assertTrue(s.getDrawable().getBounds().width()>0);
      }
      t.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.AT_MOST),
          View.MeasureSpec.makeMeasureSpec(200,View.MeasureSpec.AT_MOST));
      t.layout(0,0,t.getMeasuredWidth(),t.getMeasuredHeight());
      assertTrue(t.getWidth()>0);assertTrue(t.getHeight()>0);
      t.draw(new Canvas(Bitmap.createBitmap(t.getWidth(),t.getHeight(),Bitmap.Config.ARGB_8888)));
    }
  }
  @Test public void controllerFamiliesKeepOriginalGeometryAndNoRemoteIcons() {
    for(String k:new String[]{"xbox","xbox360","ds4","ds3","gamepad"}) {
      TextView t=show(k);assertEquals(LastInput.hints(a),t.getText().toString());
      assertEquals(0,icons(t).length);
      if(k.startsWith("ds")) assertEquals(4,((Spanned)t.getText()).getSpans(0,t.length(),ControllerGlyphs.Shape.class).length);
    }
  }
  @Test public void profileSwitchReusesLabelAndTouchRemovesStripWithoutFocusTargets() {
    TextView t=show("googletv");assertFalse(t.isFocusable());assertEquals(5,icons(t).length);
    a.getSharedPreferences("k",0).edit().putString("remoteProfile","onn_old").commit();
    assertSame(t,show("googletv"));assertEquals(LastInput.hints(a),t.getText().toString());
    assertSame(t,show("firetv"));assertEquals(4,icons(t).length);
    a.getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"touch").commit();
    a.updateHint();assertEquals(View.GONE,a.hint.getVisibility());
  }
}
