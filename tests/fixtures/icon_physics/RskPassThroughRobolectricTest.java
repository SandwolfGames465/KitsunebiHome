package com.android.cts.kitsunebihome;
import android.view.*;import org.junit.*;import static org.junit.Assert.*;
import org.junit.runner.RunWith;import org.robolectric.RobolectricTestRunner;import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk={21,24,28},manifest=Config.NONE)
public class RskPassThroughRobolectricTest {
 CompactSoftkeys keys;int count;
 @Before public void init(){keys=new CompactSoftkeys();}
 KeyEvent e(long d,long t,int action,int repeat,int flags,int code,int device,int scan){return new KeyEvent(d,t,action,code,repeat,0,device,scan,flags);}
 boolean send(long d,long t,int action,int repeat,int flags){return keys.dispatch(e(d,t,action,repeat,flags,KeyEvent.KEYCODE_SOFT_RIGHT,1,4),true,1,()->{},()->count++);}
 @Test public void downUnhandledShortUpConsumedExactlyOnce(){assertFalse(send(10,10,0,0,0));assertEquals(0,count);assertTrue(send(10,30,1,0,0));assertEquals(1,count);assertFalse(send(10,30,1,0,0));assertFalse(send(10,10,0,0,0));assertFalse(send(10,30,1,0,0));assertEquals(1,count);}
 @Test public void longFlagAndRepeatStayUnhandled(){assertFalse(send(10,10,0,0,0));assertFalse(send(10,20,0,1,KeyEvent.FLAG_LONG_PRESS));assertFalse(send(10,30,1,0,0));assertEquals(0,count);}
 @Test public void repeatWithoutLongFlagAlsoSuppressesSettings(){send(10,10,0,0,0);assertFalse(send(10,20,0,1,0));assertFalse(send(10,30,1,0,0));assertEquals(0,count);}
 @Test public void durationWithoutRepeatSuppressesSettings(){send(10,10,0,0,0);assertFalse(send(10,10+ViewConfiguration.getLongPressTimeout(),1,0,0));assertEquals(0,count);}
 @Test public void canceledUpAndCanceledLongPressNeverAct(){for(int flag:new int[]{KeyEvent.FLAG_CANCELED,KeyEvent.FLAG_CANCELED_LONG_PRESS,KeyEvent.FLAG_LONG_PRESS}){long d=100+flag;send(d,d,0,0,0);assertFalse(send(d,d+20,1,0,flag));}assertEquals(0,count);}
 @Test public void noDownAndMultipleAreUnhandled(){assertFalse(send(10,20,1,0,0));assertFalse(send(10,20,KeyEvent.ACTION_MULTIPLE,0,0));assertEquals(0,count);}
 @Test public void focusClearAndDisabledUpNeverAct(){send(10,10,0,0,0);keys.clearRight();assertFalse(send(10,20,1,0,0));send(30,30,0,0,0);assertFalse(keys.dispatch(e(30,40,1,0,0,2,1,4),false,1,()->{},()->count++));assertEquals(0,count);}
 @Test public void learnedCodePairsAndMismatchDevicesDoNotAct(){KeyEvent down=e(10,10,0,0,0,KeyEvent.KEYCODE_F2,7,92);assertFalse(keys.dispatch(down,true,1,()->{},()->count++));assertFalse(keys.dispatch(e(10,20,1,0,0,KeyEvent.KEYCODE_F2,8,92),true,1,()->{},()->count++));assertEquals(0,count);assertTrue(keys.dispatch(e(10,20,1,0,0,KeyEvent.KEYCODE_F2,7,92),true,1,()->{},()->count++));assertEquals(1,count);}
 @Test public void leftCenterAndNonCompactRemainUnchanged(){int[] left={0};assertTrue(keys.dispatch(e(10,10,0,0,0,1,1,4),true,0,()->left[0]++,()->count++));assertTrue(keys.dispatch(e(10,20,1,0,0,1,1,4),true,0,()->left[0]++,()->count++));assertEquals(1,left[0]);assertFalse(keys.dispatch(e(20,20,0,0,0,23,1,4),true,-1,()->{},()->count++));assertFalse(keys.dispatch(e(30,30,0,0,0,2,1,4),false,1,()->{},()->count++));assertEquals(0,count);}
 @Test public void mismatchedKeyAndScanCannotLaunch(){send(10,10,0,0,0);assertFalse(keys.dispatch(e(10,20,1,0,0,KeyEvent.KEYCODE_F2,1,4),true,1,()->{},()->count++));assertFalse(keys.dispatch(e(10,20,1,0,0,2,1,9),true,1,()->{},()->count++));assertEquals(0,count);}
}
