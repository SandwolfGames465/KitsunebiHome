package com.android.cts.kitsunebihome;

import android.content.Intent;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w320dp-h480dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class RemoteLearningFocusRobolectricTest {
  RemoteButtonsActivity activity;
  RemoteButtonsMenu menu;
  @After public void cleanup(){if(activity!=null)activity.finish();OsdDialog.dismissAll();RemoteLearning.cancel();}
  void open(boolean overlay){
    ShadowSettings.setCanDrawOverlays(overlay);
    HomeKeyService.connected=false;HomeKeyService.instance=null;
    activity=Robolectric.buildActivity(RemoteButtonsActivity.class,new Intent().putExtra("first",true)).setup().get();
    if(overlay){menu=new RemoteButtonsMenu(activity);menu.open();assertTrue(menu.dialog.isShowing());}
    else menu=activity.learningPage;
    layout();
  }
  void layout(){
    View decor=(menu.dialog==null?activity.getWindow():menu.dialog.getWindow()).getDecorView();
    decor.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY));
    decor.layout(0,0,320,480);
  }
  ScrollView scroll(){
    ViewParent p=menu.list.getParent();
    while(p!=null && !(p instanceof ScrollView))p=p.getParent();
    return (ScrollView)p;
  }
  String late(){return RemoteMap.NAMES[RemoteMap.NAMES.length-1];}
  View tagged(String suffix){return menu.list.findViewWithTag(late()+suffix);}
  void assertRow(){
    layout();assertSame(tagged("/learn"),menu.list.findFocus());
    assertTrue("must not snap to top",scroll().getScrollY()>0);
    assertVisible(tagged("/learn"));
  }
  void assertVisible(View v){
    android.graphics.Rect r=new android.graphics.Rect(0,0,v.getWidth(),v.getHeight());
    ScrollView s=scroll();s.offsetDescendantRectToMyCoords(v,r);
    assertTrue("must intersect scroll viewport: "+r+" at "+s.getScrollY(),r.bottom>s.getScrollY() && r.top<s.getScrollY()+s.getHeight());
  }
  void exercise(boolean overlay){
    open(overlay);assertEquals(0,scroll().getScrollY());
    View learn=tagged("/learn");learn.performClick();assertRow();
    assertSame(learnCard(),menu.learnMsg.getParent());
    assertVisible(menu.learnMsg);
    menu.render();assertRow();
    tagged("/learn").performClick();assertNull(menu.learnFor);assertRow();
    tagged("/learn").performClick();
    menu.captureKey(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_F7));
    assertNull(menu.learnFor);assertRow();
    View left=tagged("/learn").focusSearch(View.FOCUS_LEFT);assertSame(tagged("/enabled"),left);
    assertTrue(left.requestFocus());menu.render();layout();assertSame(tagged("/enabled"),menu.list.findFocus());
  }
  ViewParent learnCard(){return tagged("/learn").getParent().getParent();}
  @Test public void permissionFreePageKeepsOffscreenRowThroughLearningAndRebuild(){exercise(false);}
  @Test public void overlayKeepsOffscreenRowThroughLearningAndRebuild(){exercise(true);}
}
