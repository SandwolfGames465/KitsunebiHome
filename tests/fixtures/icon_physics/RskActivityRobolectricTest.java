package com.android.cts.kitsunebihome;
import android.view.*;import org.junit.*;import static org.junit.Assert.*;
public class RskActivityRobolectricTest extends CompactLayoutRobolectricTest {
 KeyEvent e(long d,long t,int action,int repeat,int flags,int code){return new KeyEvent(d,t,action,code,repeat,0,1,4,flags);}
 @Test public void rightDownAndLongSequenceBypassActivityFallback(){GlobalOsd.dismiss();assertFalse(a.dispatchKeyEvent(e(10,10,0,0,0,2)));assertFalse(a.dispatchKeyEvent(e(10,700,0,1,KeyEvent.FLAG_LONG_PRESS,2)));assertFalse(a.dispatchKeyEvent(e(10,710,1,0,0,2)));assertFalse(GlobalOsd.visible());}
 @Test public void focusLossCancelsPendingShortUp(){a.dispatchKeyEvent(e(10,10,0,0,0,2));a.onWindowFocusChanged(false);assertFalse(a.dispatchKeyEvent(e(10,20,1,0,0,2)));assertFalse(GlobalOsd.visible());}
 @Test public void learnedRightShortReleaseOpensExactlyOnce(){GlobalOsd.dismiss();assertTrue(CompactKeyMap.save(a,e(1,1,0,0,0,KeyEvent.KEYCODE_F1),e(2,2,0,0,0,KeyEvent.KEYCODE_F2)));assertFalse(a.dispatchKeyEvent(e(10,10,0,0,0,KeyEvent.KEYCODE_F2)));assertTrue(a.dispatchKeyEvent(e(10,20,1,0,0,KeyEvent.KEYCODE_F2)));assertTrue(GlobalOsd.visible());GlobalOsd.dismiss();assertFalse(a.dispatchKeyEvent(e(10,20,1,0,0,KeyEvent.KEYCODE_F2)));assertFalse(GlobalOsd.visible());}
}
