package com.android.cts.kitsunebihome;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Hosted widget remote focus shell, API 28. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class WidgetFocusRobolectricTest {
  Context c=RuntimeEnvironment.getApplication();
  LinearLayout row; MainActivity.LPFrame w1,w2; Button b1,b2; EditText edit; View before,after; int clicks;
  void build(){
    row=new LinearLayout(c);row.setOrientation(LinearLayout.VERTICAL);
    before=new Button(c);after=new Button(c);
    w1=shell(true);w2=shell(false);
    row.addView(before);row.addView(w1);row.addView(w2);row.addView(after);
    android.app.Activity act=Robolectric.buildActivity(android.app.Activity.class).setup().get();act.setContentView(row,new ViewGroup.LayoutParams(400,800));
    row.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY));row.layout(0,0,400,800);
  }
  MainActivity.LPFrame shell(boolean rich){
    MainActivity.LPFrame f=new MainActivity.LPFrame(c).asShell();
    AppWidgetHostView hv=new AppWidgetHostView(c);LinearLayout in=new LinearLayout(c);
    if(rich){b1=new Button(c);b2=new Button(c);edit=new EditText(c);in.addView(b1);in.addView(b2);in.addView(edit);b1.setOnClickListener(new View.OnClickListener(){public void onClick(View v){clicks++;}});}
    else{TextView t=new TextView(c);t.setClickable(true);t.setFocusable(false);t.setOnClickListener(new View.OnClickListener(){public void onClick(View v){clicks+=10;}});in.addView(t);}
    hv.addView(in);f.addView(hv,new FrameLayout.LayoutParams(-1,-1));f.setLayoutParams(new LinearLayout.LayoutParams(-1,200));return f;
  }
  KeyEvent k(int code,int a){return new KeyEvent(a,code);}
  @Test public void shellIsOneStopDescendantsBlocked(){
    build();assertTrue(w1.isFocusable());assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w1.getDescendantFocusability());
    before.requestFocus();View n=before.focusSearch(View.FOCUS_DOWN);assertSame(w1,n);
    w1.requestFocus();assertSame(w2,w1.focusSearch(View.FOCUS_DOWN));
    w2.requestFocus();assertSame(after,w2.focusSearch(View.FOCUS_DOWN));
  }
  @Test public void okEntersBackExitsAndKeyUpsConsumed(){
    build();w1.requestFocus();
    assertTrue(w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));
    assertTrue(w1.entered);assertTrue(b1.hasFocus());
    assertTrue(w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP)));
    assertSame(b2,b1.focusSearch(View.FOCUS_RIGHT));
    assertTrue(w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN)));
    assertFalse(w1.entered);assertTrue(w1.isFocused());assertFalse(b1.hasFocus());assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w1.getDescendantFocusability());
    assertTrue(w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_UP)));
    assertSame(w2,w1.focusSearch(View.FOCUS_DOWN));
  }
  @Test public void noFocusableChildrenOpensClickableOnly(){
    build();w2.requestFocus();w2.dispatchKeyEvent(k(KeyEvent.KEYCODE_BUTTON_A,KeyEvent.ACTION_DOWN));
    assertEquals(10,clicks);assertFalse(w2.entered);assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w2.getDescendantFocusability());
  }
  @Test public void dynamicChildrenStayBlockedUntilEntered(){
    build();Button nb=new Button(c);((ViewGroup)((ViewGroup)w1.getChildAt(0)).getChildAt(0)).addView(nb);
    assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w1.getDescendantFocusability());before.requestFocus();assertSame(w1,before.focusSearch(View.FOCUS_DOWN));
  }
  @Test public void touchStillWorksAndShellKeysIgnoredWhenNotFocused(){
    build();long t=1;MotionEvent d=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,5,5,0);
    b1.performClick();assertEquals(1,clicks);d.recycle();
    assertFalse(w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN)));
    before.requestFocus();assertFalse(w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));assertFalse(w1.entered);
  }
  @Test public void detachResetsEntered(){
    build();w1.requestFocus();w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN));assertTrue(w1.entered);
    w1.onDetachedFromWindow();assertFalse(w1.entered);assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w1.getDescendantFocusability());
  }
  @Test public void pagesAreIsolated(){
    build();w1.requestFocus();w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN));
    assertFalse(w2.entered);assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w2.getDescendantFocusability());
  }
  @Test public void touchDownAllowsEditTextFocusThenDpadIsNotTrapped(){
    build();long t=1;
    MotionEvent d=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,5,5,0);d.setSource(InputDevice.SOURCE_TOUCHSCREEN);
    w1.dispatchTouchEvent(d);d.recycle();
    assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS,w1.getDescendantFocusability());
    assertTrue(edit.requestFocus());assertTrue(edit.hasFocus());
    w1.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.ACTION_DOWN));
    assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,w1.getDescendantFocusability());assertFalse(w1.entered);
  }
  @Test public void heldOkRepeatsOpenOnceAndUpSwallowed(){
    build();w2.requestFocus();
    assertTrue(w2.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));
    assertTrue(w2.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));
    assertTrue(w2.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));
    assertEquals(10,clicks);
    assertTrue(w2.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP)));
  }
  @Test public void plainFrameIsNotAShell(){
    build();MainActivity.LPFrame p=new MainActivity.LPFrame(c);
    assertFalse(p.isFocusable());assertEquals(ViewGroup.FOCUS_BEFORE_DESCENDANTS,p.getDescendantFocusability());
  }
}
