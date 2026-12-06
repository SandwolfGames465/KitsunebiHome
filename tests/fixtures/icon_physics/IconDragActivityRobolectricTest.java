package com.android.cts.kitsunebihome;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import androidx.recyclerview.widget.*;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(shadows=LauncherReturnRobolectricTest.Storage.class,sdk=28,manifest=Config.NONE,qualifiers="w960dp-h640dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class IconDragActivityRobolectricTest {
  MainActivity a;ActivityController<MainActivity> controller;
  @Before public void before() throws Exception{
    Context app=RuntimeEnvironment.getApplication();
    ShadowSettings.setCanDrawOverlays(true);
    Shadows.shadowOf((android.app.Application)app).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);
    OsdDialog.dismissAll();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",false).putBoolean("dataHidden",true).putString("homeApps","x.app0,x.app1,x.app2,x.app3").putString("dock","x.app4,,,,,,,,x.app5").commit();
    ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
    for(int n=0;n<24;n++){
      String pkg="x.app"+n;ApplicationInfo ai=new ApplicationInfo();ai.packageName=pkg;ai.name="App"+n;ai.nonLocalizedLabel="App"+n;
      PackageInfo pi=new PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;pm.installPackage(pi);
      ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;ri.activityInfo.nonLocalizedLabel="App"+n;
      pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),ri);
    }
    // This fixture exercises post-setup interaction, not the upgrade setup prompt.
    BackendSetup.select(app,BackendHandoff.Mode.NORMAL);
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();
    for(int n=0;n<3;n++){a.catalog().worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);a.catalog().iconWorker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    a.select("home");layout();
  }
  @After public void after(){OsdDialog.dismissAll();if(a!=null){a.icons().cancel();a.h.removeCallbacksAndMessages(null);}if(controller!=null)controller.pause().stop().destroy();}
  void advance(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
  void layout(){View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));decor.layout(0,0,960,640);advance(50);}
  IconSurface surface(String container){for(IconSurface s:a.page.iconSurfaces)if(container.equals(s.container))return s;throw new AssertionError(container);}
  View cell(IconSurface s,int index){layout();IconLayout.Item i=s.visible.get(index);View v=s.view(i.id);assertNotNull("attached cell "+index,v);return v;}
  void start(IconSurface s,int index){View v=cell(s,index);assertTrue(a.icons().begin(a.icons().binding(v),v,true));}
  void press(int key){assertTrue(a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key)));assertTrue(a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key)));layout();}
  void touch(int action,float x,float y,long down,long when){MotionEvent e=MotionEvent.obtain(down,when,action,x,y,0);a.dispatchTouchEvent(e);e.recycle();}
  @Test public void realHomeAndBothDockRowsHaveRegisteredSurfaces(){assertNotNull(surface("home"));IconDock dock=(IconDock)surface("dock");assertEquals(2*a.dockCols(),dock.slots.size());assertNotSame(dock.first,dock.second);}
  @Test public void remoteReordersDraftThenOkCommits(){
    IconSurface home=surface("home");String initial=a.sp.getString("homeApps","");start(home,0);press(KeyEvent.KEYCODE_DPAD_RIGHT);
    assertEquals(initial,a.sp.getString("homeApps",""));assertEquals("x.app1",a.icons().draft.row("home").get(0).key);
    press(KeyEvent.KEYCODE_DPAD_CENTER);advance(1900);assertFalse(a.icons().busy());assertEquals("x.app1,x.app0,x.app2,x.app3",a.sp.getString("homeApps",""));
  }
  @Test public void backRollsBackAndDoesNotLaunchOrWrite(){String before=a.sp.getString("homeApps","");start(surface("home"),0);press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_BACK);assertFalse(a.icons().busy());assertEquals(before,a.sp.getString("homeApps",""));assertNull(Shadows.shadowOf(a).getNextStartedActivity());}
  @Test public void dockRemoteMoveSwapsBetweenBothRows(){
    IconDock dock=(IconDock)surface("dock");start(dock,0);String id=a.icons().itemId;a.icons().moveTo(dock,a.dockCols()+3);assertEquals(id,a.icons().draft.row("dock").get(a.dockCols()+3).id);
    a.icons().drop();layout();advance(1900);assertEquals("x.app4",IconLayout.read(a.sp,Collections.<String>emptyList()).row("dock").get(a.dockCols()+3).key);
  }
  @Test public void customAppsIsExplicit(){
    a.select("apps");layout();IconSurface apps=surface("apps");View v=cell(apps,0);assertFalse(a.icons().begin(a.icons().binding(v),v,true));
    a.sp.edit().putBoolean("iconCustomApps",true).commit();a.select("apps");layout();start(surface("apps"),0);press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);advance(1900);assertFalse(a.sp.getString("iconAppsOrder","").isEmpty());
  }
  @Test public void normalNavigationDoesNotEnterMoveMode(){assertFalse(a.icons().key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT)));assertFalse(a.icons().busy());}
  @Test @Config(sdk={21,30}) public void stationaryHoldLiftsAndOnlyReleaseOpensContextMenu(){
    controller.windowFocusChanged(true);
    IconSurface home=surface("home");View v=cell(home,0);
    android.graphics.RectF r=IconSurface.visual(v);long down=SystemClock.uptimeMillis();
    String saved=a.sp.getString("homeApps","");
    touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),down,down);
    advance(200);assertFalse(a.icons().busy());assertFalse(OsdDialog.visible());
    advance(ViewConfiguration.getTapTimeout()+ViewConfiguration.getLongPressTimeout()+80);
    assertTrue(a.icons().active);assertNotNull(a.icons().ghost);assertNotNull(a.icons().held);
    assertFalse("holding must not open context menu",OsdDialog.visible());
    touch(MotionEvent.ACTION_UP,r.centerX(),r.centerY(),down,SystemClock.uptimeMillis());
    assertFalse(a.icons().busy());assertNull(a.icons().ghost);
    assertTrue("release opens existing menu, overlay failure="+OsdWindow.lastFailure,OsdDialog.visible());
    OsdDialog menu=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);assertTrue(menu.isShowing());
    Set<String> rows=new HashSet<String>();
    for(int n=0;n<menu.getListView().getChildCount();n++){
      View row=menu.getListView().getChildAt(n);
      if(row instanceof android.widget.TextView)rows.add(((android.widget.TextView)row).getText().toString());
    }
    assertTrue(rows.contains("Remove from Home"));assertTrue(rows.contains("Hide"));assertTrue(rows.contains("Move"));
    assertEquals(saved,a.sp.getString("homeApps",""));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    OsdDialog.dismissAll();
  }
  void hold(View v){
    android.graphics.RectF r=IconSurface.visual(v);long down=SystemClock.uptimeMillis();
    touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),down,down);
    assertNotNull("touch must reach candidate source="+r+" page="+IconSurface.visual(a.page.view),a.icons().candidate);
    advance(ViewConfiguration.getTapTimeout()+ViewConfiguration.getLongPressTimeout()+80);
    assertTrue("icon must lift before movement",a.icons().active);assertNotNull(a.icons().held);assertNotNull(a.icons().ghost);
    assertFalse(OsdDialog.visible());
  }
  @Test @Config(sdk={21,30}) public void subSlopMotionKeepsLiftAndReleaseOpensMenu(){
    View v=cell(surface("home"),0);android.graphics.RectF r=IconSurface.visual(v);hold(v);long down=a.icons().downTime;
    touch(MotionEvent.ACTION_MOVE,r.centerX()+1,r.centerY()+1,down,SystemClock.uptimeMillis());
    assertNotNull(a.icons().held);assertTrue(a.icons().active);assertFalse(OsdDialog.visible());
    touch(MotionEvent.ACTION_UP,r.centerX()+1,r.centerY()+1,down,SystemClock.uptimeMillis());
    assertFalse(a.icons().busy());assertTrue(OsdDialog.visible());assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  // API21 fixture GridLayout gives weighted dock cells zero width; test actual
  // dock dispatch on 28/30, with Home and Apps hold dispatch covered on 21 too.
  @Test @Config(sdk={28,30}) public void heldDockCancelRestoresSourceWithoutMenuOrWrite(){
    View v=cell(surface("dock"),0);android.graphics.RectF r=IconSurface.visual(v);String saved=a.sp.getString("dock","");hold(v);
    touch(MotionEvent.ACTION_CANCEL,r.centerX(),r.centerY(),a.icons().downTime,SystemClock.uptimeMillis());
    assertFalse(a.icons().busy());assertNull(a.icons().ghost);assertFalse(OsdDialog.visible());
    assertEquals(saved,a.sp.getString("dock",""));assertEquals(1f,surface("dock").view(surface("dock").visible.get(0).id).getAlpha(),0f);
  }
  @Test @Config(sdk={21,30}) public void customAppsHoldThenMoveDropsWithoutMenuOrLaunch(){
    a.sp.edit().putBoolean("iconCustomApps",true).commit();a.select("apps");layout();
    View v=cell(surface("apps"),0);android.graphics.RectF r=IconSurface.visual(v);hold(v);long down=a.icons().downTime;
    touch(MotionEvent.ACTION_MOVE,r.centerX()+a.dp(40),r.centerY(),down,SystemClock.uptimeMillis());
    assertNull(a.icons().held);assertTrue(a.icons().active);
    touch(MotionEvent.ACTION_UP,r.centerX()+a.dp(40),r.centerY(),down,SystemClock.uptimeMillis());
    layout();advance(1900);assertFalse(a.icons().busy());assertFalse(OsdDialog.visible());assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test @Config(sdk={28,30}) public void stationaryDockReleaseOpensMenuWithoutWriting(){
    View v=cell(surface("dock"),0);android.graphics.RectF r=IconSurface.visual(v);String saved=a.sp.getString("dock","");hold(v);
    touch(MotionEvent.ACTION_UP,r.centerX(),r.centerY(),a.icons().downTime,SystemClock.uptimeMillis());
    assertFalse(a.icons().busy());assertNull(a.icons().ghost);assertTrue(OsdDialog.visible());assertEquals(saved,a.sp.getString("dock",""));
  }
  @Test @Config(sdk={21,30}) public void stationaryCustomAppsReleaseOpensMenuWithoutWriting(){
    a.sp.edit().putBoolean("iconCustomApps",true).commit();a.select("apps");layout();
    View v=cell(surface("apps"),0);android.graphics.RectF r=IconSurface.visual(v);String saved=a.sp.getString("iconAppsOrder","");hold(v);
    touch(MotionEvent.ACTION_UP,r.centerX(),r.centerY(),a.icons().downTime,SystemClock.uptimeMillis());
    assertFalse(a.icons().busy());assertTrue(OsdDialog.visible());assertEquals(saved,a.sp.getString("iconAppsOrder",""));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  }
  @Test @Config(sdk={21,30}) public void slowerSwipeBeforeLongPressStillDoesNotLift(){
    View v=cell(surface("home"),0);android.graphics.RectF r=IconSurface.visual(v);long down=SystemClock.uptimeMillis();
    touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),down,down);advance(ViewConfiguration.getLongPressTimeout()-80);
    touch(MotionEvent.ACTION_MOVE,r.centerX(),r.centerY()-a.dp(60),down,SystemClock.uptimeMillis());
    advance(ViewConfiguration.getLongPressTimeout()+32);assertFalse(a.icons().busy());
    touch(MotionEvent.ACTION_UP,r.centerX(),r.centerY()-a.dp(60),down,SystemClock.uptimeMillis());assertFalse(OsdDialog.visible());
  }
  @Test public void earlySwipeLeavesPagerOwnershipUntouched(){
    View v=cell(surface("home"),0);android.graphics.RectF r=IconSurface.visual(v);long t=SystemClock.uptimeMillis();touch(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),t,t);touch(MotionEvent.ACTION_MOVE,r.centerX()+100,r.centerY(),t,t+20);assertFalse(a.icons().busy());touch(MotionEvent.ACTION_CANCEL,r.centerX()+100,r.centerY(),t,t+30);
  }
  @Test public void liftedMotionStartsRealTouchDragThenCancelRollsBack(){
    View v=cell(surface("home"),0);android.graphics.RectF r=IconSurface.visual(v);String before=a.sp.getString("homeApps","");hold(v);long down=a.icons().downTime;
    touch(MotionEvent.ACTION_MOVE,r.centerX()+40,r.centerY(),down,SystemClock.uptimeMillis());
    assertTrue(a.icons().active);assertNull(a.icons().held);assertNotNull(a.icons().ghost);
    touch(MotionEvent.ACTION_CANCEL,r.centerX()+40,r.centerY(),down,SystemClock.uptimeMillis());
    assertFalse(a.icons().busy());assertEquals(before,a.sp.getString("homeApps",""));assertFalse(OsdDialog.visible());
  }
  @Test public void multitouchCancelsWithoutAccidentalLaunch(){
    start(surface("home"),0);a.icons().remote=false;String before=a.sp.getString("homeApps","");MotionEvent e=MotionEvent.obtain(0,10,MotionEvent.ACTION_POINTER_DOWN,30,30,0);assertTrue(a.icons().touch(e));e.recycle();assertFalse(a.icons().busy());assertTrue(a.icons().eatStream);assertEquals(before,a.sp.getString("homeApps",""));
  }
  @Test public void outsideDropCancels(){start(surface("home"),0);a.icons().target=null;a.icons().drop();assertFalse(a.icons().busy());assertEquals("x.app0,x.app1,x.app2,x.app3",a.sp.getString("homeApps",""));}
  @Test public void unrelatedPreferenceChangeDoesNotCancelButLayoutChangeDoes(){
    start(surface("home"),0);a.sp.edit().putInt("unrelatedCounter",8).commit();assertTrue(a.icons().valid());a.sp.edit().putString("homeApps","x.app2").commit();advance(80);assertFalse(a.icons().busy());assertEquals("x.app2",a.sp.getString("homeApps",""));
  }
  @Test public void hideChangeDuringDragNeverOverwritesHiddenState(){start(surface("home"),0);HiddenApps.setHidden(a,"x.app0",true);a.icons().drop();assertFalse(a.icons().busy());assertTrue(HiddenApps.get(a.sp).contains("x.app0"));}
  @Test public void sourceUninstallCancels(){start(surface("home"),0);Shadows.shadowOf(a.getPackageManager()).removePackage("x.app0");assertFalse(a.icons().valid());a.icons().drop();assertFalse(a.icons().busy());}
  @Test public void activityPauseClearsGhostAndCallbacks(){start(surface("home"),0);controller.pause();assertFalse(a.icons().busy());assertNull(a.icons().ghost);assertNull(a.icons().draft);}
  @Test public void ordinaryTabSelectionCancelsButPhysicsPagerFlipTransfers(){
    start(surface("home"),0);a.select("apps");layout();assertFalse(a.icons().busy());
    a.select("home");layout();start(surface("home"),0);String neighbor=a.neighbor(1);assertNotNull(neighbor);a.icons().flip(1);a.pager.settleNow();layout();assertEquals(neighbor,a.page.id);assertTrue(a.icons().active);assertFalse(a.icons().transfer);
  }
  @Test public void destroyingOwningPageCancelsDraft(){start(surface("home"),0);a.page.destroy(a);assertFalse(a.icons().busy());assertNull(a.icons().ghost);}
  @Test public void folderDropCreatesPersistentHomeFolderAndDoesNotHideApps(){
    IconSurface home=surface("home");start(home,0);a.icons().groupId=a.icons().draft.row("home").get(1).id;a.icons().groupContainer="home";a.icons().drop();layout();advance(1900);IconLayout.State s=a.icons().layout();assertTrue(IconLayout.folder(s.row("home").get(0).key));assertEquals(1,s.names.size());assertTrue(s.local.contains("Folder"));assertTrue(s.row("apps").size()>=24);
  }
  @Test public void folderOpenUsesExistingFolderMembershipScreen(){
    a.sp.edit().putStringSet("folders",new HashSet<String>(Arrays.asList("Tools"))).putString("f_Tools","x.app0,x.app1").putStringSet("pinnedFolders",new HashSet<String>(Arrays.asList("Tools"))).commit();a.select("home");layout();IconSurface home=surface("home");IconLayout.Item folder=null;for(IconLayout.Item i:home.visible)if(IconLayout.folder(i.key))folder=i;assertNotNull(folder);View v=home.view(folder.id);assertNotNull(v);((android.view.ViewGroup)v).getChildAt(0).performClick();layout();assertEquals("Tools",a.openFolder);assertEquals(2,surface(IconLayout.folderKey("Tools")).visible.size());
  }
  @Test public void canceledSourceOpacityIsRestored(){IconSurface home=surface("home");View v=cell(home,0);start(home,0);assertEquals(0,v.getAlpha(),.001f);a.icons().cancel();assertEquals(1,v.getAlpha(),.001f);}
  @Test public void repeatedOkTailCannotLaunchAfterDrop(){start(surface("home"),0);a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));assertTrue(a.icons().key(new KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,2)));assertTrue(a.icons().key(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER)));}
}
