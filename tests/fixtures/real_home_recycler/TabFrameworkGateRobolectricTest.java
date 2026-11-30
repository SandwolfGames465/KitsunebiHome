package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.*;
import android.appwidget.AppWidgetManager;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class TabFrameworkGateRobolectricTest {
  // Real production overlay menus deliberately fail closed without one of their actual capabilities.
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}

  static final String SAVED="home,recommendations,music,w:7,apps,widgets,livetv";
  MainActivity a; ActivityController<MainActivity> c;
  void env(boolean reco,boolean widgets,String saved){
    Context app=RuntimeEnvironment.getApplication();
    android.content.SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",true).putString("homeApps","").putBoolean("tabsCustomized",true).putBoolean("recoEnabled",recoPref).putString("live_m3u_0","https://unreachable.invalid/framework-fixture.m3u");
    if(saved!=null)e.putString("tabs",saved);e.commit();
    PackageManager pm=app.getPackageManager();ShadowPackageManager sp=Shadows.shadowOf(pm);
    if(reco){ProviderInfo p=new ProviderInfo();p.authority="android.media.tv";p.packageName="com.android.providers.tv";p.name="TvProvider";p.applicationInfo=new ApplicationInfo();p.applicationInfo.packageName=p.packageName;PackageInfo pi=new PackageInfo();pi.packageName=p.packageName;pi.applicationInfo=p.applicationInfo;pi.providers=new ProviderInfo[]{p};sp.installPackage(pi);}
    if(widgets){ResolveInfo ri=new ResolveInfo();ri.activityInfo=new ActivityInfo();ri.activityInfo.packageName="x.picker";ri.activityInfo.name="P";ri.activityInfo.applicationInfo=new ApplicationInfo();sp.addResolveInfoForIntent(new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK),ri);}
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
  }
  boolean recoPref=true;
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);Dialog d=ShadowDialog.getLatestDialog();if(d!=null)d.dismiss();}
  View find(View v,String s){if(v instanceof TextView && ((TextView)v).getText().toString().contains(s))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=find(g.getChildAt(i),s);if(f!=null)return f;}}return null;}
  boolean dialogHas(String s){Dialog d=ShadowDialog.getLatestDialog();return d!=null&&find(d.getWindow().getDecorView(),s)!=null;}
  void dismiss(){Dialog d=ShadowDialog.getLatestDialog();if(d!=null)d.dismiss();}
  String saved(){return a.sp.getString("tabs","");}
  @Test public void bothPresentShowsBoth(){env(true,true,SAVED);assertTrue(a.recoOk);assertTrue(a.widgetsOk);assertEquals("[home, recommendations, music, w:7, apps, widgets, livetv]",a.tabs.toString());}
  @Test public void providerOnlyHidesWidgetsKeepsReco(){env(true,false,SAVED);assertEquals("[home, recommendations, music, apps, livetv]",a.tabs.toString());}
  @Test public void widgetsOnlyHidesReco(){env(false,true,SAVED);assertEquals("[home, music, w:7, apps, widgets, livetv]",a.tabs.toString());}
  @Test public void neitherHidesBoth(){env(false,false,SAVED);assertEquals("[home, music, apps, livetv]",a.tabs.toString());}
  @Test public void savedOrderAndWidgetIdsSurviveManagementSavesWhileHidden(){env(false,false,SAVED);a.tabMenu("music");find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),"Move left").performClick();drain();assertEquals("music,w:7,home,recommendations,apps,widgets,livetv",saved());a.addTab();assertFalse(dialogHas("recommendations"));assertFalse(dialogHas("widgets"));assertFalse(dialogHas("fullscreen"));assertTrue(dialogHas("books"));dismiss();}
  @Test public void relaunchWithFrameworksReturnsHiddenTabsInPlace(){env(false,false,SAVED);a.tabMenu("apps");find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),"Move right").performClick();drain();String s=saved();assertTrue(s,s.contains("recommendations")&&s.contains("w:7")&&s.contains("widgets"));c.pause().stop().destroy();c=null;env2(s);assertTrue(a.tabs.contains("recommendations"));assertTrue(a.tabs.contains("w:7"));assertEquals(s,a.tabs.toString().replace("[","").replace("]","").replace(", ",","));}
  void relaunchSave(String saved,String id,String btn){env(false,false,saved);a.tabMenu(id);find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),btn).performClick();drain();}
  @Test public void noOpSaveKeepsLeadingHiddenTabsFirst(){env(false,false,"widgets,home,music");a.tabMenu("music");dismiss();a.sp.edit().putString("tabs",TabOrder.merge(Arrays.asList("widgets","home","music"),a.tabs,a.widgetsOk,a.recoOk).toString().replace("[","").replace("]","").replace(", ",",")).commit();assertEquals("widgets,home,music",saved());}
  @Test public void leadingHiddenSurviveRealMoveSaves(){String[] in={"widgets,home,music,apps","recommendations,home,music,apps","w:7,home,music,apps","widgets,w:7,recommendations,home,music,apps"};for(String s:in){relaunchSave(s,"apps","Move left");String r=saved();String pre=s.substring(0,s.indexOf("home"));assertTrue(s+" -> "+r,r.startsWith(pre+"home"));assertTrue(r,r.endsWith("apps,music"));c.pause().stop().destroy();c=null;}}
  @Test public void explicitRemovalOfLeadingHiddenStillPreserved(){env(true,true,"widgets,home,music");a.tabMenu("widgets");find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),"Remove").performClick();drain();assertFalse(saved(),saved().contains("widgets"));}
  void env2(String s){env(true,true,s);}
  @Test public void addMenusOfferEachFrameworkIndependently(){env(true,false,"home,music");a.addTab();assertTrue(dialogHas("recommendations"));assertFalse(dialogHas("widgets"));assertFalse(dialogHas("fullscreen"));dismiss();TabManagement.show(a);assertFalse(dialogHas("fullscreen widget"));dismiss();}
  @Test public void widgetOnlyAddOffersWidgetsNotReco(){env(false,true,"home,music");a.addTab();assertFalse(dialogHas("recommendations"));assertTrue(dialogHas("widgets"));assertTrue(dialogHas("fullscreen"));dismiss();TabManagement.show(a);assertTrue(dialogHas("fullscreen widget"));dismiss();}
  @Test public void bothAddMenuOffersBoth(){env(true,true,"home,music");a.addTab();assertTrue(dialogHas("recommendations")&&dialogHas("widgets")&&dialogHas("fullscreen"));dismiss();}
  @Test public void neitherAddMenuOffersNeither(){env(false,false,"home,music");a.addTab();assertFalse(dialogHas("recommendations")||dialogHas("widgets")||dialogHas("fullscreen"));assertTrue(dialogHas("books"));dismiss();}
  @Test public void manageListAndUnavailableSelectionFallBackToHome(){env(false,false,SAVED);a.select("recommendations");drain();assertEquals("home",a.cur);a.select("w:7");drain();assertEquals("home",a.cur);Intent i=new Intent().putExtra("openTab","widgets");a.onNewIntent(i);drain();assertEquals("home",a.cur);assertFalse(a.tabs.contains("widgets"));}
  @Test public void recoStaysOptionalAndNeverAutoEnabled(){recoPref=false;env(true,true,"home,music");assertTrue(a.recoOk);assertFalse(a.tabs.contains("recommendations"));assertFalse(a.sp.getBoolean("recoEnabled",true));}
  @Test public void absentProviderDetectsNoReco(){env(false,false,"home,music");assertFalse(a.detectReco());}
}
