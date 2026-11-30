package com.android.cts.kitsunebihome;

import android.appwidget.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Rect;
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

/** Actual 1280x720 phone window, oversized DATA+clock header, populated dock labels. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,31,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",
    qualifiers="w640dp-h360dp-land-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class Home720BoundsTest {
  public static class Clock extends AppWidgetProvider {}
  MainActivity a; ActivityController<MainActivity> ctl;
  final int wid=7210;
  void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void layout(){
    a.root.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));
    a.root.layout(0,0,1280,720);
  }
  void settle(){layout();idle();layout();}
  int top(View v){int[] xy=new int[2];v.getLocationOnScreen(xy);return xy[1];}
  Rect bounds(View v){int[] xy=new int[2];v.getLocationOnScreen(xy);return new Rect(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight());}
  void boot(boolean insets) throws Exception {
    Context app=RuntimeEnvironment.getApplication();
    StringBuilder apps=new StringBuilder(),dock=new StringBuilder();
    for(int i=0;i<96;i++){
      String pk="home.bounds.app"+i;
      PackageInfo p=new PackageInfo();p.packageName=pk;p.applicationInfo=new ApplicationInfo();
      p.applicationInfo.packageName=pk;p.applicationInfo.nonLocalizedLabel="App "+i;
      Shadows.shadowOf(app.getPackageManager()).installPackage(p);
      if(i>0)apps.append(',');apps.append(pk);
      if(i<10){if(i>0)dock.append(',');dock.append(pk);}
    }
    AppWidgetProviderInfo info=new AppWidgetProviderInfo();
    info.provider=new ComponentName(app,Clock.class);info.minWidth=100;info.minHeight=100;
    info.initialLayout=android.R.layout.simple_list_item_1;
    org.robolectric.shadows.ShadowAppWidgetManager wm=Shadows.shadowOf(AppWidgetManager.getInstance(app));
    wm.addInstalledProvider(info);wm.addBoundWidget(wid,info);
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
        .putString("homeApps",apps.toString()).putString("dock",dock.toString()).putInt("dockCols",5)
        .putBoolean("dataHidden",false).putBoolean("aeroDock",false)
        .putString("homew",""+wid).putInt("wh_"+wid,600)
        .putString("tabs","home,apps").putBoolean("tabsCustomized",true).commit();
    UpdaterStore store=new UpdaterStore(app);store.setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    ctl=Robolectric.buildActivity(MainActivity.class).setup().visible();a=ctl.get();
    a.widgetsOk=true;a.select("home");
    if(insets)a.root.dispatchApplyWindowInsets(new WindowInsets(new Rect(0,24,0,48)));
    settle();
    AppWidgetHostView host=findHost(a.page.view);assertNotNull("clock host",host);
    RemoteViews clock=new RemoteViews("android",android.R.layout.simple_list_item_1);
    clock.setTextViewText(android.R.id.text1,"12:34");host.updateAppWidget(clock);settle();
    assertNotNull(a.dataTv);assertTrue(a.dataTv.getHeight()>0);
    assertTrue("oversized clock really measured",host.getHeight()>=a.dp(600));
  }
  AppWidgetHostView findHost(View v){
    if(v instanceof AppWidgetHostView)return (AppWidgetHostView)v;
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){AppWidgetHostView h=findHost(g.getChildAt(i));if(h!=null)return h;}}
    return null;
  }
  void dockInside(){
    View dock=(View)a.dockRow1.getParent();
    assertTrue("dock and scroller have independent relative constraints",a.page.view instanceof RelativeLayout);
    RelativeLayout.LayoutParams dockLp=(RelativeLayout.LayoutParams)dock.getLayoutParams();
    RelativeLayout.LayoutParams scrollLp=(RelativeLayout.LayoutParams)a.favGrid.rv.getLayoutParams();
    assertEquals(RelativeLayout.TRUE,dockLp.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM]);
    assertEquals(dock.getId(),scrollLp.getRules()[RelativeLayout.ABOVE]);
    Rect d=bounds(dock),page=bounds(a.page.view);
    assertEquals("bottom anchored independently of header",page.bottom,d.bottom);
    assertTrue(d.top>=page.top);assertTrue(d.bottom<=720-a.root.getPaddingBottom());
    assertEquals("scroller ends at dock",d.top,bounds(a.favGrid.rv).bottom);
    assertTrue("nonzero bounded viewport",a.favGrid.rv.getHeight()>0);
    for(int i=0;i<a.dockRow1.getChildCount();i++){
      ViewGroup cell=(ViewGroup)a.dockRow1.getChildAt(i);
      TextView label=(TextView)cell.getChildAt(cell.getChildCount()-1);
      assertTrue("populated dock label",label.getText().length()>0);
      Rect l=bounds(label),visible=new Rect();
      assertTrue("label visible dock="+d+" cell="+bounds(cell)+" label="+l+" row="+bounds(a.dockRow1)+" root="+bounds(a.root)+" decor="+bounds(a.getWindow().getDecorView()),label.getGlobalVisibleRect(visible));
      assertEquals("entire dock label visible",l,visible);
      assertTrue("label inside measured dock",d.contains(l));
    }
  }
  void check(boolean insets) throws Exception {
    boot(insets);dockInside();
    Rect dock=bounds((View)a.dockRow1.getParent()),search=bounds(a.root.getChildAt(0)),ribbon=bounds(a.tabScroll);
    View clock=findHost(a.page.view);int clockY=top(clock),dataY=top(a.dataTv);
    a.favGrid.rv.scrollBy(0,a.dp(30));settle();
    assertTrue(top(clock)<clockY);assertEquals(top(clock)-clockY,top(a.dataTv)-dataY);
    assertEquals(dock,bounds((View)a.dockRow1.getParent()));dockInside();
    a.favGrid.rv.scrollBy(0,a.dp(2000));settle();
    assertTrue("apps reachable after scrolling widgets away",a.favGrid.lm.findFirstVisibleItemPosition()>=a.favGrid.headerCount());
    assertTrue(a.favGrid.rv.getChildCount()>0);
    assertEquals(dock,bounds((View)a.dockRow1.getParent()));dockInside();
    assertEquals(search,bounds(a.root.getChildAt(0)));assertEquals(ribbon,bounds(a.tabScroll));
    a.favGrid.lm.scrollToPositionWithOffset(0,0);settle();
    View shell=(View)clock.getParent();ViewGroup.LayoutParams lp=shell.getLayoutParams();lp.height=a.dp(900);shell.setLayoutParams(lp);settle();
    assertEquals("widget content growth cannot push dock",dock,bounds((View)a.dockRow1.getParent()));dockInside();
    a.setDock(true);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));settle();
    View box=(View)a.dockRow1.getParent();assertEquals(dock.bottom,bounds(box).bottom);
    assertTrue("second row fully inside window",bounds(a.dockRow2).bottom<=720-a.root.getPaddingBottom());
    a.setDock(false);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));settle();
    assertEquals(dock,bounds(box));dockInside();
  }
  @Test public void oversizedWidgetsCannotMoveDockAt720p() throws Exception {check(false);}
  @Test public void actualWindowInsetsRemainReservedAt720p() throws Exception {check(true);assertEquals(48,a.root.getPaddingBottom());}
  @After public void close(){if(ctl!=null)ctl.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
}
