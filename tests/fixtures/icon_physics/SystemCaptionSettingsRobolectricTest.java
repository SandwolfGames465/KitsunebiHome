package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.provider.Settings;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
public class SystemCaptionSettingsRobolectricTest {
  Activity a;
  @Before public void setup(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);a=Robolectric.buildActivity(Activity.class).setup().get();}
  @After public void cleanup(){OsdDialog.dismissAll();a.finish();}
  void resolveCaption(){
    ResolveInfo r=new ResolveInfo();r.activityInfo=new ActivityInfo();
    r.activityInfo.packageName="settings.test";r.activityInfo.name="CaptionActivity";
    shadowOf(a.getPackageManager()).addResolveInfoForIntent(new Intent(Settings.ACTION_CAPTIONING_SETTINGS),r);
  }
  void assertAction(String action){
    Intent i=shadowOf(a).getNextStartedActivity();assertNotNull(i);assertEquals(action,i.getAction());
    assertTrue((i.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
    assertFalse(new java.io.File(a.getFilesDir(),"captions_on.txt").exists());
  }
  @Test public void captionIntentWhenResolvable(){resolveCaption();SystemCaptionSettings.open(a);assertAction(Settings.ACTION_CAPTIONING_SETTINGS);}
  @Test public void accessibilityFallback(){SystemCaptionSettings.open(a);assertAction(Settings.ACTION_ACCESSIBILITY_SETTINGS);}
  @Test public void actualTopLevelRoute(){
    resolveCaption();
    for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(a))assertNotEquals("captions",e.section);
    for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(a))assertNotEquals("captions",e.section);
    LauncherControls.open(a,"kitsunebi");
    assertTrue(clickLabel(OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1).body,"Live TV Settings"));
    assertTrue(click(OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1).body));
    assertAction(Settings.ACTION_CAPTIONING_SETTINGS);
  }
  boolean clickLabel(View v,String label){
    if(v instanceof TextView && label.contentEquals(((TextView)v).getText()))return v.performClick();
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(clickLabel(g.getChildAt(i),label))return true;}
    return false;
  }
  boolean click(View v){
    if(v instanceof TextView && "Closed Captions...".contentEquals(((TextView)v).getText()))return v.performClick();
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(click(g.getChildAt(i)))return true;}
    return false;
  }
  @Test public void actualLiveSettingsRoute(){
    resolveCaption();LauncherControls.open(a,"live");assertFalse(OsdDialog.OPEN.isEmpty());
    assertTrue(click(OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1).getWindow().getDecorView()));
    assertAction(Settings.ACTION_CAPTIONING_SETTINGS);
  }
}
