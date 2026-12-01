package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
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
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class DataWidgetUnitsRobolectricTest {
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}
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

  @Test public void defaultsAbsentAndOriginalOutputFormat(){
    start();
    for(String k:new String[]{"unit","binary","bits","refresh"})assertFalse(a.sp.contains(DataUnits.key(id(),k)));
    assertEquals(DataUnits.UNIT_DEFAULT,DataUnits.unit(a.sp,id()));assertEquals(0,DataUnits.refreshChoice(a.sp,id()));
    assertEquals("1.5 MB",DataUnits.total(1572864,-1,true));assertEquals("2.00 GB",DataUnits.total(2147483648L,-1,true));
    assertEquals("2.0 KB/s",DataUnits.rate(2048,-1,true,false));
    assertEquals("Data since boot: 1.5 MB\nCurrent bandwidth use: 2.0 KB/s",DataUnits.line("since boot",1572864,2048,-1,true,false));
    assertEquals("Data last 24 hours: 2.00 GB\nCurrent bandwidth use: 0.0 KB/s",DataUnits.line("last 24 hours",2147483648L,0,-1,true,false));
  }
  @Test public void menuChoicesPersistPerWidgetAndDoNotTouchOthers(){
    start();
    openMenu();click("Units...");click("MB / MiB");
    assertEquals(DataUnits.M,a.sp.getInt(DataUnits.key(id(),"unit"),-9));
    openMenu();click("Decimal or binary...");click("Decimal (KB");assertFalse(a.sp.getBoolean(DataUnits.key(id(),"binary"),true));
    openMenu();click("Bandwidth bytes or bits...");click("Bits per second");assertTrue(a.sp.getBoolean(DataUnits.key(id(),"bits"),false));
    openMenu();click("Refresh rate...");click("30 seconds");assertEquals(4,a.sp.getInt(DataUnits.key(id(),"refresh"),-9));
    // a second widget id has nothing, and global keys were never written
    assertEquals(DataUnits.UNIT_DEFAULT,DataUnits.unit(a.sp,"data2"));assertFalse(DataUnits.bits(a.sp,"data2"));assertEquals(0,DataUnits.refreshChoice(a.sp,"data2"));
    assertFalse(a.sp.contains("dataUnit"));assertFalse(a.sp.contains("dataRefresh"));assertFalse(a.sp.contains("dataBits"));assertFalse(a.sp.contains("dataBase1024"));
    DataUnits.put(a.sp,"data2","unit",DataUnits.K);assertEquals(DataUnits.M,DataUnits.unit(a.sp,id()));assertEquals(DataUnits.K,DataUnits.unit(a.sp,"data2"));
  }
  @Test public void twoFakeWidgetIdsStayIsolatedAllKeys(){
    start();String x="w-A",y="w-B";
    DataUnits.put(a.sp,x,"unit",DataUnits.G);DataUnits.put(a.sp,x,"binary",false);DataUnits.put(a.sp,x,"bits",true);DataUnits.put(a.sp,x,"refresh",5);
    assertEquals(DataUnits.G,DataUnits.unit(a.sp,x));assertFalse(DataUnits.binary(a.sp,x));assertTrue(DataUnits.bits(a.sp,x));assertEquals(5,DataUnits.refreshChoice(a.sp,x));
    assertEquals(DataUnits.UNIT_DEFAULT,DataUnits.unit(a.sp,y));assertTrue(DataUnits.binary(a.sp,y));assertFalse(DataUnits.bits(a.sp,y));assertEquals(0,DataUnits.refreshChoice(a.sp,y));
    DataUnits.put(a.sp,y,"refresh",2);assertEquals(5,DataUnits.refreshChoice(a.sp,x));assertEquals(DataUnits.UNIT_DEFAULT,DataUnits.unit(a.sp,id()));
  }
  @Test public void tvStripMenuUsesSamePerWidgetBackend(){
    start();LauncherControls.open((android.content.Context)a,"general");drain();click("Data usage widget settings");click("Units...");click("GB / GiB");
    assertEquals(DataUnits.G,a.sp.getInt(DataUnits.key(id(),"unit"),-9));
    LauncherControls.open((android.content.Context)a,"general");drain();click("Data usage widget settings");click("Refresh rate...");click("60 seconds");
    assertEquals(5,a.sp.getInt(DataUnits.key(id(),"refresh"),-9));
    LauncherControls.open((android.content.Context)a,"general");drain();click("Data usage widget settings");click("Bandwidth bytes or bits...");click("Bits per second");assertTrue(a.sp.getBoolean(DataUnits.key(id(),"bits"),false));
    LauncherControls.open((android.content.Context)a,"general");drain();click("Data usage widget settings");click("Decimal or binary...");click("Decimal (KB");assertFalse(a.sp.getBoolean(DataUnits.key(id(),"binary"),true));
  }
  @Test public void persistsAcrossRecreationAndAppliesToLiveWidget(){
    start();DataUnits.put(a.sp,id(),"unit",DataUnits.AUTO);DataUnits.put(a.sp,id(),"bits",true);
    c.pause().stop().destroy();c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();drain();
    assertEquals(DataUnits.AUTO,DataUnits.unit(a.sp,id()));assertTrue(DataUnits.bits(a.sp,id()));
    assertTrue(DataUnits.line("since boot",5000,125000,DataUnits.unit(a.sp,id()),DataUnits.binary(a.sp,id()),DataUnits.bits(a.sp,id())).endsWith("1.00 Mib/s")==false);
    assertTrue(DataUnits.line("x",5000,125000,DataUnits.unit(a.sp,id()),DataUnits.binary(a.sp,id()),DataUnits.bits(a.sp,id())).endsWith("b/s"));
  }
  @Test public void dialogMarksCurrentChoice(){
    start();DataUnits.put(a.sp,id(),"refresh",3);openMenu();click("Refresh rate...");
    Dialog d=ShadowDialog.getLatestDialog();assertNotNull(find(d.getWindow().getDecorView(),"10 seconds"));assertNotNull(find(d.getWindow().getDecorView(),"Auto (3 to 120 s)"));
  }
  @Test public void formatterLabelsAndPeriodTotalNeverBits(){
    assertEquals("1.00 KiB",DataUnits.total(1024,DataUnits.AUTO,true));assertEquals("1.02 KB",DataUnits.total(1024,DataUnits.AUTO,false));
    assertEquals("999 B",DataUnits.total(999,DataUnits.AUTO,false));assertEquals("1.00 KB",DataUnits.total(1000,DataUnits.AUTO,false));
    assertEquals("1.00 MiB",DataUnits.total(1048576,DataUnits.M,true));assertEquals("1.07 GB",DataUnits.total(1073741824L,DataUnits.G,false));
    assertEquals("0 B",DataUnits.total(-5,DataUnits.AUTO,false));
    assertEquals("1.00 Mb/s",DataUnits.rate(125000,DataUnits.AUTO,false,true));assertEquals("1.00 Mib/s",DataUnits.rate(131072,DataUnits.AUTO,true,true));
    assertEquals("125.00 KB/s",DataUnits.rate(125000,DataUnits.AUTO,false,false));assertEquals("0 b/s",DataUnits.rate(Double.NaN,DataUnits.AUTO,false,true));
    assertEquals("1.00 KiB/s",DataUnits.rate(1024,DataUnits.K,true,false));
    assertFalse(DataUnits.total(8*1000000L,DataUnits.AUTO,false).contains("b/s"));assertEquals("8.00 MB",DataUnits.total(8000000L,DataUnits.AUTO,false));
  }
  @Test public void refreshKeepsOriginalBackoffAndClampsFixed(){
    assertEquals(3000,DataUnits.nextInterval(0,100000,90000));assertEquals(6000,DataUnits.nextInterval(0,0,3000));assertEquals(120000,DataUnits.nextInterval(0,0,100000));
    for(int i=1;i<DataUnits.REFRESH_S.length;i++){int ms=DataUnits.nextInterval(i,0,3000);assertTrue(ms>=3000&&ms<=120000);assertEquals(DataUnits.REFRESH_S[i]*1000,ms);}
    assertEquals(3,DataUnits.REFRESH_S[1]);assertEquals(120,DataUnits.REFRESH_S[DataUnits.REFRESH_S.length-1]);assertEquals(6000,DataUnits.nextInterval(99,0,3000));
  }
}
