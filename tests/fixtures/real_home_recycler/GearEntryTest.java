package com.android.cts.kitsunebihome;
import android.app.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.content.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.robolectric.Shadows.shadowOf;
@Config(sdk={28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
public class GearEntryTest extends OverlayAcceptanceTest {
 void assertTop(){
  assertTrue("top-level overlay showing",GlobalOsd.visible());
  assertFalse("no child overlay above fresh top-level",OsdDialog.visible());
  ViewGroup panel=(ViewGroup)GlobalOsd.panelForTest();
  assertEquals("Control Panel",((TextView)panel.getChildAt(0)).getText().toString());
  LinearLayout body=(LinearLayout)((ScrollView)panel.getChildAt(1)).getChildAt(0);
  // Literal current menu contract, independent of the model under test.
  // The header rename and top-level CC deduplication are intentional; Live TV retains CC.
  List<String> expected=new ArrayList<String>(Arrays.asList("System Settings","General Settings","Kitsunebi Updater"));
  if(!HostInputs.detected(app).isEmpty())expected.add("Video Inputs");
  if(NativeSettings.amlogic(app)!=null)expected.add("AmLogic Settings");
  expected.addAll(Arrays.asList("Tab Management","Live TV Settings","Libraries & Paths"));
  if(SoftmodSettings.granted(app))expected.add("★ Softmod Settings");
  List<String> actual=new ArrayList<String>();
  for(int j=0;j<body.getChildCount();j++)actual.add(((TextView)body.getChildAt(j)).getText().toString());
  assertEquals(expected,actual);assertEquals("Close menu",((TextView)panel.getChildAt(2)).getText().toString());
  assertEquals(WindowManager.LayoutParams.FLAG_DIM_BEHIND,GlobalOsd.paramsForTest().flags);
  assertEquals(0.5f,GlobalOsd.paramsForTest().dimAmount,0f);
  assertEquals(Gravity.CENTER,GlobalOsd.paramsForTest().gravity);
  assertNull(shadowOf(app).getNextStartedActivity());
 }
 void general(){
  ViewGroup panel=(ViewGroup)GlobalOsd.panelForTest();
  LinearLayout body=(LinearLayout)((ScrollView)panel.getChildAt(1)).getChildAt(0);
  assertTrue(body.getChildAt(1).performClick());assertFalse(GlobalOsd.visible());top();
 }
 KeyEvent key(long down,int action,int repeat){return new KeyEvent(down,down+repeat+action,action,KeyEvent.KEYCODE_NOTIFICATION,repeat);}
 void enableGear(){RemoteMap.setEnabled(app,"settings",true);}
 void gear(long when){assertTrue(svc.onKeyEvent(key(when,0,0)));assertTrue(svc.onKeyEvent(key(when,1,0)));}

 @Test public void workingServiceGearFromClosedAndDismissedGeneralStaysTopLevel(){
  connected();enableGear();
  for(boolean saw:new boolean[]{true,false}){
   ShadowSettings.setCanDrawOverlays(saw);
   gear(100);assertTop();general();
   OsdDialog d=top();
   assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_B)));
   assertTrue(d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BUTTON_B)));
   assertFalse(d.isShowing());gear(200);assertTop();GlobalOsd.dismiss();
  }
 }
 @Test public void launcherButtonActualClickStartsOriginalTopLevelBothOverlayHosts(){
  connected();MainActivity a=Robolectric.buildActivity(MainActivity.class).get();
  for(boolean saw:new boolean[]{true,false}){
   ShadowSettings.setCanDrawOverlays(saw);
   for(int close=0;close<3;close++){
    assertTrue(LauncherControls.menuButton(a).performClick());assertTop();general();OsdDialog d=top();
    if(close==0)d.dismiss();
    else if(close==1)d.cancel();
    else {d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_B));d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BUTTON_B));}
    assertFalse(d.isShowing());
    assertTrue(LauncherControls.menuButton(a).performClick());assertTop();
    shadowOf(Looper.getMainLooper()).idle();assertTop();GlobalOsd.dismiss();
   }
  }
 }
}
