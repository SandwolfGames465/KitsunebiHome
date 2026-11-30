package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowApplication;

/** Real Settings.Secure, receiver and PermActivity under Robolectric API 28. Not hardware tests. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome") @LooperMode(LooperMode.Mode.PAUSED)
public class SecureSettingsAccessTest {
  Application app; ComponentName me; String full, shortForm;
  static class Rec implements SecureSettingsAccess.Store {
    Map<String,String> m=new HashMap<String,String>(); List<String> writes=new ArrayList<String>(); boolean failList, failGlobal, throwPut;
    public String get(String k){ return m.get(k); }
    public int getInt(String k,int d){ String v=m.get(k); return v==null?d:Integer.parseInt(v); }
    public boolean put(String k,String v){ if(throwPut) throw new SecurityException("revoked"); if(failList) return false; writes.add(k); m.put(k,v); return true; }
    public boolean putInt(String k,int v){ if(throwPut) throw new SecurityException("revoked"); if(failGlobal) return false; writes.add(k); m.put(k,""+v); return true; }
  }
  @Before public void before(){ app=RuntimeEnvironment.getApplication(); me=new ComponentName(app,HomeKeyService.class); full=me.flattenToString(); shortForm=me.flattenToShortString(); }
  static String L=SecureSettingsAccess.LIST, G=SecureSettingsAccess.GLOBAL;

  @Test public void deniedWritesNothing(){
    Rec r=new Rec(); r.m.put(L,"a/b"); assertFalse(SecureSettingsAccess.ensure(app,r,false)); assertTrue(r.writes.isEmpty());
    assertFalse(SecureSettingsAccess.has(app,SecureSettingsAccess.WRITE_SECURE));
    Settings.Secure.putString(app.getContentResolver(),L,"x/y");
    SecureSettingsAccess.ensure(app); assertEquals("x/y",Settings.Secure.getString(app.getContentResolver(),L));
  }
  @Test public void emptyNullAndOthersPreserved(){
    Rec r=new Rec(); assertTrue(SecureSettingsAccess.ensure(app,r,true)); assertEquals(full,r.m.get(L)); assertEquals("1",r.m.get(G));
    r=new Rec(); r.m.put(L,"  "); SecureSettingsAccess.ensure(app,r,true); assertEquals(full,r.m.get(L));
    r=new Rec(); r.m.put(L,"com.x/.A:Weird.Token/b:"); SecureSettingsAccess.ensure(app,r,true); assertEquals("com.x/.A:Weird.Token/b:"+full,r.m.get(L));
    r=new Rec(); r.m.put(L,"com.x/.A:com.y/.B"); SecureSettingsAccess.ensure(app,r,true); assertEquals("com.x/.A:com.y/.B:"+full,r.m.get(L));
  }
  @Test public void fullAndShortAreNotDuplicatedAndPrefixIsNotMatch(){
    for(String own:new String[]{full,shortForm}){ Rec r=new Rec(); r.m.put(L,"com.x/.A:"+own); r.m.put(G,"1");
      assertTrue(SecureSettingsAccess.ensure(app,r,true)); assertTrue(r.writes.isEmpty()); }
    Rec r=new Rec(); r.m.put(L,full+"Extra"); SecureSettingsAccess.ensure(app,r,true); assertEquals(full+"Extra:"+full,r.m.get(L));
    assertNull(SecureSettingsAccess.appended(full,me));
  }
  @Test public void globalOnlyAfterListSuccessAndIdempotent(){
    Rec r=new Rec(); r.failList=true; assertFalse(SecureSettingsAccess.ensure(app,r,true)); assertNull(r.m.get(G)); assertTrue(r.writes.isEmpty());
    r=new Rec(); r.failGlobal=true; assertFalse(SecureSettingsAccess.ensure(app,r,true)); assertEquals(full,r.m.get(L));
    r=new Rec(); SecureSettingsAccess.ensure(app,r,true); int n=r.writes.size(); SecureSettingsAccess.ensure(app,r,true); assertEquals(n,r.writes.size());
  }
  @Test public void revokedMidWriteDoesNotCrash(){
    Rec r=new Rec(); r.throwPut=true; assertFalse(SecureSettingsAccess.ensure(app,r,true));
  }
  @Test public void grantedUsesRealSettings(){
    ShadowApplication.getInstance().grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    assertTrue(SecureSettingsAccess.has(app,SecureSettingsAccess.WRITE_SECURE));
    Settings.Secure.putString(app.getContentResolver(),L,"x/y");
    assertTrue(SecureSettingsAccess.ensure(app)); assertEquals("x/y:"+full,Settings.Secure.getString(app.getContentResolver(),L));
    assertEquals(1,Settings.Secure.getInt(app.getContentResolver(),G,0));
  }
  @Test public void receiverAcceptsOnlyProtectedActions(){
    assertTrue(MyPackageReplacedReceiver.accepts(Intent.ACTION_MY_PACKAGE_REPLACED));
    assertTrue(MyPackageReplacedReceiver.accepts(Intent.ACTION_BOOT_COMPLETED));
    assertTrue(MyPackageReplacedReceiver.accepts("android.intent.action.LOCKED_BOOT_COMPLETED"));
    assertFalse(MyPackageReplacedReceiver.accepts("com.evil.ACTION")); assertFalse(MyPackageReplacedReceiver.accepts(null));
    ShadowApplication.getInstance().grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    new MyPackageReplacedReceiver().onReceive(app,new Intent("com.evil.ACTION").putExtra("x",1));
    assertNull(Settings.Secure.getString(app.getContentResolver(),L));
  }
  @Test public void receiverOnReceiveEachActionGrantedAndDenied(){
    String[] acts={Intent.ACTION_MY_PACKAGE_REPLACED,Intent.ACTION_BOOT_COMPLETED,"android.intent.action.LOCKED_BOOT_COMPLETED"};
    android.content.ContentResolver cr=app.getContentResolver();
    for(String act:acts){
      Settings.Secure.putString(cr,L,"x/y"); Settings.Secure.putInt(cr,G,0);
      new MyPackageReplacedReceiver().onReceive(app,new Intent(act));
      assertEquals("x/y",Settings.Secure.getString(cr,L)); assertEquals(0,Settings.Secure.getInt(cr,G,0));
    }
    ShadowApplication.getInstance().grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    for(String act:acts){
      Settings.Secure.putString(cr,L,"x/y"); Settings.Secure.putInt(cr,G,0);
      new MyPackageReplacedReceiver().onReceive(app,new Intent(act));
      assertEquals("x/y:"+full,Settings.Secure.getString(cr,L)); assertEquals(1,Settings.Secure.getInt(cr,G,0));
    }
  }
  @Test public void receiverReappliesSavedSoftmodOnAllActionsOnlyWithGrant(){
    String[] acts={Intent.ACTION_MY_PACKAGE_REPLACED,Intent.ACTION_BOOT_COMPLETED,"android.intent.action.LOCKED_BOOT_COMPLETED"};
    android.content.ContentResolver cr=app.getContentResolver();
    SoftmodSettings.prefs(app).edit().clear().putString(SoftmodSettings.K_OWN_HIDE,"bluetooth").commit();
    for(String act:acts){
      Settings.Secure.putString(cr,SoftmodSettings.ICON_LIST,"rotate"); Settings.Secure.putString(cr,L,"x/y");
      new MyPackageReplacedReceiver().onReceive(app,new Intent(act));
      assertEquals("rotate",Settings.Secure.getString(cr,SoftmodSettings.ICON_LIST));
      assertEquals("x/y",Settings.Secure.getString(cr,L));
    }
    ShadowApplication.getInstance().grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    for(String act:acts){
      Settings.Secure.putString(cr,SoftmodSettings.ICON_LIST,"rotate"); Settings.Secure.putString(cr,L,"x/y");
      new MyPackageReplacedReceiver().onReceive(app,new Intent(act));
      assertEquals("rotate,bluetooth",Settings.Secure.getString(cr,SoftmodSettings.ICON_LIST));
      assertEquals("x/y:"+full,Settings.Secure.getString(cr,L));
    }
    assertTrue(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE));
  }
  @Test public void bootWriteFailureIsGraceful(){
    SoftmodSettings.prefs(app).edit().clear().putString(SoftmodSettings.K_OWN_HIDE,"bluetooth").putBoolean(SoftmodSettings.K_ADB_KEEP,true).putInt(SoftmodSettings.K_ADB_USB,1).commit();
    SoftmodSettings.Store bad=new SoftmodSettings.Store(){
      public String get(String n,String k){ return ""; }
      public boolean put(String n,String k,String v){ throw new SecurityException("revoked"); }
      public int getInt(String n,String k,int d){ return 0; }
      public boolean putInt(String n,String k,int v){ throw new SecurityException("revoked"); } };
    SoftmodSettings.applySaved(app,bad,true,30);
    assertTrue(SoftmodSettings.prefs(app).contains(SoftmodSettings.K_OWN_HIDE));
  }
  @Test public void rawBoundaryWhitespacePreserved(){
    assertEquals(" a/b :"+full,SecureSettingsAccess.appended(" a/b ",me));
    assertEquals(full,SecureSettingsAccess.appended(" ",me));
  }
  void texts(View v,List<String> out){ if(v instanceof TextView) out.add(((TextView)v).getText().toString()); if(v instanceof ViewGroup){ ViewGroup g=(ViewGroup)v; for(int i=0;i<g.getChildCount();i++) texts(g.getChildAt(i),out);} }
  @Test public void permCardsShowExactCommandsAndStatus(){
    PermActivity a=Robolectric.buildActivity(PermActivity.class).setup().get(); List<String> t=new ArrayList<String>(); texts(a.getWindow().getDecorView(),t);
    String p=app.getPackageName();
    assertTrue(t.contains("adb shell pm grant "+p+" android.permission.WRITE_SECURE_SETTINGS"));
    assertTrue(t.contains("adb shell pm grant "+p+" android.permission.DUMP"));
    assertTrue(t.contains("Copy command")); assertTrue(t.contains("ADB only")); assertFalse(a.granted("wss")); assertFalse(a.granted("dump")); assertFalse(a.request("wss"));
    ShadowApplication.getInstance().grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    assertTrue(a.granted("wss")); assertFalse(a.granted("dump"));
  }
}
