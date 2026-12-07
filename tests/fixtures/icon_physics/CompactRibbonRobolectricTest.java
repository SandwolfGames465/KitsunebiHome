package com.android.cts.kitsunebihome;

import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;

/** Source/view-model and synthetic input evidence only, not a physical flip-phone render. */
public class CompactRibbonRobolectricTest extends CompactLayoutRobolectricTest {
  long clock=1000;
  void press(int code){long down=clock+=100;a.dispatchKeyEvent(new KeyEvent(down,down,0,code,0));a.dispatchKeyEvent(new KeyEvent(down,down+20,1,code,0));}
  TextView label(int at){return (TextView)a.hint.getChildAt(at);}
  @After public void closeOverlay(){GlobalOsd.dismiss();}
  @Test public void visibleRibbonUsesApprovedSlotsAndNeverStealsFocus(){
    a.updateHint();assertEquals(View.VISIBLE,a.hint.getVisibility());assertEquals(3,a.hint.getChildCount());
    assertEquals("Notifications",label(0).getText().toString());assertEquals("OK",label(1).getText().toString());assertEquals("Settings",label(2).getText().toString());
    for(int i=0;i<3;i++){
      TextView v=label(i);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)v.getLayoutParams();
      assertEquals(0,p.width);assertEquals(i==0?112f:i==1?40f:88f,p.weight,0f);assertEquals(23,p.height);assertFalse("label must not be a D-pad destination",v.isFocusable());
    }
    assertTrue(label(0).isClickable());assertFalse(label(1).isClickable());assertTrue(label(2).isClickable());
  }
  @Test public void defaultPhysicalLeftReleaseOpensNotificationsAndAssignedTargetSurvivesRebuild(){
    press(KeyEvent.KEYCODE_SOFT_LEFT);assertEquals("notifications",a.cur);
    CompactTarget.set(a,"tab:files");a.updateHint();assertEquals("Files",label(0).getText().toString());
    a.build();assertEquals("Files",label(0).getText().toString());press(KeyEvent.KEYCODE_SOFT_LEFT);assertEquals("files",a.cur);
  }
  @Test public void touchLeftUsesSameAssignmentAndRightOpensControlPanel(){
    CompactTarget.set(a,"tab:files");a.updateHint();assertTrue(label(0).performClick());assertEquals("files",a.cur);
    GlobalOsd.dismiss();assertTrue(label(2).performClick());assertTrue(GlobalOsd.visible());
  }
  @Test public void physicalRightOpensControlPanel(){
    GlobalOsd.dismiss();assertFalse(GlobalOsd.visible());press(KeyEvent.KEYCODE_SOFT_RIGHT);assertTrue(GlobalOsd.visible());
  }
  @Test public void centerOkClicksFocusedContentInsteadOfRibbon(){
    final int[] clicked={0};Button button=new Button(a);button.setText("content");button.setOnClickListener(v->clicked[0]++);
    a.root.addView(button,new LinearLayout.LayoutParams(120,40));
    View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(240,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY));decor.layout(0,0,240,320);
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertTrue(button.requestFocus());org.robolectric.Shadows.shadowOf(a).setCurrentFocus(button);
    a.updateHint();assertSame(button,a.root.findFocus());
    press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,clicked[0]);assertSame(button,a.root.findFocus());
  }
  @Test public void pauseCannotCompleteAnOldPhysicalSoftkey(){
    long down=clock+=100;a.dispatchKeyEvent(new KeyEvent(down,down,0,KeyEvent.KEYCODE_SOFT_LEFT,0));
    controller.pause().resume();a.dispatchKeyEvent(new KeyEvent(down,down+20,1,KeyEvent.KEYCODE_SOFT_LEFT,0));
    assertEquals("home",a.cur);
  }
}
