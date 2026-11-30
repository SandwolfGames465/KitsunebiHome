package com.android.cts.kitsunebihome;

import android.content.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28},manifest=Config.NONE)
public class IconLayoutRobolectricTest {
  SharedPreferences p;
  final List<String> catalog=Arrays.asList("a.app","b.app","c.app","d.app");
  @Before public void before(){p=RuntimeEnvironment.getApplication().getSharedPreferences("physics-layout",0);p.edit().clear().commit();}
  IconLayout.State state(){return IconLayout.read(p,catalog);}
  String id(IconLayout.State s,String row,int at){return s.row(row).get(at).id;}
  @Test public void legacyPinsAndUnavailablePackagesSurvive(){
    p.edit().putString("homeApps","gone.app,a.app,a.app").putString("dock","a.app,,,,,,,,,,,,,,,gone.app").commit();
    IconLayout.State s=state();assertNotEquals(id(s,"home",1),id(s,"home",2));
    assertTrue(IconLayout.commit(p,IconLayout.signature(p),s));
    assertEquals("gone.app,a.app,a.app",p.getString("homeApps",""));assertEquals("gone.app",state().row("dock").get(15).key);
  }
  @Test public void migratesPreviouslyInvisiblePinnedFoldersWithoutDroppingOtherPins(){
    p.edit().putString("homeApps","a.app").putStringSet("folders",new HashSet<String>(Arrays.asList("TV, room"))).putStringSet("pinnedFolders",new HashSet<String>(Arrays.asList("TV, room"))).putString("f_TV, room","b.app,c.app").commit();
    IconLayout.State s=state();assertEquals(2,s.row("home").size());assertEquals("a.app",s.row("home").get(0).key);
    assertEquals("TV, room",IconLayout.name(s.row("home").get(1).key));
    IconLayout.commit(p,IconLayout.signature(p),s);assertEquals(2,state().row("home").size());assertEquals("b.app,c.app",p.getString("f_TV, room",""));
  }
  @Test public void staleSnapshotCannotOverwriteHideOrMenuEdits(){
    IconLayout.State s=state();String expected=IconLayout.signature(p);p.edit().putString("homeApps","d.app").commit();
    assertFalse(IconLayout.commit(p,expected,s));assertEquals("d.app",p.getString("homeApps",""));
  }
  @Test public void privateDraftIsRollbackWithoutPreferenceWrites(){
    p.edit().putString("homeApps","a.app,b.app,c.app").commit();IconLayout.State original=state(),draft=original.copy();
    assertTrue(IconLayout.move(draft,"home",id(draft,"home",0),"home",3,10));
    assertEquals("b.app,c.app,a.app",IconLayout.join(draft.row("home")));
    assertEquals("a.app,b.app,c.app",IconLayout.join(original.row("home")));assertEquals("a.app,b.app,c.app",p.getString("homeApps",""));
  }
  @Test public void customModeIsExplicitAndUnavailableOrderIsRetained(){
    p.edit().putString("iconAppsOrder","gone.app,c.app,a.app").commit();IconLayout.State alpha=state();
    assertFalse(alpha.custom);assertEquals("a.app",alpha.row("apps").get(0).key);assertFalse(IconLayout.move(alpha,"apps",id(alpha,"apps",0),"apps",3,10));
    p.edit().putBoolean("iconCustomApps",true).commit();IconLayout.State custom=state();
    assertEquals("gone.app,c.app,a.app,b.app,d.app",IconLayout.join(custom.row("apps")));
  }
  @Test public void catalogCopiesToHomeButHomePlacementMovesToDock(){
    IconLayout.State s=state();String source=id(s,"apps",0);
    assertTrue(IconLayout.move(s,"apps",source,"home",0,10));assertNotNull(s.find(source));
    String pin=id(s,"home",0);assertNotEquals(source,pin);
    assertTrue(IconLayout.move(s,"home",pin,"dock",8,10));assertTrue(s.row("home").isEmpty());assertEquals("a.app",s.row("dock").get(8).key);
  }
  @Test public void twoDockRowsSwapWithoutEvictionAndInactiveSlotsStayUntouched(){
    p.edit().putString("dock","a.app,,,,,,,,b.app,,,,,,,gone.app").commit();IconLayout.State s=state();
    assertTrue(IconLayout.move(s,"dock",id(s,"dock",0),"dock",8,10));assertEquals("b.app",s.row("dock").get(0).key);assertEquals("a.app",s.row("dock").get(8).key);assertEquals("gone.app",s.row("dock").get(15).key);
    assertFalse(IconLayout.move(s,"dock",id(s,"dock",0),"dock",15,10));
  }
  @Test public void copyIntoOccupiedDockNeverDropsItsExistingItem(){
    p.edit().putString("dock","b.app").commit();IconLayout.State s=state();assertFalse(IconLayout.move(s,"apps",id(s,"apps",0),"dock",0,10));assertEquals("b.app",s.row("dock").get(0).key);
  }
  @Test public void homeGroupingDoesNotHideInstalledCatalogEntries(){
    p.edit().putString("homeApps","a.app,b.app").commit();IconLayout.State s=state();assertTrue(IconLayout.group(s,"home",id(s,"home",0),"home",id(s,"home",1)));
    assertEquals(1,s.row("home").size());String folder=s.row("home").get(0).key;assertTrue(IconLayout.folder(folder));assertTrue(s.local.contains(IconLayout.name(folder)));assertEquals("b.app,a.app",IconLayout.join(s.row(folder)));
    IconLayout.commit(p,IconLayout.signature(p),s);assertTrue(IconLayout.join(state().row("apps")).contains("a.app"));assertTrue(IconLayout.join(state().row("apps")).contains("b.app"));
  }
  @Test public void customCatalogGroupingCreatesGlobalFolderAndSurvivesReload(){
    p.edit().putBoolean("iconCustomApps",true).commit();IconLayout.State s=state();assertTrue(IconLayout.group(s,"apps",id(s,"apps",0),"apps",id(s,"apps",1)));
    assertFalse(s.local.contains("Folder"));IconLayout.commit(p,IconLayout.signature(p),s);IconLayout.State loaded=state();assertEquals("b.app,a.app",IconLayout.join(loaded.row(IconLayout.folderKey("Folder"))));
  }
  @Test public void catalogCanAddToHomeOnlyFolderWithoutLosingItsCatalogEntry(){
    p.edit().putString("homeApps","a.app,b.app").commit();IconLayout.State s=state();IconLayout.group(s,"home",id(s,"home",0),"home",id(s,"home",1));
    String folder=id(s,"home",0),pkg=id(s,"apps",2);assertTrue(IconLayout.group(s,"apps",pkg,"home",folder));assertNotNull(s.find(pkg));assertEquals(3,s.row(s.row("home").get(0).key).size());
  }
  @Test public void folderNestingAndDuplicateMembersAreRejected(){
    p.edit().putString("homeApps","a.app,b.app").commit();IconLayout.State s=state();IconLayout.group(s,"home",id(s,"home",0),"home",id(s,"home",1));String folder=s.row("home").get(0).key;
    assertFalse(IconLayout.move(s,"home",id(s,"home",0),folder,0,10));assertFalse(IconLayout.group(s,"apps",id(s,"apps",0),"home",id(s,"home",0)));
  }
  @Test public void returningPinToCustomCatalogSelectsExistingPackageInsteadOfDuplicating(){
    p.edit().putBoolean("iconCustomApps",true).putString("homeApps","a.app").commit();IconLayout.State s=state();assertTrue(IconLayout.move(s,"home",id(s,"home",0),"apps",3,10));
    assertTrue(s.row("home").isEmpty());int count=0;for(IconLayout.Item i:s.row("apps"))if(i.key.equals("a.app"))count++;assertEquals(1,count);
  }
  @Test public void encodedFolderTokenRoundTripsUnicodeAndCsvPunctuation(){String name="\u72d0, TV / 100%";String key=IconLayout.folderKey(name);assertFalse(key.contains(","));assertEquals(name,IconLayout.name(key));}
  @Test public void allKeysPublishInOnePreferenceTransaction(){
    p.edit().putString("homeApps","a.app").commit();IconLayout.State s=state();String sig=IconLayout.signature(p);IconLayout.move(s,"home",id(s,"home",0),"dock",7,10);assertTrue(IconLayout.commit(p,sig,s));assertEquals("",p.getString("homeApps","bad"));assertEquals("a.app",state().row("dock").get(7).key);
  }
}
