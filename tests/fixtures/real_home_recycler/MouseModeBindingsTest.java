package com.android.cts.kitsunebihome;
import android.app.Application;
import android.view.KeyEvent;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class MouseModeBindingsTest {
  KeyEvent key(int code,int scan) { return new KeyEvent(1,2,KeyEvent.ACTION_DOWN,code,0,0,7,scan,0); }
  @Test public void separateMouseKeysLearnWithoutReplacingEachOther() {
    Application app=RuntimeEnvironment.getApplication();RemoteMap.invalidate();
    RemoteMap.learn(app,"mouse",key(288,30));RemoteMap.setEnabled(app,"mouse",true);
    RemoteMap.learn(app,"mouse_r3",key(KeyEvent.KEYCODE_BUTTON_THUMBR,31));RemoteMap.setEnabled(app,"mouse_r3",true);
    RemoteMap.learn(app,"mouse_extra1",key(289,32));RemoteMap.setEnabled(app,"mouse_extra1",true);
    RemoteMap.learn(app,"mouse_extra2",key(290,33));RemoteMap.setEnabled(app,"mouse_extra2",true);
    for(KeyEvent e:new KeyEvent[]{key(288,30),key(KeyEvent.KEYCODE_BUTTON_THUMBR,31),key(289,32),key(290,33)})
      assertEquals("mouse",RemoteMap.actionFor(app,e));
    RemoteMap.setEnabled(app,"mouse_extra1",false);
    assertNull(RemoteMap.actionFor(app,key(289,32)));
    assertEquals("mouse",RemoteMap.actionFor(app,key(KeyEvent.KEYCODE_BUTTON_THUMBR,31)));
    assertTrue(RemoteMap.enabled(app,"mouse"));assertTrue(RemoteMap.enabled(app,"mouse_extra2"));
  }
  @Test public void learningSamePhysicalKeyHasOneUnambiguousOwner() {
    Application app=RuntimeEnvironment.getApplication();RemoteMap.invalidate();
    RemoteMap.learn(app,"mouse",key(288,30));RemoteMap.setEnabled(app,"mouse",true);
    RemoteMap.learn(app,"mouse_r3",key(288,30));RemoteMap.setEnabled(app,"mouse_r3",true);
    assertFalse(RemoteMap.enabled(app,"mouse"));assertEquals("mouse",RemoteMap.actionFor(app,key(288,30)));
  }
}
