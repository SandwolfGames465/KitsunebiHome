package com.android.cts.kitsunebihome;
import android.content.Context;
import android.view.KeyEvent;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
public class CompactSoftkeysRobolectricTest {
  CompactSoftkeys keys; int left,right;
  KeyEvent event(long down,int action,int code,int repeat,int device,int scan,int flags){
    return new KeyEvent(down,down+20,action,code,repeat,0,device,scan,flags);
  }
  boolean send(KeyEvent e,boolean enabled){return keys.dispatch(e,enabled,()->left++,()->right++);}
  KeyEvent e(long time,int action,int code){return event(time,action,code,0,1,4,0);}
  @Before public void setup(){keys=new CompactSoftkeys();left=right=0;RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().clear().commit();}
  @Test public void physicalPairsFireOnlyOnceOnReleaseWithNoRepeatAction(){
    assertTrue(send(e(10,0,KeyEvent.KEYCODE_SOFT_LEFT),true)); assertEquals(0,left);
    assertTrue(send(event(10,0,KeyEvent.KEYCODE_SOFT_LEFT,3,1,4,0),true));assertEquals(0,left);
    send(e(10,1,KeyEvent.KEYCODE_SOFT_LEFT),true);assertEquals(1,left);
    send(e(10,1,KeyEvent.KEYCODE_SOFT_LEFT),true);assertEquals(1,left);
    send(e(10,0,KeyEvent.KEYCODE_SOFT_LEFT),true);send(e(10,1,KeyEvent.KEYCODE_SOFT_LEFT),true);assertEquals(1,left);
    send(e(11,0,KeyEvent.KEYCODE_SOFT_RIGHT),true);send(e(11,1,KeyEvent.KEYCODE_SOFT_RIGHT),true);assertEquals(1,right);
  }
  @Test public void canceledMismatchAndLifecycleNeverRunStaleActions(){
    send(e(10,0,1),true);send(event(10,1,1,0,1,4,KeyEvent.FLAG_CANCELED),true);assertEquals(0,left);
    send(e(11,0,1),true);send(event(11,1,1,0,2,4,0),true);assertEquals(0,left);
    keys.clear();send(e(11,1,1),true);assertEquals(0,left);
    send(e(12,0,1),true);send(e(12,1,1),false);assertEquals(0,left);
  }
  @Test public void ordinaryPhonesAndCenterDpadStayUnchanged(){
    assertFalse(send(e(10,0,1),false));assertFalse(send(e(10,1,1),false));
    for(int code:new int[]{KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_ENTER})
      for(int action:new int[]{0,1})assertFalse(send(e(10,action,code),true));
    assertEquals(0,left);assertEquals(0,right);
  }
  @Test public void targetDefaultsPersistsAndRejectsUntrustedInput(){
    Context c=RuntimeEnvironment.getApplication();
    assertEquals("tab:notifications",CompactTarget.read(c));
    CompactTarget.set(c,"tab:music"); assertEquals("tab:music",CompactTarget.read(c));
    CompactTarget.set(c,"intent:bad");assertEquals("tab:music",CompactTarget.read(c));
    CompactTarget.set(c,"app:com.example.valid");assertEquals("app:com.example.valid",CompactTarget.read(c));
    assertNull(RemoteAppActions.launchIntent(c,CompactTarget.read(c)));
    assertFalse(c.getSharedPreferences("k",0).contains("tabs"));
    c.getSharedPreferences("k",0).edit().putString(CompactTarget.KEY,"tab:bogus").commit();
    assertEquals(CompactTarget.DEFAULT,CompactTarget.read(c));
  }
}
