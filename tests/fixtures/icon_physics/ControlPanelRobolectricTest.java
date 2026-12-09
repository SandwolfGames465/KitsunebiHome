package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.*;
import android.content.res.Configuration;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,28},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ControlPanelRobolectricTest {
 Application app;
 @Before public void before(){
  app=RuntimeEnvironment.getApplication();GlobalOsd.dismiss();OsdDialog.dismissAll();
  MainActivity.foreground=null;HomeKeyService.instance=null;HomeKeyService.connected=false;PlayerActivity.current=null;
  app.getSharedPreferences("k",0).edit().clear().commit();
  shadowOf(app).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW);
  shadowOf(app).denyPermissions(SecureSettingsAccess.WRITE_SECURE);
  ShadowSettings.setCanDrawOverlays(true);UpdaterAvailability.pending=false;
 }
 @After public void after(){GlobalOsd.dismiss();OsdDialog.dismissAll();UpdaterAvailability.pending=false;}
 List<String> sections(List<LauncherControls.MenuEntry> es){List<String> s=new ArrayList<>();for(LauncherControls.MenuEntry e:es)s.add(e.section);return s;}
 TextView row(View v,String text){
  if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return(TextView)v;
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=row(g.getChildAt(i),text);if(r!=null)return r;}}return null;
 }
 OsdDialog top(){assertFalse(OsdDialog.OPEN.isEmpty());OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);assertTrue(d.isShowing());return d;}
 void enter(){assertTrue(GlobalOsd.open(app));assertTrue(row(GlobalOsd.panelForTest(),"Kitsunebi Settings").performClick());assertFalse(GlobalOsd.visible());}
 void key(OsdDialog d,int key){assertTrue(d.dispatchKeyEvent(new KeyEvent(0,key)));assertTrue(d.dispatchKeyEvent(new KeyEvent(1,key)));}
 void refreshBadges(boolean pending){shadowOf(android.os.Looper.getMainLooper()).idle();UpdaterAvailability.pending=pending;for(UpdaterBadge b:UpdaterBadge.ACTIVE)b.run();}
 @Test public void exactlyThreeApprovedTopLevelEntriesWhenGranted(){
  shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
  List<LauncherControls.MenuEntry> m=LauncherControls.topLevelModel(app);
  assertEquals(Arrays.asList("system","kitsunebi","softmod","accessibility"),sections(m));
  assertEquals("System Settings",m.get(0).label);assertEquals("Kitsunebi Settings",m.get(1).label);assertEquals("Softmod Settings",m.get(2).label);assertEquals("Accessibility Settings",m.get(3).label);
 }
 @Test public void deniedSoftmodIsAbsentAndCannotOpen(){
  assertEquals(Arrays.asList("system","kitsunebi","accessibility"),sections(LauncherControls.topLevelModel(app)));
  LauncherControls.open(app,"softmod");assertTrue(OsdDialog.OPEN.isEmpty());
 }
 @Test public void staleSoftmodSelectionRechecksPermission(){
  shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
  assertTrue(GlobalOsd.open(app));TextView soft=row(GlobalOsd.panelForTest(),"Softmod Settings");assertNotNull(soft);
  shadowOf(app).denyPermissions(SecureSettingsAccess.WRITE_SECURE);soft.performClick();assertTrue(OsdDialog.OPEN.isEmpty());
  assertFalse(sections(LauncherControls.topLevelModel(app)).contains("softmod"));
 }
 @Test public void allExistingNestedEntriesHaveUniqueOriginalRoutes(){
  List<String> s=sections(LauncherControls.kitsunebiModel(app));
  for(String required:new String[]{"general","updater","tabs","live","libraries","files"})assertEquals(required,1,Collections.frequency(s,required));
  assertEquals(new HashSet<String>(s).size(),s.size());
  assertFalse(s.contains("system"));assertFalse(s.contains("softmod"));assertFalse(s.contains("captions"));
  for(String section:s)assertTrue(section,GlobalOsd.allowedSection(section));
  assertTrue(GlobalOsd.allowedSection("kitsunebi"));assertFalse(GlobalOsd.allowedSection("unknown"));
 }
 @Test public void optionalInputsVendorAndCompactConditionsArePreserved(){
  List<String> s=sections(LauncherControls.kitsunebiModel(app));
  assertEquals(!HostInputs.detected(app).isEmpty(),s.contains("inputs"));
  assertEquals(NativeSettings.amlogic(app)!=null,s.contains("amlogic"));
  assertEquals(LauncherControls.compactAppsActions(app),s.contains("getMoreApps"));
  assertEquals(LauncherControls.compactAppsActions(app),s.contains("appsOrder"));
 }
 @Test public void outerMenuAndNestedRowsMatchSharedModels(){
  assertTrue(GlobalOsd.open(app));
  for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(app))assertNotNull(row(GlobalOsd.panelForTest(),e.label));
  assertNull(row(GlobalOsd.panelForTest(),"General Settings"));assertNull(row(GlobalOsd.panelForTest(),"Closed Captions"));
  row(GlobalOsd.panelForTest(),"Kitsunebi Settings").performClick();OsdDialog d=top();
  assertEquals(LauncherControls.kitsunebiModel(app).size(),d.body.getChildCount());
  for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(app)){TextView r=row(d.body,e.label);assertNotNull(e.label,r);assertTrue(r.isFocusable());assertTrue(r.isClickable());}
  assertNull(row(d.body,"Closed Captions"));
 }
 @Test public void liveCaptionsStayOnlyInsideLiveTv(){
  enter();OsdDialog settings=top();assertTrue(row(settings.body,"Live TV Settings").performClick());
  OsdDialog live=top();assertNotSame(settings,live);assertNotNull(row(live.body,"Closed Captions..."));
  row(live.body,"Closed Captions...").performClick();
  Intent intent=shadowOf(app).getNextStartedActivity();assertNotNull(intent);
  assertTrue(Settings.ACTION_CAPTIONING_SETTINGS.equals(intent.getAction())||Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(intent.getAction()));
 }
 @Test public void nestedSectionsReturnToExactSettingsThenControlPanel(){
  for(String label:new String[]{"General Settings","Live TV Settings","Tab Management","Libraries & Paths","File Manager Settings"}){
   for(int k:new int[]{KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_ESCAPE}){
    enter();OsdDialog settings=top();row(settings.body,label).performClick();OsdDialog child=top();assertNotSame(settings,child);
    key(child,k);assertSame(settings,top());assertFalse(GlobalOsd.visible());
    key(settings,k);assertTrue(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());GlobalOsd.dismiss();
   }
  }
 }
 @Test public void badgesMoveToOuterAndInnerWithoutChangingLabelsOrFocus(){
  assertTrue(GlobalOsd.open(app));TextView outer=row(GlobalOsd.panelForTest(),"Kitsunebi Settings");
  assertNotNull(outer);outer.requestFocus();boolean focus=outer.hasFocus();
  for(boolean p:new boolean[]{true,false,true}){refreshBadges(p);assertEquals(p,outer.getCompoundDrawablesRelative()[2]!=null);assertEquals(focus,outer.hasFocus());assertEquals("Kitsunebi Settings"+(p?", updates available":""),outer.getContentDescription());}
  assertTrue(outer.performClick());OsdDialog settings=top();TextView updater=row(settings.body,UpdaterSettings.LABEL);assertNotNull(updater);
  for(boolean p:new boolean[]{true,false,true}){refreshBadges(p);assertEquals(p,updater.getCompoundDrawablesRelative()[2]!=null);assertEquals(UpdaterSettings.LABEL+(p?", updates available":""),updater.getContentDescription());assertEquals(UpdaterSettings.LABEL,updater.getText().toString());}
  for(int i=0;i<settings.body.getChildCount();i++){TextView r=(TextView)settings.body.getChildAt(i);if(r!=updater)assertNull(r.getCompoundDrawablesRelative()[2]);}
 }
 @Test public void backButtonReturnsToOuterControlPanel(){
  enter();top().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();assertTrue(GlobalOsd.visible());assertTrue(OsdDialog.OPEN.isEmpty());
 }
 @Test public void systemSettingsKeepsExternalIntentAndNoInternalDialog(){
  assertTrue(GlobalOsd.open(app));row(GlobalOsd.panelForTest(),"System Settings").performClick();
  Intent i=shadowOf(app).getNextStartedActivity();assertNotNull(i);assertEquals(Settings.ACTION_SETTINGS,i.getAction());assertTrue((i.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);assertTrue(OsdDialog.OPEN.isEmpty());
 }
 @Test public void directLauncherSectionRouteOpensSameNestedModel(){
  LauncherControls.open(app,"kitsunebi");OsdDialog d=top();
  for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(app))assertNotNull(row(d.body,e.label));
  key(d,KeyEvent.KEYCODE_BACK);assertTrue(OsdDialog.OPEN.isEmpty());assertFalse(GlobalOsd.visible());
 }
}
