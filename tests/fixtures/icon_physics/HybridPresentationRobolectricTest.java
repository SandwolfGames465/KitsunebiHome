package com.android.cts.kitsunebihome;
import android.app.Activity;
import android.content.Context;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
public class HybridPresentationRobolectricTest {
  Activity a;
  @Before public void setup() {
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    a=Robolectric.buildActivity(Activity.class).setup().get();
    a.getSharedPreferences("k",0).edit().clear().commit();
  }
  @After public void cleanup(){OsdDialog.dismissAll();a.finish();}
  boolean click(View v,String label) {
    if(v instanceof TextView && label.contentEquals(((TextView)v).getText()))return v.performClick();
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)
      if(click(((ViewGroup)v).getChildAt(i),label))return true;
    return false;
  }
  @Test public void promptPolicyOnlyUnansweredHybrids() {
    for(DeviceFormFactor.Kind k:DeviceFormFactor.Kind.values())
      for(String value:new String[]{null,"tv","tablet","broken"})
        assertEquals(k==DeviceFormFactor.Kind.HYBRID && !"tv".equals(value) && !"tablet".equals(value),
          HybridPresentationPrompt.needsAnswer(k,value));
  }
  @Test public void actualChoicePersistsOnlyAnswerAndCanBeChanged() {
    android.content.SharedPreferences p=a.getSharedPreferences("k",0);
    p.edit().putString("tabs","home,books,notifications").putBoolean("hideDock",false).commit();
    OsdDialog d=HybridPresentationPrompt.choose(a,null);
    assertTrue(click(d.getWindow().getDecorView(),"TV"));
    assertEquals("tv",p.getString(DevicePresentation.KEY,null));
    d=HybridPresentationPrompt.choose(a,null);
    assertTrue(click(d.getWindow().getDecorView(),"Tablet"));
    assertEquals("tablet",p.getString(DevicePresentation.KEY,null));
    assertEquals("home,books,notifications",p.getString("tabs",null));
    assertFalse(p.getBoolean("hideDock",true));
    assertEquals(3,p.getAll().size());
  }
  @Test public void cancelDoesNotFabricateAnswer() {
    OsdDialog d=HybridPresentationPrompt.choose(a,null);
    assertTrue(click(d.getWindow().getDecorView(),"Back"));
    assertFalse(a.getSharedPreferences("k",0).contains(DevicePresentation.KEY));
  }
  @Test public void verifiedHybridPromptsOnceAndClosesWithOwner() {
    HybridPresentationPrompt prompt=new HybridPresentationPrompt(a);
    int count=OsdDialog.OPEN.size();prompt.maybeShow(DeviceFormFactor.Kind.HYBRID);prompt.maybeShow(DeviceFormFactor.Kind.HYBRID);
    assertEquals(count+1,OsdDialog.OPEN.size());
    prompt.close();assertEquals(count,OsdDialog.OPEN.size());
    prompt.maybeShow(DeviceFormFactor.Kind.HYBRID);
    assertTrue(click(OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1).getWindow().getDecorView(),"TV"));
    prompt.maybeShow(DeviceFormFactor.Kind.HYBRID);assertEquals(count,OsdDialog.OPEN.size());
  }
  @Test public void unknownDeviceNeverPrompts() {
    HybridPresentationPrompt prompt=new HybridPresentationPrompt(a);
    int count=OsdDialog.OPEN.size();prompt.maybeShow();prompt.maybeShow();
    assertEquals(count,OsdDialog.OPEN.size());prompt.close();
  }
}
