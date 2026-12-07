package com.android.cts.kitsunebihome;
import android.app.Application;
import android.content.SharedPreferences;
import android.provider.Settings;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk={21,24,28},manifest=Config.NONE)
public class CarrierSlotsRobolectricTest {
 Application app; SharedPreferences p; Fake f;
 static class Fake implements SoftmodSettings.Store {
  Map<String,String> m=new LinkedHashMap<>(); int writes; boolean refuse;
  public String get(String n,String k){return m.get(n+"/"+k);}
  public boolean put(String n,String k,String v){writes++;if(refuse)return false;m.put(n+"/"+k,v);return true;}
  public int getInt(String n,String k,int d){String v=get(n,k);return v==null?d:Integer.parseInt(v);}
  public boolean putInt(String n,String k,int v){return put(n,k,Integer.toString(v));}
 }
 @Before public void init(){app=RuntimeEnvironment.getApplication();p=SoftmodSettings.prefs(app);p.edit().clear().commit();f=new Fake();}
 boolean toggle(boolean on){return SoftmodSettings.setCarrier(p,f,true,"samsung",on);}
 String list(){return f.get("secure",SoftmodSettings.ICON_LIST);}
 void list(String s){f.m.put("secure/"+SoftmodSettings.ICON_LIST,s);}
 void all(){List<String> t=SoftmodSettings.tokens(list());assertEquals(4,SoftmodSettings.CARRIER_TOKENS.length);for(String s:SoftmodSettings.CARRIER_TOKENS)assertEquals(s,1,Collections.frequency(t,s));}
 @Test public void allFourTogetherAndOwnedOnlyRestore(){list("wifi,external");assertTrue(toggle(true));all();assertTrue(p.getBoolean(SoftmodSettings.K_CARRIER_HIDE,false));list(list()+",added_later");assertTrue(toggle(false));assertEquals("wifi,external,added_later",list());assertFalse(p.getBoolean(SoftmodSettings.K_CARRIER_HIDE,true));}
 @Test public void preexistingCarrierRemainsUnowned(){list("carrier,slimindicator_lock_carrier,vpn");assertTrue(toggle(true));all();assertTrue(toggle(false));assertEquals("carrier,slimindicator_lock_carrier,vpn",list());}
 @Test public void whitespaceEmptyDuplicateEntriesNormalizeWithoutLoss(){list(" , wifi, wifi ,, carrier,carrier, other ,slimindicator_home_carrier,, ");assertTrue(toggle(true));all();assertEquals(new LinkedHashSet<>(SoftmodSettings.tokens(list())).size(),SoftmodSettings.tokens(list()).size());assertTrue(toggle(false));assertEquals("wifi,carrier,other,slimindicator_home_carrier",list());}
 @Test public void repeatedOnOffDoesNotRecaptureOwnership(){list("wifi");assertTrue(toggle(true));String on=list();assertTrue(toggle(true));assertEquals(on,list());assertTrue(toggle(false));assertTrue(toggle(false));assertEquals("wifi",list());}
 @Test public void nullAndEmptyRemainDistinct(){for(String origin:new String[]{null,""}){p.edit().clear().commit();list(origin);assertTrue(toggle(true));all();assertTrue(toggle(false));assertEquals(origin,list());}}
 @Test public void freshExternalEntriesSurviveOff(){assertTrue(toggle(true));list("external,"+list()+",late,late");assertTrue(toggle(false));assertEquals("external,late",list());}
 @Test public void providerRefusalAndGatesDoNotAdoptPolicy(){list("wifi");f.refuse=true;assertFalse(toggle(true));assertFalse(p.getBoolean(SoftmodSettings.K_CARRIER_HIDE,false));f.refuse=false;int n=f.writes;assertFalse(SoftmodSettings.setCarrier(p,f,false,"samsung",true));assertFalse(SoftmodSettings.setCarrier(p,f,true,"google",true));assertEquals(n,f.writes);assertEquals("wifi",list());}
 @Test public void runtimeReappliesOnlyOwnedAndKeepsExternal(){list("carrier");assertTrue(toggle(true));list("external");SoftmodSettings.applySaved(app,f,true,28,"samsung");assertFalse(SoftmodSettings.tokens(list()).contains("carrier"));for(String s:SoftmodSettings.CARRIER_TOKENS)if(!s.equals("carrier"))assertTrue(SoftmodSettings.tokens(list()).contains(s));assertTrue(SoftmodSettings.tokens(list()).contains("external"));assertTrue(toggle(false));assertEquals("external",list());}
 @Test public void realSettingsProviderReadModifyWriteLifecycle(){SoftmodSettings.Store real=SoftmodSettings.real(app);assertTrue(real.put("secure",SoftmodSettings.ICON_LIST,"wifi,other"));assertTrue(SoftmodSettings.setCarrier(p,real,true,"samsung",true));for(String s:SoftmodSettings.CARRIER_TOKENS)assertTrue(SoftmodSettings.tokens(real.get("secure",SoftmodSettings.ICON_LIST)).contains(s));real.put("secure",SoftmodSettings.ICON_LIST,real.get("secure",SoftmodSettings.ICON_LIST)+",late");assertTrue(SoftmodSettings.setCarrier(p,real,true,"samsung",false));assertEquals("wifi,other,late",Settings.Secure.getString(app.getContentResolver(),SoftmodSettings.ICON_LIST));}
}
