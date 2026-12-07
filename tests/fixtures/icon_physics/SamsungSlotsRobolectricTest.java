package com.android.cts.kitsunebihome;
import android.app.*;import android.os.Build;import android.view.*;import android.widget.*;
import java.util.*;import org.junit.*;import static org.junit.Assert.*;
import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
@RunWith(RobolectricTestRunner.class) @Config(sdk={21,24,28},manifest=Config.NONE)
public class SamsungSlotsRobolectricTest {
 Application app;CarrierSlotsRobolectricTest.Fake f;String maker;
 @Before public void setup(){app=RuntimeEnvironment.getApplication();f=new CarrierSlotsRobolectricTest.Fake();SoftmodSettings.prefs(app).edit().clear().commit();maker=Build.MANUFACTURER;}
 @After public void done(){ReflectionHelpers.setStaticField(Build.class,"MANUFACTURER",maker);GlobalOsd.dismiss();OsdDialog.dismissAll();}
 String list(){return f.get("secure",SoftmodSettings.ICON_LIST);}
 boolean apply(int row,boolean hide){return SoftmodSettings.setSamsungIcon(app,f,true,"samsung",row,hide);}
 @Test public void authoritativeSlotsAndNoDuplicateControls(){
  Set<String> all=new HashSet<>();for(String[] row:SoftmodSettings.SAMSUNG_ICONS)for(int j=1;j<row.length;j++)assertTrue(all.add(row[j]));
  for(String slot:new String[]{"fuseboxon","ims_volte","ims_volte2","nfc","nfc_on","battery_icon","data_saver","power_saver","mode","bluetooth_connected"})assertTrue(all.contains(slot));
  assertFalse(all.contains("hotspot"));assertEquals(8,SoftmodSettings.samsungRows("Samsung").length);assertEquals(0,SoftmodSettings.samsungRows("google").length);
 }
 @Test public void everyRowRoundTripsPreservingUnrelatedAndExternal(){
  for(int row=0;row<8;row++){f.put("secure",SoftmodSettings.ICON_LIST," wifi, vendor ,wifi,, ");
   assertTrue(apply(row,true));String first=list();assertTrue(apply(row,true));assertEquals(first,list());
   f.put("secure",SoftmodSettings.ICON_LIST,list()+",external");assertTrue(apply(row,false));assertEquals("wifi,vendor,external",list());}
 }
 @Test public void pairedNfcAlwaysWritesBothEvenWhenOneAlreadyPresent(){
  f.put("secure",SoftmodSettings.ICON_LIST,"nfc_on,wifi");assertTrue(apply(0,true));assertEquals("nfc_on,wifi,nfc",list());
  assertTrue(apply(0,false));assertEquals("wifi",list());
 }
 @Test public void pairedVolteAlwaysWritesBothAndRemovesBoth(){
  f.put("secure",SoftmodSettings.ICON_LIST,"ims_volte2,other");assertTrue(apply(1,true));assertEquals("ims_volte2,other,ims_volte",list());
  assertTrue(apply(1,false));assertEquals("other",list());
 }
 @Test public void nonSamsungDeniedAndRevokedWriteNothing(){
  assertFalse(SoftmodSettings.setSamsungIcon(app,f,true,"google",4,true));assertFalse(SoftmodSettings.setSamsungIcon(app,f,false,"samsung",4,true));assertEquals(0,f.writes);
 }
 @Test public void failedProviderDoesNotSavePolicy(){
  f.refuse=true;assertFalse(apply(4,true));assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE));
 }
 @Test public void bootAppliesPairsOnlyOnSamsungAndOffSurvivesBoot(){
  assertTrue(apply(0,true));assertTrue(apply(1,true));f.put("secure",SoftmodSettings.ICON_LIST,"external");
  SoftmodSettings.applySaved(app,f,true,Build.VERSION.SDK_INT,"google");assertEquals("external,nfc",list());
  SoftmodSettings.applySaved(app,f,true,Build.VERSION.SDK_INT,"samsung");for(String v:new String[]{"nfc","nfc_on","ims_volte","ims_volte2"})assertTrue(SoftmodSettings.tokens(list()).contains(v));
  assertTrue(apply(0,false));f.put("secure",SoftmodSettings.ICON_LIST,list()+",nfc_on");
  SoftmodSettings.applySaved(app,f,true,Build.VERSION.SDK_INT,"samsung");assertFalse(SoftmodSettings.tokens(list()).contains("nfc_on"));
 }
 @Test public void nullEmptyWhitespaceAndRepeatedOffAreIdempotent(){
  for(String cur:new String[]{null,""," , , "}){f.put("secure",SoftmodSettings.ICON_LIST,cur);assertTrue(apply(4,true));assertEquals("fuseboxon",list());assertTrue(apply(4,false));assertEquals("",list());assertTrue(apply(4,false));assertEquals("",list());}
 }
 List<String> labels(){
  Shadows.shadowOf(app).grantPermissions("android.permission.WRITE_SECURE_SETTINGS","android.permission.SYSTEM_ALERT_WINDOW");
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
  assertTrue(SoftmodSettings.granted(app));assertTrue(OsdWindow.available(app));SoftmodSettings.show(app);
  Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();assertNotNull(d);List<String> labels=new ArrayList<>();collect(d.getWindow().getDecorView(),labels);d.dismiss();return labels;}
 void collect(View v,List<String> out){if(v instanceof Switch)out.add(((Switch)v).getText().toString());if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collect(((ViewGroup)v).getChildAt(i),out);}
 @Test public void samsungUiHasOneNfcOneHotspotAndAllNewControls(){ReflectionHelpers.setStaticField(Build.class,"MANUFACTURER","samsung");List<String> labels=labels();assertEquals(1,Collections.frequency(labels,"NFC"));assertEquals(1,Collections.frequency(labels,"Hotspot"));assertTrue(labels.contains("fuseboxon"));assertTrue(labels.contains("ims_volte / ims_volte2"));}
 @Test public void otherUiHasNoSamsungControls(){ReflectionHelpers.setStaticField(Build.class,"MANUFACTURER","google");List<String> labels=labels();assertTrue(labels.contains("NFC"));assertFalse(labels.contains("fuseboxon"));assertFalse(labels.contains("ims_volte / ims_volte2"));}
}
