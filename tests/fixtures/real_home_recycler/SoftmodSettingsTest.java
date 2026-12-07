package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** SoftmodSettings logic with a fake Settings store, plus real MainActivity OSD label gating. Robolectric API 28, not hardware. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class SoftmodSettingsTest {
  static final String WSS="android.permission.WRITE_SECURE_SETTINGS";
  static class Fake implements SoftmodSettings.Store {
    Map<String,String> m=new HashMap<String,String>(); int writes=0; boolean throwWrite=false, refuse=false, throwRead=false;
    public String get(String ns,String k){ if(throwRead) throw new SecurityException("r"); return m.get(ns+"/"+k); }
    public boolean put(String ns,String k,String v){ writes++; if(throwWrite) throw new SecurityException("w"); if(refuse) return false; m.put(ns+"/"+k,v); return true; }
    public int getInt(String ns,String k,int d){ if(throwRead) throw new SecurityException("r"); String v=m.get(ns+"/"+k); return v==null?d:Integer.parseInt(v); }
    public boolean putInt(String ns,String k,int v){ return put(ns,k,Integer.toString(v)); }
  }
  Application app; Fake f;
  @org.junit.After public void after(){ if(runtime!=null)runtime.stop(); clearCarrierOwners(); GlobalOsd.dismiss(); OsdDialog.dismissAll(); }
  @Before public void before(){ clearCarrierOwners(); org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true); app=RuntimeEnvironment.getApplication(); f=new Fake(); SoftmodSettings.prefs(app).edit().clear().commit(); }
  static int idx(String token){ for(int i=0;i<SoftmodSettings.ICONS.length;i++) if(SoftmodSettings.ICONS[i][1].equals(token)) return i; throw new AssertionError(token); }
  String list(){ return f.m.get("secure/icon_blacklist"); }


  static void clearCarrierOwners() {
    try {
      java.lang.reflect.Field field=CarrierReapply.class.getDeclaredField("owners"); field.setAccessible(true);
      java.util.Map<?,?> owners=(java.util.Map<?,?>)field.get(null);
      for(Object owner:new java.util.ArrayList<Object>(owners.keySet())) CarrierReapply.detach(owner);
    } catch(Exception e) { throw new AssertionError(e); }
  }
  CarrierReapply runtime;
  boolean permission = true;
  void watch() {
    runtime = new CarrierReapply(app, f, "samsung", new CarrierReapply.Access() {
      public boolean allowed() { return permission; }
    });
    runtime.start();
  }
  void advance(long ms) {
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
  }
  void resetAndNotify(String value) {
    f.m.put("secure/icon_blacklist", value);
    app.getContentResolver().notifyChange(android.provider.Settings.Secure.getUriFor(SoftmodSettings.ICON_LIST), null);
    advance(400);
  }
  void enableCarrier() { assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true)); }
  @Test public void carrierRuntimeObservesActualProviderNotificationAfterReset() {
    enableCarrier(); watch();
    resetAndNotify("external_after_restart");
    for(String token:SoftmodSettings.CARRIER_TOKENS) assertTrue(list().contains(token));
    assertTrue(list().startsWith("external_after_restart,"));
  }
  @Test public void carrierRuntimeLateBootCheckRepairsMissedNotification() {
    enableCarrier(); watch();
    advance(16000);
    f.m.put("secure/icon_blacklist","late_systemui");
    advance(45000);
    assertTrue(list().startsWith("late_systemui,"));
    assertTrue(list().contains(SoftmodSettings.CARRIER_TOKENS[0]));
  }
  @Test public void carrierRuntimeOwnNotificationsAndDuplicateAttachDoNotWrite() {
    enableCarrier(); watch(); int n=f.writes;
    runtime.start(); runtime.refresh(); runtime.observer.onChange(false); runtime.observer.onChange(false,null);
    advance(61000);
    assertEquals(n,f.writes);
  }
  @Test public void carrierRuntimeOffBeforeQueuedRepairDoesNotRehide() {
    enableCarrier(); watch();
    f.m.put("secure/icon_blacklist","external");
    runtime.changed();
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    advance(65000);
    assertEquals("external",list()); assertFalse(runtime.observing);
  }
  @Test public void carrierRuntimeRevocationDetachesAndNoWrites() {
    enableCarrier(); watch(); int n=f.writes;
    permission=false; runtime.refresh();
    resetAndNotify("revoked"); advance(65000);
    assertEquals(n,f.writes); assertEquals("revoked",list()); assertFalse(runtime.observing);
  }
  @Test public void carrierRuntimeTeardownAndReconnectFreshReads() {
    enableCarrier(); watch(); runtime.stop();
    int n=f.writes; resetAndNotify("while_disconnected"); advance(65000);
    assertEquals(n,f.writes);
    watch(); assertTrue(list().startsWith("while_disconnected,"));
  }
  @Test public void carrierRuntimeDoesNotAdoptPreexistingUnownedTokenOnReset() {
    f.m.put("secure/icon_blacklist",SoftmodSettings.CARRIER_TOKENS[0]);
    enableCarrier(); watch(); resetAndNotify("external");
    assertFalse(list().contains(SoftmodSettings.CARRIER_TOKENS[0]));
    assertTrue(list().contains(SoftmodSettings.CARRIER_TOKENS[1]));
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertEquals("external",list());
  }
  @Test public void carrierRuntimeRepeatedExternalRemovalStopsWriteFight() {
    enableCarrier(); watch();
    for(int i=0;i<6;i++) resetAndNotify("external");
    assertTrue(runtime.suspended); assertFalse(runtime.observing);
    int n=f.writes; advance(65000); assertEquals(n,f.writes);
  }
  @Test public void carrierRuntimeProviderFailureFailsClosedWithoutLosingJournal() {
    enableCarrier(); String mask=SoftmodSettings.prefs(app).getString(SoftmodSettings.K_CARRIER_ADDED,null);
    watch(); f.refuse=true; resetAndNotify("external");
    assertTrue(runtime.suspended); assertFalse(runtime.observing);
    assertEquals(mask,SoftmodSettings.prefs(app).getString(SoftmodSettings.K_CARRIER_ADDED,null));
  }
  @Test public void carrierRuntimeOffOrWrongManufacturerNeverRegisters() {
    watch(); assertFalse(runtime.observing); runtime.stop();
    enableCarrier();
    runtime=new CarrierReapply(app,f,"other",new CarrierReapply.Access(){public boolean allowed(){return true;}});
    runtime.start(); assertFalse(runtime.observing);
  }
  @Test public void carrierRuntimePendingJournalIsNotReapplied() {
    enableCarrier();
    SoftmodSettings.prefs(app).edit().putBoolean(SoftmodSettings.K_CARRIER_PENDING,true).commit();
    f.m.put("secure/icon_blacklist","pending"); int n=f.writes;
    watch(); SoftmodSettings.applySaved(app,f,true,28,"samsung"); advance(65000);
    assertFalse(runtime.observing); assertEquals(n,f.writes);
  }
  @Test public void carrierRuntimeOffOnReattachesWithoutQuickStarPackage() {
    watch(); assertFalse(runtime.observing);
    enableCarrier(); advance(1); assertTrue(runtime.observing);
    resetAndNotify("no_quickstar");
    assertTrue(list().contains(SoftmodSettings.CARRIER_TOKENS[0]));
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    advance(1); assertFalse(runtime.observing);
  }

  @Test public void carrierBootJobSchedulesOnlyEnabledSamsungWithGrant() {
    org.robolectric.shadows.ShadowBuild.setManufacturer("samsung");
    org.robolectric.Shadows.shadowOf(app).grantPermissions(WSS);
    android.app.job.JobScheduler jobs=(android.app.job.JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    CarrierBootJob.schedule(app); assertNull(jobs.getPendingJob(CarrierBootJob.ID));
    enableCarrier(); CarrierBootJob.schedule(app);
    assertNotNull(jobs.getPendingJob(CarrierBootJob.ID)); jobs.cancelAll();
    org.robolectric.shadows.ShadowBuild.setManufacturer("other");
    CarrierBootJob.schedule(app); assertNull(jobs.getPendingJob(CarrierBootJob.ID));
    org.robolectric.shadows.ShadowBuild.setManufacturer("samsung");
    org.robolectric.Shadows.shadowOf(app).denyPermissions(WSS);
    CarrierBootJob.schedule(app); assertNull(jobs.getPendingJob(CarrierBootJob.ID));
  }
  @Test public void carrierBootJobStopAndDestroyRemovePendingWork() {
    org.robolectric.android.controller.ServiceController<CarrierBootJob> host=Robolectric.buildService(CarrierBootJob.class).create();
    CarrierBootJob job=host.get();
    assertTrue(job.onStartJob(null)); assertFalse(job.onStopJob(null));
    assertFalse(job.handler.hasMessages(0)); host.destroy(); advance(70000);
  }
  @Test public void carrierSharedLifecycleDuplicateOwnerAndLastDetach() throws Exception {
    java.lang.reflect.Field field=CarrierReapply.class.getDeclaredField("shared"); field.setAccessible(true);
    Object one=new Object(), two=new Object();
    try {
      CarrierReapply.attach(app,one); Object original=field.get(null);
      CarrierReapply.attach(app,one); CarrierReapply.attach(app,two);
      assertSame(original,field.get(null));
      CarrierReapply.detach(one); assertSame(original,field.get(null));
      CarrierReapply.detach(two); assertNull(field.get(null));
    } finally { CarrierReapply.detach(one); CarrierReapply.detach(two); }
  }
  @Test public void carrierBootDoesNotReaddTokenWeNeverOwned() {
    f.m.put("secure/icon_blacklist",SoftmodSettings.CARRIER_TOKENS[0]); enableCarrier();
    f.m.put("secure/icon_blacklist","external");
    SoftmodSettings.applySaved(app,f,true,28,"samsung");
    assertFalse(list().contains(SoftmodSettings.CARRIER_TOKENS[0]));
    assertTrue(list().contains(SoftmodSettings.CARRIER_TOKENS[1]));
  }
  @Test public void carrierRuntimeNoMissingOwnedTokenPreservesExactProviderValue() {
    enableCarrier();
    String exact=" wifi , "+list()+" , ";
    f.m.put("secure/icon_blacklist",exact); int n=f.writes;
    watch(); runtime.recheck(); SoftmodSettings.applySaved(app,f,true,28,"samsung");
    assertEquals(exact,list()); assertEquals(n,f.writes);
  }
  @Test public void carrierRuntimeEmptyOwnershipDoesNotTurnNullIntoEmpty() {
    f.m.put("secure/icon_blacklist",SoftmodSettings.join(Arrays.asList(SoftmodSettings.CARRIER_TOKENS)));
    enableCarrier(); f.m.put("secure/icon_blacklist",null); int n=f.writes;
    watch(); runtime.recheck(); SoftmodSettings.applySaved(app,f,true,28,"samsung");
    assertNull(list()); assertEquals(n,f.writes);
  }
  @Test public void samsungCarrierGateAndPermissionMakeNoWrites(){
    assertTrue(SoftmodSettings.samsung("SAMSUNG"));
    assertFalse(SoftmodSettings.samsung(null));
    assertFalse(SoftmodSettings.setCarrier(app,f,true,"google",true));
    assertFalse(SoftmodSettings.setCarrier(app,f,false,"samsung",true));
    assertEquals(0,f.writes);
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_CARRIER_ADDED));
  }
  @Test public void carrierHidesAllFourActualSlotsAndRestoresOnlyOwnAdditions(){
    String original="vendor_x,slimindicator_lock_carrier,wifi";
    f.m.put("secure/icon_blacklist",original);
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    assertEquals(original+",slimindicator_home_carrier,slimindicator_panel_carrier,carrier",list());
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true)); // does not recapture masked state
    assertEquals(6,SoftmodSettings.tokens(list()).size());
    f.m.put("secure/icon_blacklist",list()+",other_tool");
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertEquals(original+",other_tool",list());
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_CARRIER_ADDED));
    assertEquals(1,f.m.size()); // no guessed Secure/System keys or logo-setting writes
  }
  @Test public void carrierBootReappliesOnlySamsungAndNeverAfterRestore(){
    f.m.put("secure/icon_blacklist","wifi");
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    f.m.put("secure/icon_blacklist","vendor_after_boot");
    SoftmodSettings.applySaved(app,f,true,28,"google");
    assertEquals("vendor_after_boot",list());
    SoftmodSettings.applySaved(app,f,true,28,"samsung");
    for(String token:SoftmodSettings.CARRIER_TOKENS) assertTrue(SoftmodSettings.tokens(list()).contains(token));
    assertTrue(list().startsWith("vendor_after_boot,"));
    int n=f.writes;
    SoftmodSettings.applySaved(app,f,true,28,"samsung"); assertEquals(n,f.writes);
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertEquals("vendor_after_boot",list());
    SoftmodSettings.applySaved(app,f,true,28,"samsung");
    assertEquals("vendor_after_boot",list());
  }
  @Test public void carrierFailureNeverEnablesBootPolicy(){
    f.m.put("secure/icon_blacklist","wifi");f.refuse=true;
    assertFalse(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    assertFalse(SoftmodSettings.prefs(app).getBoolean(SoftmodSettings.K_CARRIER_HIDE,false));
    f.refuse=false; int n=f.writes;
    SoftmodSettings.applySaved(app,f,true,28,"samsung"); assertEquals(n,f.writes);
    f.throwRead=true;
    assertFalse(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    assertEquals(n,f.writes);
  }
  @Test public void carrierBootPermissionAndNoSavedPolicyWriteNothing(){
    f.m.put("secure/icon_blacklist","wifi");
    SoftmodSettings.applySaved(app,f,true,28,"samsung");assertEquals(0,f.writes);
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    f.m.put("secure/icon_blacklist","wifi");int n=f.writes;
    SoftmodSettings.applySaved(app,f,false,28,"samsung");assertEquals(n,f.writes);
  }

  @Test public void carrierNullAndEmptyRoundTripsRemainDistinct(){
    for(String original:new String[]{null,""}) {
      f.m.put("secure/icon_blacklist",original);
      assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
      assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
      assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
      assertEquals(original,list());
      int n=f.writes;
      assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
      assertEquals(n,f.writes);
    }
  }
  @Test public void carrierNullOriginPreservesExternalEntries(){
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    f.m.put("secure/icon_blacklist",list()+",external");
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertEquals("external",list());
  }
  void retryPreservesExternalCarrier(){
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_CARRIER_ADDED));
    f.m.put("secure/icon_blacklist","wifi,slimindicator_home_carrier");
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertEquals("wifi,slimindicator_home_carrier",list());
  }
  @Test public void carrierRefusedWriteClearsMaskBeforeExternalTokenRetry(){
    f.m.put("secure/icon_blacklist","wifi"); f.refuse=true;
    assertFalse(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    f.refuse=false; retryPreservesExternalCarrier();
  }
  @Test public void carrierReadbackMismatchRollsBackFreshExternalEntries(){
    Fake mismatch=new Fake(){
      boolean once=true;
      public boolean put(String n,String k,String v){
        boolean ok=super.put(n,k,v);
        if(once){once=false;m.put(n+"/"+k,v+",external");}
        return ok;
      }
    };
    assertFalse(SoftmodSettings.setCarrier(app,mismatch,true,"samsung",true));
    assertEquals("external",mismatch.m.get("secure/icon_blacklist"));
    retryPreservesExternalCarrier();
  }
  @Test public void carrierUnknownRollbackKeepsJournalAndBlocksRetryUntilReconciled(){
    Fake broken=new Fake(){
      public boolean put(String n,String k,String v){
        boolean ok=super.put(n,k,v); throwRead=true; return ok;
      }
    };
    assertFalse(SoftmodSettings.setCarrier(app,broken,true,"samsung",true));
    assertTrue(SoftmodSettings.prefs(app).getBoolean(SoftmodSettings.K_CARRIER_PENDING,false));
    int n=broken.writes;
    assertFalse(SoftmodSettings.setCarrier(app,broken,true,"samsung",true));
    assertEquals(n,broken.writes);
    broken.throwRead=false;
    // Reconcile with a working provider while retaining the unresolved write's actual list.
    f.m.putAll(broken.m);
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertNull(list());
    retryPreservesExternalCarrier();
  }
  // Fail one commit after applying its in-memory edit, matching Android's disk-failure semantics.
  SharedPreferences failCommit(final SharedPreferences target, final int failAt){
    final int[] count={0};
    return (SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
      new Class[]{SharedPreferences.class},(proxy,method,args)->{
        Object result=method.invoke(target,args);
        if(!method.getName().equals("edit")) return result;
        final SharedPreferences.Editor editor=(SharedPreferences.Editor)result;
        return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
          new Class[]{SharedPreferences.Editor.class},(ep,em,ea)->{
            Object er=em.invoke(editor,ea);
            if(em.getName().equals("commit") && ++count[0]==failAt) return false;
            return er instanceof SharedPreferences.Editor ? ep : er;
          });
      });
  }
  @Test public void carrierPolicyCommitFailureRollsBackAndRecapturesExternalOwnership(){
    SharedPreferences p=failCommit(SoftmodSettings.prefs(app),2);
    assertFalse(SoftmodSettings.setCarrier(p,f,true,"samsung",true));
    assertNull(list());
    assertFalse(SoftmodSettings.prefs(app).getBoolean(SoftmodSettings.K_CARRIER_HIDE,false));
    retryPreservesExternalCarrier();
  }
  @Test public void carrierJournalCommitFailureDoesNotWriteProvider(){
    assertFalse(SoftmodSettings.setCarrier(failCommit(SoftmodSettings.prefs(app),1),f,true,"samsung",true));
    assertEquals(0,f.writes);
    retryPreservesExternalCarrier();
  }
  @Test public void carrierFalsePutWithSideEffectStillRollsBack(){
    Fake ambiguous=new Fake(){
      public boolean put(String n,String k,String v){super.put(n,k,v);return false;}
    };
    assertFalse(SoftmodSettings.setCarrier(app,ambiguous,true,"samsung",true));
    assertNull(ambiguous.m.get("secure/icon_blacklist"));
    // False rollback result is deliberately unresolved even when the side effect succeeded.
    assertTrue(SoftmodSettings.prefs(app).getBoolean(SoftmodSettings.K_CARRIER_PENDING,false));
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    retryPreservesExternalCarrier();
  }
  @Test public void carrierCleanupCommitFailureKeepsJournalEvenInMemory(){
    f.refuse=true;
    assertFalse(SoftmodSettings.setCarrier(failCommit(SoftmodSettings.prefs(app),2),f,true,"samsung",true));
    assertTrue(SoftmodSettings.prefs(app).getBoolean(SoftmodSettings.K_CARRIER_PENDING,false));
    f.refuse=false;
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    retryPreservesExternalCarrier();
  }
  @Test public void carrierRestoreCommitFailureRetainsOwnershipForRetry(){
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",true));
    assertFalse(SoftmodSettings.setCarrier(failCommit(SoftmodSettings.prefs(app),1),f,true,"samsung",false));
    assertTrue(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_CARRIER_ADDED));
    assertTrue(SoftmodSettings.setCarrier(app,f,true,"samsung",false));
    assertNull(list());
  }

  @Test public void hideKeepsUnknownTokensAndOrder(){
    f.m.put("secure/icon_blacklist","vendor_x,wifi,other_tool");
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("bluetooth"),true));
    assertEquals("vendor_x,wifi,other_tool,bluetooth",list());
    assertTrue(SoftmodSettings.hidden(list(),idx("wifi")));
  }
  @Test public void showRemovesOnlyPresentGroupAliasesAndNeverInventsSamsungSlots(){
    f.m.put("secure/icon_blacklist","zen,volume,sec_unknown,no_sim,mobile");
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("volume"),false));
    assertEquals("sec_unknown,no_sim,mobile",list());
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("mobile"),false));
    assertEquals("sec_unknown",list());
    f.m.put("secure/icon_blacklist","");
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("mobile"),true));
    assertEquals("mobile",list()); // canonical only, no alias guessed
  }
  @Test public void hidingWhenAliasAlreadyPresentAddsNothing(){
    f.m.put("secure/icon_blacklist","no_sim");
    assertEquals("no_sim",SoftmodSettings.withIcon("no_sim",idx("mobile"),true));
  }
  @Test public void noPermissionMeansZeroWrites(){
    assertFalse(SoftmodSettings.setIcon(app,f,false,0,true));
    assertFalse(SoftmodSettings.setUsb(app,f,false,true));
    assertFalse(SoftmodSettings.setWifi(app,f,false,30,true));
    assertFalse(SoftmodSettings.writeInt(f,false,"secure","clock_seconds",true));
    SoftmodSettings.applySaved(app,f,false,30);
    assertEquals(0,f.writes);
  }
  @Test public void initialOpenSavesNothingAndBootWithoutSavedKeyWritesNothing(){
    f.m.put("secure/icon_blacklist","wifi");
    SoftmodSettings.applySaved(app,f,true,30);
    assertEquals(0,f.writes);
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE));
  }
  @Test public void failedWriteDoesNotSavePolicy(){
    f.refuse=true; assertFalse(SoftmodSettings.setIcon(app,f,true,0,true));
    f.refuse=false; f.throwWrite=true; assertFalse(SoftmodSettings.setIcon(app,f,true,0,true));
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE));
  }
  @Test public void bootReappliesOwnedPolicyPreservingOtherUnknowns(){
    f.m.put("secure/icon_blacklist","wifi");
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("bluetooth"),true));
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("wifi"),false));
    f.m.put("secure/icon_blacklist","wifi,tool_added"); // system or another tool reset it
    SoftmodSettings.applySaved(app,f,true,30);
    assertEquals("tool_added,bluetooth",list());
  }
  @Test public void vpnHideShowReadbackDedupeAndBoot(){
    f.m.put("secure/icon_blacklist","vendor_x,vpn,wifi");
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("vpn"),true));
    assertEquals("vendor_x,vpn,wifi",list());
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("vpn"),false));
    assertEquals("vendor_x,wifi",list());
    assertTrue(SoftmodSettings.setIcon(app,f,true,idx("vpn"),true));
    assertEquals("vendor_x,wifi,vpn",list());
    f.m.put("secure/icon_blacklist","wifi");
    SoftmodSettings.applySaved(app,f,true,30);
    assertTrue(SoftmodSettings.hidden(list(),idx("vpn")));
    assertTrue(list().startsWith("wifi"));
  }
  @Test public void vpnDeniedWriteFailsWithoutOwnedState(){
    f.refuse=true; assertFalse(SoftmodSettings.setIcon(app,f,true,idx("vpn"),true));
  }
  @Test public void bootPrefsLiveInDeviceProtectedStorage(){
    SoftmodSettings.setIcon(app,f,true,0,true);
    SharedPreferences dp=app.createDeviceProtectedStorageContext().getSharedPreferences(SoftmodSettings.PREFS,0);
    assertTrue(dp.contains(SoftmodSettings.K_OWN_HIDE));
    assertTrue(app.createDeviceProtectedStorageContext().isDeviceProtectedStorage());
  }
  @Test public void readbackFailureReportsNotApplied(){
    f.m.put("secure/icon_blacklist","");
    SoftmodSettings.Store ignoring=new SoftmodSettings.Store(){
      public String get(String n,String k){ return ""; } public boolean put(String n,String k,String v){ return true; }
      public int getInt(String n,String k,int d){ return 0; } public boolean putInt(String n,String k,int v){ return true; } };
    assertFalse(SoftmodSettings.setIcon(app,ignoring,true,0,true));
    assertFalse(SoftmodSettings.writeInt(ignoring,true,"secure","clock_seconds",true));
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE));
  }
  @Test public void systemWriteSecurityExceptionIsNotApplied(){
    f.throwWrite=true;
    assertFalse(SoftmodSettings.writeInt(f,true,"system","status_bar_show_battery_percent",true));
    f.throwRead=true; assertEquals(-1,SoftmodSettings.readInt(f,"system","status_bar_show_battery_percent"));
    assertEquals(SoftmodSettings.UNAVAILABLE,SoftmodSettings.usbState(f));
  }
  @Test public void clockSecondsAndBatteryRoundTrip(){
    assertTrue(SoftmodSettings.writeInt(f,true,"secure","clock_seconds",true)); assertEquals(1,SoftmodSettings.readInt(f,"secure","clock_seconds"));
    assertTrue(SoftmodSettings.writeInt(f,true,"system","status_bar_show_battery_percent",true));
    assertTrue(SoftmodSettings.writeInt(f,true,"secure","clock_seconds",false)); assertEquals(0,SoftmodSettings.readInt(f,"secure","clock_seconds"));
  }
  @Test public void adbStatesAndWirelessUnavailableBeforeApi30(){
    assertEquals(SoftmodSettings.OFF,SoftmodSettings.usbState(f));
    f.m.put("global/adb_enabled","1"); assertEquals(SoftmodSettings.ON,SoftmodSettings.usbState(f));
    assertEquals(SoftmodSettings.UNAVAILABLE,SoftmodSettings.wifiState(f,29));
    assertEquals(SoftmodSettings.OFF,SoftmodSettings.wifiState(f,30));
    int w=f.writes; assertFalse(SoftmodSettings.setWifi(app,f,true,29,true)); assertEquals(w,f.writes);
  }
  @Test public void keepDefaultsOffAndOpeningWritesNothing(){
    assertFalse(SoftmodSettings.prefs(app).getBoolean(SoftmodSettings.K_ADB_KEEP,false));
    f.m.put("global/adb_enabled","0"); SoftmodSettings.applySaved(app,f,true,30); assertEquals(0,f.writes);
  }
  @Test public void keepCapturesOnlyTheTransportThatIsOnAndBootRestoresIt(){
    f.m.put("global/adb_enabled","1"); f.m.put("global/adb_wifi_enabled","0");
    SoftmodSettings.setKeep(app,f,30,true);
    f.m.put("global/adb_enabled","0"); // reset by reboot
    SoftmodSettings.applySaved(app,f,true,30);
    assertEquals("1",f.m.get("global/adb_enabled")); assertEquals("0",f.m.get("global/adb_wifi_enabled"));
  }
  @Test public void turningTransportOffStopsBootResurrectingIt(){
    f.m.put("global/adb_enabled","1"); f.m.put("global/adb_wifi_enabled","1");
    SoftmodSettings.setKeep(app,f,30,true);
    assertTrue(SoftmodSettings.setWifi(app,f,true,30,false));
    assertTrue(SoftmodSettings.setUsb(app,f,true,false));
    f.writes=0; SoftmodSettings.applySaved(app,f,true,30);
    assertEquals(0,f.writes); assertEquals("0",f.m.get("global/adb_enabled")); assertEquals("0",f.m.get("global/adb_wifi_enabled"));
  }
  @Test public void bootNeverTurnsAdbOffAndKeepOffDoesNothing(){
    f.m.put("global/adb_enabled","1");
    SoftmodSettings.prefs(app).edit().putBoolean(SoftmodSettings.K_ADB_KEEP,false).putInt(SoftmodSettings.K_ADB_USB,1).commit();
    f.m.put("global/adb_enabled","0"); SoftmodSettings.applySaved(app,f,true,30); assertEquals(0,f.writes);
    SoftmodSettings.prefs(app).edit().putBoolean(SoftmodSettings.K_ADB_KEEP,true).putInt(SoftmodSettings.K_ADB_USB,0).commit();
    f.m.put("global/adb_enabled","1"); SoftmodSettings.applySaved(app,f,true,30); assertEquals(0,f.writes); assertEquals("1",f.m.get("global/adb_enabled"));
  }
  @Test public void applySavedStaticNeverThrowsWithoutGrant(){ SoftmodSettings.applySaved(app); }

  // ---- OSD label gating on the real MainActivity ----
  static void collect(View v,List<String> out){
    if(v instanceof TextView) out.add(String.valueOf(((TextView)v).getText()));
    if(v instanceof ViewGroup){ ViewGroup g=(ViewGroup)v; for(int i=0;i<g.getChildCount();i++) collect(g.getChildAt(i),out); }
  }
  List<String> osdLabels(MainActivity a){
    LauncherControls.showOsd(a);
    List<String> out=new ArrayList<String>(); collect(GlobalOsd.panelForTest(),out); GlobalOsd.dismiss(); return out;
  }
  @Test public void osdRowHiddenWithoutGrantAndPresentWithGrantAndHiddenAgainAfterRevoke(){
    app.getSharedPreferences("k",0).edit().putBoolean("permOnboarded",true).apply();
    MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().visible().get();
    assertFalse(osdLabels(a).contains(SoftmodSettings.LABEL));
    assertFalse(osdLabels(a).toString().contains("Softmod"));
    org.robolectric.Shadows.shadowOf(app).grantPermissions(WSS);
    assertTrue(osdLabels(a).contains("\u2605 Softmod Settings"));
    org.robolectric.Shadows.shadowOf(app).denyPermissions(WSS);
    assertFalse(osdLabels(a).toString().contains("Softmod"));
  }
  @Test public void showWithoutGrantOpensNothing(){
    MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().visible().get();
    SoftmodSettings.show(a); assertNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
  }
  @Test public void softmodDialogOpensWithGrantAndShowsSectionsAndAccessibilityStatus(){
    org.robolectric.Shadows.shadowOf(app).grantPermissions(WSS);
    MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().visible().get();
    SoftmodSettings.show(a); Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
    List<String> t=new ArrayList<String>(); collect(d.getWindow().getDecorView(),t); String all=t.toString();
    assertTrue(all.contains("Bluetooth")); assertTrue(all.contains("USB debugging")); assertTrue(all.contains("Keep ADB on at boot"));
    assertTrue(all.contains("Home key service")); assertTrue(all.contains("Enable now / recheck"));
    assertFalse(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE)); // opening saves nothing
    org.robolectric.Shadows.shadowOf(app).denyPermissions(WSS);
    org.robolectric.Shadows.shadowOf(app).denyPermissions(WSS);
    d.dismiss();
  }
}
