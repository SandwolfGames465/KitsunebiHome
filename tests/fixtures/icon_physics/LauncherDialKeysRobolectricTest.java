package com.android.cts.kitsunebihome;
import android.content.*;
import android.view.*;
import android.widget.EditText;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class LauncherDialKeysRobolectricTest {
  ActivityController<MainActivity> controller; MainActivity a;
  void start(boolean telephony,boolean tv) throws Exception {
    Context c=RuntimeEnvironment.getApplication(); ShadowSettings.setCanDrawOverlays(true);
    c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true).commit();
    new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    android.content.pm.PackageManager pm=c.getPackageManager();
    Shadows.shadowOf(pm).setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY,telephony);
    if(tv)Shadows.shadowOf(pm).setSystemFeature("android.software.leanback_only",true);
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
  }
  @After public void stop(){if(controller!=null)controller.pause().stop().destroy();}
  boolean key(int code){boolean d=a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));boolean u=a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));assertEquals(d,u);return d;}
  Intent next(){return Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();}
  void drain(){while(next()!=null);}

  @Test public void uriEncodingHashAndStar(){
    assertEquals("tel:%23",LauncherDialKeys.uri("#").toString());assertEquals("tel:*",LauncherDialKeys.uri("*").toString());assertEquals("tel:7",LauncherDialKeys.uri("7").toString());
    assertNull(LauncherDialKeys.symbol(KeyEvent.KEYCODE_A));
  }
  @Test public void cellularNonTvOpensDialerForEveryKeyNeverCall() throws Exception {
    start(true,false);assertFalse(DevicePresentation.television(a));drain();
    int[] codes=new int[12];for(int i=0;i<10;i++)codes[i]=KeyEvent.KEYCODE_0+i;codes[10]=KeyEvent.KEYCODE_STAR;codes[11]=KeyEvent.KEYCODE_POUND;
    String[] want={"0","1","2","3","4","5","6","7","8","9","*","%23"};
    for(int i=0;i<12;i++){assertTrue(key(codes[i]));Intent in=next();assertNotNull(in);assertEquals(Intent.ACTION_DIAL,in.getAction());assertEquals("tel:"+want[i],in.getData().toString());assertNull(next());}
  }
  @Test public void nonTelephonyNonTvDoesNothingAndPassesThrough() throws Exception {
    start(false,false);drain();assertFalse(key(KeyEvent.KEYCODE_5));assertNull(next());
  }
  @Test public void tvClassConsumesWithNoActionEvenWithTelephony() throws Exception {
    start(true,true);assertTrue(DevicePresentation.television(a));drain();
    assertTrue(key(KeyEvent.KEYCODE_5));assertTrue(key(KeyEvent.KEYCODE_STAR));assertTrue(key(KeyEvent.KEYCODE_POUND));assertNull(next());
  }
  @Test public void textInputKeepsAllKeysOnTvAndCellular() throws Exception {
    for(boolean tv:new boolean[]{false,true}){
      if(controller!=null){controller.pause().stop().destroy();controller=null;}
      start(true,tv);drain();
      EditText e=new EditText(a);
      for(int code:new int[]{KeyEvent.KEYCODE_5,KeyEvent.KEYCODE_POUND,KeyEvent.KEYCODE_STAR,KeyEvent.KEYCODE_0}){assertFalse(LauncherDialKeys.dispatch(a,new KeyEvent(KeyEvent.ACTION_DOWN,code),e));assertFalse(LauncherDialKeys.dispatch(a,new KeyEvent(KeyEvent.ACTION_UP,code),e));}
      assertNull(next());assertTrue(LauncherDialKeys.dispatch(a,new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_5),null));
    }
  }
  @Test public void nonDigitKeysUnaffected() throws Exception {
    start(true,false);drain();assertFalse(key(KeyEvent.KEYCODE_A));assertNull(next());
  }
  @Test public void repeatsAndReleaseNeverOpenExtraDialers() throws Exception {
    start(true,false);drain();
    assertTrue(a.dispatchKeyEvent(new KeyEvent(10,30,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_8,2)));
    assertTrue(a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_8)));
    assertNull(next());
  }
  @Test public void customTextEditorKeepsEveryKey() throws Exception {
    start(true,true);drain();
    android.widget.TextView editor=new android.widget.TextView(a){@Override public boolean onCheckIsTextEditor(){return true;}};
    for(int code=0;code<=KeyEvent.getMaxKeyCode();code++)
      for(int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})
        assertFalse(LauncherDialKeys.dispatch(a,new KeyEvent(action,code),editor));
    assertNull(next());
  }
  @Test public void guideHandoffKeepsPriorityOverDialer() throws Exception {
    start(true,false);drain();
    LiveData.Channel channel=new LiveData.Channel();channel.id="test";channel.name="Channel";channel.number="7";channel.url="https://example.invalid/live";
    a.guideTune=new GuideTuneFeedback(a,a.page,channel,java.util.Collections.singletonList(channel));
    assertTrue(key(KeyEvent.KEYCODE_7));assertNull(next());assertNotNull(a.guideTune);
    a.guideTune.cancel();
  }
}
