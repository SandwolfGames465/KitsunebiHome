package com.android.cts.kitsunebihome;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28},manifest=Config.NONE,qualifiers="w240dp-h320dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class FlipMiniRobolectricTest {
  ActivityController<RemoteButtonsActivity> controller; Context c;
  @Before public void init() throws Exception {
    c=RuntimeEnvironment.getApplication();c.getSharedPreferences("flip_softkeys",0).edit().clear().commit();
    HomeKeyService.connected=false;HomeKeyService.instance=null;RemoteLearning.cancel();
    ShadowSettings.setCanDrawOverlays(false);display(240,320);
  }
  void display(int w,int h) throws Exception {
    Display d=((WindowManager)c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
    Shadows.shadowOf(d).setWidth(w);Shadows.shadowOf(d).setHeight(h);Shadows.shadowOf(d).setRealWidth(w);Shadows.shadowOf(d).setRealHeight(h);
    if(Build.VERSION.SDK_INT>=23){java.lang.reflect.Constructor<Display.Mode> k=Display.Mode.class.getDeclaredConstructor(int.class,int.class,int.class,float.class);k.setAccessible(true);ShadowDisplayManager.setSupportedModes(d.getDisplayId(),k.newInstance(d.getMode().getModeId(),w,h,60f));}
  }
  @After public void close(){if(controller!=null)controller.pause().stop().destroy();RemoteLearning.cancel();c.getSharedPreferences("flip_softkeys",0).edit().clear().commit();}
  RemoteButtonsMenu open(){controller=Robolectric.buildActivity(RemoteButtonsActivity.class,new Intent(c,RemoteButtonsActivity.class).putExtra("first",true)).setup();assertFalse(controller.get().isFinishing());return controller.get().learningPage;}
  KeyEvent e(long t,int action,int key,int scan,int repeat){return new KeyEvent(t,t+20,action,key,repeat,0,3,scan,0);}
  void pair(int key,int scan,long t){controller.get().dispatchKeyEvent(e(t,0,key,scan,0));controller.get().dispatchKeyEvent(e(t,1,key,scan,0));}
  TextView find(View v,String s){if(v instanceof TextView&&s.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView x=find(g.getChildAt(i),s);if(x!=null)return x;}}return null;}
  @Test public void unknownCodesDifferentScansPersistOnlyAfterRightAndDrivePairedRibbonActions(){
    RemoteButtonsMenu p=open();assertEquals(0,p.miniStep);assertNotNull(find(p.list,"Press LEFT softkey"));assertFalse(OsdDialog.visible());
    controller.get().dispatchKeyEvent(e(10,0,0,101,0));assertEquals(1,p.miniStep);assertFalse(c.getSharedPreferences("flip_softkeys",0).contains("left.key"));
    controller.get().dispatchKeyEvent(e(10,0,0,101,3));controller.get().dispatchKeyEvent(e(10,1,0,101,0));assertEquals(1,p.miniStep);
    pair(0,102,11);assertEquals(2,p.miniStep);assertEquals(0,CompactKeyMap.index(c,e(12,0,0,101,0)));assertEquals(1,CompactKeyMap.index(c,e(13,0,0,102,0)));
    assertEquals(-1,CompactKeyMap.index(c,e(13,0,0,103,0)));
    CompactSoftkeys keys=new CompactSoftkeys();int[] actions={0,0};
    for(int scan:new int[]{101,102}){KeyEvent down=e(scan,0,0,scan,0),up=e(scan,1,0,scan,0);int index=CompactKeyMap.index(c,down);keys.dispatch(down,true,index,()->actions[0]++,()->actions[1]++);assertEquals(scan==101?0:1,actions[0]);keys.dispatch(up,true,index,()->actions[0]++,()->actions[1]++);keys.dispatch(up,true,index,()->actions[0]++,()->actions[1]++);}
    assertArrayEquals(new int[]{1,1},actions);
  }
  @Test public void skipLeavesDefaultsAndDraftUncommitted(){RemoteButtonsMenu p=open();pair(0,101,10);find(p.list,"Skip").performClick();assertTrue(controller.get().isFinishing());assertTrue(c.getSharedPreferences("flip_softkeys",0).getAll().isEmpty());assertEquals(0,CompactKeyMap.index(c,e(20,0,KeyEvent.KEYCODE_SOFT_LEFT,0,0)));}
  @Test public void rotationRestoresRightPromptAndRestartRetainsFinishedMapping(){RemoteButtonsMenu p=open();pair(0,101,10);controller.recreate();p=controller.get().learningPage;assertEquals(1,p.miniStep);pair(0,102,20);controller.recreate();assertEquals(2,controller.get().learningPage.miniStep);controller.pause().stop().destroy();controller=null;assertEquals(0,CompactKeyMap.index(RuntimeEnvironment.getApplication().createConfigurationContext(c.getResources().getConfiguration()),e(30,0,0,101,0)));}
  @Test public void relearnInSharedSettingsReplacesBothOrSkipKeepsPrior(){RemoteButtonsMenu p=open();pair(0,101,10);pair(0,102,11);p.miniStep=-1;p.render();find(p.list,"Learn flip softkeys").performClick();pair(KeyEvent.KEYCODE_F1,201,20);pair(KeyEvent.KEYCODE_F2,202,21);assertEquals(-1,CompactKeyMap.index(c,e(30,0,0,101,0)));assertEquals(0,CompactKeyMap.index(c,e(30,0,KeyEvent.KEYCODE_F1,201,0)));p.startMini(null);pair(0,301,40);find(p.list,"Skip").performClick();assertEquals(1,CompactKeyMap.index(c,e(50,0,KeyEvent.KEYCODE_F2,202,0)));}
  @Test public void navigationAndBackLeaveDefaultsUnchanged(){RemoteButtonsMenu p=open();pair(KeyEvent.KEYCODE_DPAD_DOWN,0,10);assertEquals(0,p.miniStep);pair(KeyEvent.KEYCODE_BACK,0,20);assertTrue(controller.get().isFinishing());assertTrue(c.getSharedPreferences("flip_softkeys",0).getAll().isEmpty());}
  @Test public void duplicatePhysicalButtonCannotBecomeBothSides(){RemoteButtonsMenu p=open();pair(0,101,10);pair(0,101,20);assertEquals(1,p.miniStep);assertTrue(c.getSharedPreferences("flip_softkeys",0).getAll().isEmpty());pair(0,102,30);assertEquals(2,p.miniStep);}
  @Test public void serviceLearningLeavesSkipNavigationAndBackToActivity(){
    RemoteButtonsMenu p=open(); RemoteLearning.begin(new RemoteLearning.Listener(){
      public void captured(KeyEvent e){p.captureMini(e);}
      public boolean accepts(KeyEvent e){return RemoteButtonsMenu.miniKey(e);}
    });
    assertFalse(RemoteLearning.accepts(e(10,0,KeyEvent.KEYCODE_DPAD_CENTER,0,0)));
    assertFalse(RemoteLearning.accepts(e(10,0,KeyEvent.KEYCODE_BACK,0,0)));
    assertTrue(RemoteLearning.accepts(e(10,0,0,101,0)));RemoteLearning.capture(e(10,0,0,101,0));assertEquals(1,p.miniStep);
  }
  @Test public void ordinaryPhoneStillGetsOriginalRemotePage() throws Exception {display(720,1440);RemoteButtonsMenu p=open();assertEquals(-1,p.miniStep);assertNotNull(find(p.list,"Remote buttons"));assertNull(find(p.list,"Learn flip softkeys"));}
}
