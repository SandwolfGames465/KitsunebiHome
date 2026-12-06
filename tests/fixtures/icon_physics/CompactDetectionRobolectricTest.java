package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.res.Configuration;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

/** Exercise the real Context classifier and its consumers, without overriding compact(). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,28,33},manifest=Config.NONE,qualifiers="w240dp-h320dp-mdpi",
 shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CompactDetectionRobolectricTest {
  Context c;
  ActivityController<MainActivity> main;
  ActivityController<PermActivity> permissions;
  ActivityController<RemoteButtonsActivity> buttons;
  @Before public void init() throws Exception {
    c=RuntimeEnvironment.getApplication();
    for(String file:new String[]{"k","backend_setup","onboarding","flip_softkeys"})
      c.getSharedPreferences(file,0).edit().clear().commit();
    c.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true)
      .putBoolean("dataHidden",true).putBoolean("hideDock",false).commit();
    BackendSetup.select(c,BackendHandoff.Mode.NORMAL);
    new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    HomeKeyService.connected=false;HomeKeyService.instance=null;RemoteLearning.cancel();
    ShadowSettings.setCanDrawOverlays(false);
    display(240,320,320,480);
  }
  @After public void stop(){
    OsdDialog.dismissAll();
    if(buttons!=null)buttons.pause().stop().destroy();
    if(permissions!=null)permissions.pause().stop().destroy();
    if(main!=null)main.pause().stop().destroy();
    RemoteLearning.cancel();
  }
  void display(int w,int h,int mw,int mh) throws Exception {
    Display d=((WindowManager)c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
    if(Build.VERSION.SDK_INT>=23){
      java.lang.reflect.Constructor<Display.Mode> k=Display.Mode.class.getDeclaredConstructor(int.class,int.class,int.class,float.class);
      k.setAccessible(true);
      ShadowDisplayManager.setSupportedModes(d.getDisplayId(),k.newInstance(d.getMode().getModeId(),mw,mh,60f));
      assertEquals(mw,d.getMode().getPhysicalWidth());assertEquals(mh,d.getMode().getPhysicalHeight());
    }
    Shadows.shadowOf(d).setWidth(w);Shadows.shadowOf(d).setHeight(h);
    Shadows.shadowOf(d).setRealWidth(w);Shadows.shadowOf(d).setRealHeight(h);
    DisplayMetrics m=new DisplayMetrics();d.getRealMetrics(m);
    assertEquals(w,m.widthPixels);assertEquals(h,m.heightPixels);
    if(Build.VERSION.SDK_INT>=23){
      assertEquals(mw,d.getMode().getPhysicalWidth());assertEquals(mh,d.getMode().getPhysicalHeight());
    }
  }
  void startMain(){main=Robolectric.buildActivity(MainActivity.class).setup().visible();}
  void assertCompactRoutes(){
    MainActivity a=main.get();assertTrue(a.compact());assertEquals(3,a.homeAppsCols());
    assertNull(a.page.dock);assertNull(a.page.dockBox);
    assertFalse(a.sp.getBoolean("hideDock",true));
    a.select("apps");assertEquals(3,a.homeAppsCols());assertNull(a.page.dock);
    androidx.recyclerview.widget.RecyclerView rv=new androidx.recyclerview.widget.RecyclerView(a);
    androidx.recyclerview.widget.GridLayoutManager lm=new androidx.recyclerview.widget.GridLayoutManager(a,3);rv.setLayoutManager(lm);
    IconGrid grid=new IconGrid(a,a.page,IconLayout.APPS,3,rv,lm);
    rv.setPadding(0,4,0,4);
    rv.measure(View.MeasureSpec.makeMeasureSpec(240,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(248,View.MeasureSpec.EXACTLY));
    rv.layout(0,0,240,248);
    IconGrid.Holder holder=grid.adapter.onCreateViewHolder(rv,0);
    holder.itemView.measure(View.MeasureSpec.makeMeasureSpec(80,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    assertEquals(80,holder.itemView.getMeasuredHeight()); // Three viewport rows, not a phone row tier.
    a.updateHint();assertEquals(3,a.hint.getChildCount());
    assertEquals("Notifications",((TextView)a.hint.getChildAt(0)).getText().toString());
    assertEquals("Settings",((TextView)a.hint.getChildAt(2)).getText().toString());
  }
  @Test public void conflictingModeUsesActualCompactGridAndRibbon(){assertTrue(CompactClass.is(c));startMain();assertCompactRoutes();}
  @Test @Config(qualifiers="w320dp-h240dp-land-mdpi")
  public void rotatedFlipWithPortraitModeStaysCompact() throws Exception {
    display(320,240,320,480);assertTrue(CompactClass.is(c));startMain();assertTrue(main.get().land);assertCompactRoutes();
  }
  @Test public void rotatedAndLargeModeMetadataCannotVetoRealPixels() throws Exception {
    for(int[] mode:new int[][]{{320,480},{480,320},{720,1280},{240,320},{320,240}}){
      display(240,320,mode[0],mode[1]);assertTrue(CompactClass.is(c));
      display(320,240,mode[0],mode[1]);assertTrue(CompactClass.is(c));
    }
  }
  @Test public void actualContextKeepsSmallestWidthValidityBoundaries(){
    Configuration config=c.getResources().getConfiguration();int before=config.smallestScreenWidthDp;
    try{
      for(int sw:new int[]{1,239,240,320}){config.smallestScreenWidthDp=sw;assertTrue("valid sw "+sw,CompactClass.is(c));}
      for(int sw:new int[]{-1,0,321,400}){config.smallestScreenWidthDp=sw;assertFalse("invalid sw "+sw,CompactClass.is(c));}
    }finally{config.smallestScreenWidthDp=before;}
  }
  @Test public void largerRealPhoneAndTabletNeverBecomeCompactFromTinyMode() throws Exception {
    for(int[] real:new int[][]{{320,480},{480,854},{720,1280},{1080,2340},{1200,1920},{1920,1080},{241,320},{240,321}}){
      display(real[0],real[1],240,320);assertFalse(CompactClass.is(c));
    }
  }
  @Test public void ordinaryPhoneStillRoutesToPhoneGridAndDock() throws Exception {
    display(480,854,240,320);startMain();MainActivity a=main.get();
    assertFalse(a.compact());assertEquals(4,a.homeAppsCols());assertNotNull(a.page.dock);
  }
  @Test public void conflictStillOffersLeftThenRightMiniLearning(){
    buttons=Robolectric.buildActivity(RemoteButtonsActivity.class,new Intent(c,RemoteButtonsActivity.class).putExtra("first",true)).setup();
    assertEquals(0,buttons.get().learningPage.miniStep);
  }
  @Test public void freshPermissionCompletionHandsOffToMiniWithConflictingMode(){
    c.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",false).commit();startMain();
    Intent i=Shadows.shadowOf(main.get()).getNextStartedActivity();assertNotNull(i);
    assertEquals(PermActivity.class.getName(),i.getComponent().getClassName());
    permissions=Robolectric.buildActivity(PermActivity.class,i).setup();permissions.get().completeSetup();
    Intent next=Shadows.shadowOf(permissions.get()).getNextStartedActivity();assertNotNull(next);
    assertEquals(RemoteButtonsActivity.class.getName(),next.getComponent().getClassName());
    buttons=Robolectric.buildActivity(RemoteButtonsActivity.class,next).setup();assertEquals(0,buttons.get().learningPage.miniStep);
    assertFalse(c.getSharedPreferences("onboarding",0).getBoolean(PermActivity.BUTTON_SETUP_PENDING,true));
  }
  @Test public void upgradedFlipDoesNotReplayOnboardingOrResetLearnedKeys(){
    android.content.SharedPreferences o=c.getSharedPreferences("onboarding",0),keys=c.getSharedPreferences("flip_softkeys",0);
    o.edit().putBoolean(PermActivity.BUTTON_SETUP_PENDING,false).putString("sentinel","keep").commit();
    keys.edit().putInt("left.key",KeyEvent.KEYCODE_F1).putInt("left.scan",101).putInt("right.key",KeyEvent.KEYCODE_F2).putInt("right.scan",102).commit();
    java.util.Map<String,?> beforeOnboarding=o.getAll(),beforeKeys=keys.getAll();
    startMain();assertTrue(main.get().compact());assertNull(Shadows.shadowOf(main.get()).getNextStartedActivity());
    assertEquals(beforeOnboarding,o.getAll());assertEquals(beforeKeys,keys.getAll());
  }
}
