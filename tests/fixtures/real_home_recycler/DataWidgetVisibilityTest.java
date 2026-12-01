package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Real MainActivity data widget menus, per-widget settings, defaults, refresh clamp. API 28. */
@RunWith(RobolectricTestRunner.class) @Config(sdk={21,28,34},manifest=Config.NONE,shadows=StorageManagerShadow.class,qualifiers="w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class DataWidgetVisibilityTest {
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);Shadows.shadowOf((android.app.Application)RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);}
  MainActivity a; ActivityController<MainActivity> c;
  void start(){
    Context app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("homeApps","").commit();
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
  }
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);Dialog d=ShadowDialog.getLatestDialog();if(d!=null)d.dismiss();}
  static View find(View v,String s){if(v instanceof TextView && ((TextView)v).getText().toString().contains(s))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=find(g.getChildAt(i),s);if(f!=null)return f;}}return null;}
  void click(String s){
    Dialog d=ShadowDialog.getLatestDialog();View t=find(d.getWindow().getDecorView(),s);assertNotNull(s,t);
    View r=t;while(r!=null&&!r.isClickable()&&!(r.getParent() instanceof AdapterView)){if(!(r.getParent() instanceof View)){r=null;break;}r=(View)r.getParent();}
    assertNotNull("clickable "+s,r);
    if(r.getParent() instanceof AdapterView && !r.isClickable()){AdapterView<?> av=(AdapterView<?>)r.getParent();int p=av.getPositionForView(r);av.performItemClick(r,p,av.getAdapter().getItemId(p));}else r.performClick();
    drain();
  }
  void openMenu(){assertNotNull("widget shown",a.dataTv);assertTrue(a.dataTv.performLongClick());drain();}
  String text(){return a.dataTv.getText().toString();}
  void tick(){a.owner().interval=3000;a.startTick(a.owner());Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));}
  static String id(){return DataUnits.DEFAULT_ID;}

  SharedPreferences prefs(){return RuntimeEnvironment.getApplication().getSharedPreferences("k",0);}
  void fresh(){prefs().edit().clear().putBoolean("permOnboarded",true).commit();}
  void bootSaved(){c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();}
  @Test public void freshInstallHasNoDataWidget(){fresh();bootSaved();assertTrue(a.sp.getBoolean("dataHidden",false));assertNull(a.dataTv);}
  @Test public void generalToggleOnOffAndRecreationPersist(){
    fresh();bootSaved();LauncherControls.general(a);drain();click("Data usage widget: OFF");
    a.select("home");assertFalse(a.sp.getBoolean("dataHidden",true));assertNotNull(a.dataTv);
    c.pause().stop().destroy();c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
    assertNotNull(a.dataTv);
    LauncherControls.general(a);drain();click("Data usage widget: ON");a.select("home");
    assertTrue(a.sp.getBoolean("dataHidden",false));assertNull(a.dataTv);
    c.pause().stop().destroy();c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
    assertNull(a.dataTv);
  }
  @Test public void explicitShownAndHiddenBothSurviveMigration(){
    for(boolean hidden:new boolean[]{false,true}){
      fresh();prefs().edit().putBoolean("dataHidden",hidden).commit();DataWidgetVisibility.ensure(prefs());
      assertEquals(hidden,prefs().getBoolean("dataHidden",!hidden));
    }
  }
  @Test public void explicitlyCustomizedTabsKeepExistingVisibleState(){
    fresh();prefs().edit().putBoolean("tabsCustomized",true).putString("tabs","home,apps").commit();
    bootSaved();assertNotNull(a.dataTv);assertFalse(a.sp.getBoolean("dataHidden",true));
  }
  @Test public void configuredWidgetPlacementKeepsExistingVisibility(){
    fresh();prefs().edit().putString("homew","123").putInt("wh_123",240).commit();
    DataWidgetVisibility.ensure(prefs());assertFalse(prefs().getBoolean("dataHidden",true));
    assertEquals("123",prefs().getString("homew",""));assertEquals(240,prefs().getInt("wh_123",0));
  }
  @Test public void perWidgetSettingsPreservedWithoutResettingOrCrossTalk(){
    fresh();DataUnits.put(prefs(),"data1","unit",DataUnits.G);DataUnits.put(prefs(),"data2","refresh",5);
    DataUnits.put(prefs(),"data1","bits",true);DataWidgetVisibility.ensure(prefs());
    assertFalse(prefs().getBoolean("dataHidden",true));assertEquals(DataUnits.G,DataUnits.unit(prefs(),"data1"));
    assertTrue(DataUnits.bits(prefs(),"data1"));assertEquals(5,DataUnits.refreshChoice(prefs(),"data2"));
    assertEquals(DataUnits.UNIT_DEFAULT,DataUnits.unit(prefs(),"data2"));
  }
  @Test public void neverCustomizedUpgradeHousekeepingDoesNotCountAsChoice(){
    fresh();DocumentLibraries.ensure(prefs());prefs().edit().putString("recents","pkg.one,pkg.two").putBoolean("tabsCustomized",false).commit();
    bootSaved();assertTrue(a.sp.getBoolean("dataHidden",false));assertNull(a.dataTv);
    assertEquals("pkg.one,pkg.two",a.sp.getString("recents",""));
  }
  @Test public void migrationRunsOnlyOnceEvenAfterLaterCustomization(){
    fresh();DataWidgetVisibility.ensure(prefs());prefs().edit().putString("homeApps","pkg").commit();
    DataWidgetVisibility.ensure(prefs());assertTrue(prefs().getBoolean("dataHidden",false));
    DataWidgetVisibility.setShown(prefs(),true);DataWidgetVisibility.ensure(prefs());
    assertFalse(prefs().getBoolean("dataHidden",true));
  }
  @Test public void unknownCustomizationIsConservativelyPreserved(){
    fresh();prefs().edit().putBoolean("someLegacyChoice",false).commit();
    DataWidgetVisibility.ensure(prefs());assertFalse(prefs().getBoolean("dataHidden",true));
  }
}
