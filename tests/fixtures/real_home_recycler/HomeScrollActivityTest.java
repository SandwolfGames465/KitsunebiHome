package com.android.cts.kitsunebihome;

import android.appwidget.AppWidgetHostView;
import android.content.pm.*;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real Activity, RecyclerView and widget host. No replacement layout or adapter. */
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",
    qualifiers="w960dp-h540dp-land-xhdpi",shadows=StorageManagerShadow.class)
public class HomeScrollActivityTest extends WidgetHostIntegrationTest {
  int widgetId;
  void home(int apps, boolean widget, boolean data, boolean hideDock) {
    widgetId = widget ? bind(8901) : -1;
    start("home,apps", widget ? m("homew",""+widgetId) : m());
    StringBuilder saved = new StringBuilder();
    for (int i=0;i<apps;i++) {
      String pk="home.scroll.pkg"+i;
      PackageInfo p=new PackageInfo();p.packageName=pk;p.applicationInfo=new ApplicationInfo();
      p.applicationInfo.packageName=pk;p.applicationInfo.nonLocalizedLabel=pk;
      Shadows.shadowOf(a.getPackageManager()).installPackage(p);
      if(i>0)saved.append(',');saved.append(pk);
    }
    a.sp.edit().putString("homeApps",saved.toString()).putBoolean("dataHidden",!data)
        .putBoolean("hideDock",hideDock).putBoolean(WidgetButtons.key("home"),true).commit();
    a.widgetsOk=widget;a.select("home");layout();idle();layout();
  }
  HomeFavoritesGrid grid(){return a.favGrid;}
  View app(int icon){return grid().lm.findViewByPosition(grid().adapterPosition(icon));}
  boolean visible(View v){return v.isAttachedToWindow()&&v.getGlobalVisibleRect(new Rect());}
  int top(View v){int[] p=new int[2];v.getLocationOnScreen(p);return p[1];}
  int left(View v){int[] p=new int[2];v.getLocationOnScreen(p);return p[0];}
  boolean descendant(View parent,View v){
    for(View p=v;p!=null;p=p.getParent() instanceof View?(View)p.getParent():null)if(p==parent)return true;
    return false;
  }
  int hostCount(View v){
    int n=v instanceof AppWidgetHostView?1:0;
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)n+=hostCount(g.getChildAt(i));}
    return n;
  }
  void scroll(int dy){grid().rv.scrollBy(0,dy);layout();idle();layout();}
  void beginning(){grid().lm.scrollToPositionWithOffset(0,0);layout();idle();layout();}
  void dispatch(int action,float x,float y,long t){
    MotionEvent e=MotionEvent.obtain(0,t,action,x,y,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
    a.pager.dispatchTouchEvent(e);e.recycle();
  }
  void gesture(float x,float y,float dx,float dy){
    dispatch(MotionEvent.ACTION_DOWN,x,y,10);
    for(int i=1;i<=10;i++)dispatch(MotionEvent.ACTION_MOVE,x+dx*i/10,y+dy*i/10,10+i*20);
    dispatch(MotionEvent.ACTION_UP,x+dx,y+dy,240);
  }
  @Test public void actualDataClockAndFirstRowHaveNoOverlapAndScrollOffTogether(){
    home(120,true,true,false);
    assertNotNull("real data widget exists",a.dataTv);
    AppWidgetHostView clock=findHost(a.page.view);assertNotNull(clock);
    RemoteViews remoteClock=new RemoteViews("android",android.R.layout.simple_list_item_1);
    remoteClock.setTextViewText(android.R.id.text1,"12:34");
    clock.updateAppWidget(remoteClock);idle();layout();
    assertNotNull("clock RemoteViews really rendered",findText(clock,"12:34"));
    View first=app(0);assertNotNull(first);
    MainActivity.LPFrame clockShell=shellOf(clock);
    assertTrue("DATA above clock",top(a.dataTv)+a.dataTv.getHeight()<=top(clockShell));
    assertTrue("first icon row starts below complete clock",top(clockShell)+clockShell.getHeight()<=top(first));
    Rect visible=new Rect();assertTrue(first.getGlobalVisibleRect(visible));
    assertEquals("first row is not half-clipped under clock",first.getHeight(),visible.height());
    int dt=top(a.dataTv),ct=top(clockShell),it=top(first);
    scroll(a.dp(20));
    assertTrue(top(a.dataTv)<dt);
    assertEquals(top(a.dataTv)-dt,top(clockShell)-ct);
    assertEquals(top(clockShell)-ct,top(first)-it);
    scroll(6000);
    assertFalse("DATA leaves top",visible(a.dataTv));
    assertFalse("clock leaves top",visible(clock));
    assertTrue(grid().lm.findFirstVisibleItemPosition()>0);
    assertTrue(grid().rv.getChildCount()>0);
  }
  @Test public void actualHierarchyHasOneVerticalRecyclerWithTopHeaderAndOutsideDock(){
    home(80,true,true,false);
    assertNotNull(grid().header);
    AppWidgetHostView hv=findHost(a.page.view);assertNotNull(hv);
    assertTrue(descendant(grid().rv,hv));
    for(View v=hv;v!=grid().rv;v=(View)v.getParent())assertFalse("no nested outer vertical widget scroller",v instanceof ScrollView);
    assertFalse(descendant(grid().rv,a.dockRow1));assertFalse(descendant(grid().rv,a.dockRow2));
    assertEquals(1,grid().headerCount());assertEquals(81,grid().rv.getAdapter().getItemCount());
    assertEquals(grid().cols,grid().lm.getSpanSizeLookup().getSpanSize(0));
    assertEquals(1,grid().lm.getSpanSizeLookup().getSpanSize(1));
    assertTrue(top(hv)<top(app(0)));assertEquals(1,hostCount(a.page.view));
  }
  @Test public void realOffsetMovesWidgetsAndIconsTogetherWithChromeFixed(){
    home(120,true,true,false);
    View hv=findHost(a.page.view),first=app(0);assertNotNull(first);
    int wh=top(hv),ai=top(first),search=top(a.root.getChildAt(0)),ribbon=top(a.tabScroll),dock=top(a.dockRow1);
    scroll(a.dp(36));
    assertTrue(top(hv)<wh);assertEquals("same physical vertical offset",top(hv)-wh,top(first)-ai);
    assertEquals(search,top(a.root.getChildAt(0)));assertEquals(ribbon,top(a.tabScroll));assertEquals(dock,top(a.dockRow1));
    scroll(4000);
    assertFalse("widget is completely outside viewport",visible(hv));
    assertTrue("apps remain visible",grid().lm.findFirstVisibleItemPosition()>=grid().headerCount());
    assertTrue("only visible apps are inflated",grid().rv.getChildCount()<120);
    assertEquals(search,top(a.root.getChildAt(0)));assertEquals(ribbon,top(a.tabScroll));assertEquals(dock,top(a.dockRow1));
  }
  @Test public void verticalTouchOnWidgetBlankSpaceScrollsSamePage(){
    home(100,true,true,false);
    int y=top(grid().header)-top(a.pager)+grid().header.getHeight()-a.dp(8);
    int before=grid().rv.computeVerticalScrollOffset();
    gesture(a.dp(10),y,0,-a.dp(90));layout();idle();layout();
    assertTrue(grid().rv.computeVerticalScrollOffset()>before);
    assertNull(a.pager.incoming());assertEquals("home",a.cur);
  }
  @Test public void singleHostIdentitySurvivesOffscreenRecycling(){
    home(150,true,true,false);
    AppWidgetHostView hv=findHost(a.page.view);View header=grid().header;
    long stable=grid().rv.getAdapter().getItemId(0);
    scroll(6000);beginning();
    assertSame(header,grid().header);assertSame(hv,findHost(a.page.view));
    assertEquals(stable,grid().rv.getAdapter().getItemId(0));assertEquals(1,hostCount(a.page.view));
    assertEquals(Collections.singleton(widgetId),a.page.widgetIds);
  }
  @Test public void noWidgetsMeansNoHeaderAndNoPhantomAppPosition(){
    home(100,false,false,false);
    assertNull(grid().header);assertEquals(0,grid().headerCount());
    assertEquals(100,grid().rv.getAdapter().getItemCount());assertEquals(0,grid().adapterPosition(0));
    assertNotNull(app(0));scroll(2500);assertTrue(grid().lm.findFirstVisibleItemPosition()>0);
  }
  @Test public void widgetOnlyAndTotallyEmptyHomeHaveNoFakeIconBindings(){
    home(0,true,false,false);assertEquals(1,grid().rv.getAdapter().getItemCount());
    assertNull(grid().rv.getChildAt(0).getTag());assertTrue(grid().physics.visible.isEmpty());
    assertFalse(grid().enterFromBelow(30,a.dockRow1.getChildAt(0)));
    a.sp.edit().putString("homew","").commit();a.widgetsOk=false;a.select("home");layout();idle();layout();
    assertEquals(0,grid().rv.getAdapter().getItemCount());
  }
  @Test public void widgetShellRemainsOneStopWithOkEnterAndBExit(){
    home(50,true,false,false);AppWidgetHostView hv=findHost(a.page.view);
    MainActivity.LPFrame f=shellOf(hv);fill(hv);assertShell(f);
    ArrayList<View> stops=grid().header.getFocusables(View.FOCUS_FORWARD);
    assertTrue(stops.contains(f));assertFalse(stops.contains(btn));assertFalse(stops.contains(edit));
    f.requestFocus();assertTrue(f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));
    f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP));assertTrue(f.entered);assertTrue(btn.hasFocus());
    assertTrue(f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BUTTON_B,KeyEvent.ACTION_DOWN)));
    f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BUTTON_B,KeyEvent.ACTION_UP));assertFalse(f.entered);assertTrue(f.isFocused());
  }
  @Test public void widgetTapAndInnerScrollOwnTheirTouchWithoutMovingOuterPage(){
    home(100,true,false,false);AppWidgetHostView hv=findHost(a.page.view);
    MainActivity.LPFrame shell=shellOf(hv);
    final int[] taps={0},moves={0};
    View inner=new View(a){
      @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN)getParent().requestDisallowInterceptTouchEvent(true);
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE)moves[0]++;
        if(e.getActionMasked()==MotionEvent.ACTION_UP)taps[0]++;
        return true;
      }
    };
    hv.removeAllViews();hv.addView(inner,new FrameLayout.LayoutParams(-1,-1));layout();
    int before=grid().rv.computeVerticalScrollOffset();
    float x=left(inner)-left(a.pager)+inner.getWidth()/2f,y=top(inner)-top(a.pager)+inner.getHeight()/2f;
    gesture(x,y,0,0);assertEquals(1,taps[0]);
    gesture(x,y,0,-a.dp(60));assertTrue(moves[0]>0);
    assertEquals(before,grid().rv.computeVerticalScrollOffset());assertNull(a.pager.incoming());
    assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS,shell.getDescendantFocusability());
  }
  @Test public void dockEntryTargetsAppNotHeaderAndUpReturnsToWidget(){
    home(110,true,false,false);View dock=a.dockRow1.getChildAt(0);dock.requestFocus();
    assertTrue(grid().enterFromBelow(left(dock)+dock.getWidth()/2f,dock));layout();idle();layout();
    assertTrue(grid().rv.hasFocus());View focused=a.root.findFocus();
    View item=grid().rv.findContainingItemView(focused);assertNotNull(item);
    assertTrue(grid().lm.getPosition(item)>=grid().headerCount());
    grid().lm.scrollToPositionWithOffset(grid().adapterPosition(0),0);layout();idle();layout();
    assertTrue(IconGrid.focusCell(app(0)));
    View result=grid().lm.onInterceptFocusSearch(a.root.findFocus(),View.FOCUS_UP);
    assertNotNull(result);layout();idle();layout();
    assertTrue("up from first app reaches widget header",grid().header.hasFocus());
  }
  @Test public void appFocusRightAndDownStillUseIconColumnCount(){
    home(110,true,false,false);assertTrue(IconGrid.focusCell(app(0)));
    View result=grid().lm.onInterceptFocusSearch(a.root.findFocus(),View.FOCUS_RIGHT);
    assertSame(IconGrid.focusTarget(app(1)),result);result.requestFocus();
    result=grid().lm.onInterceptFocusSearch(a.root.findFocus(),View.FOCUS_DOWN);
    View expected=app(1+grid().cols);
    if(expected!=null)assertSame(IconGrid.focusTarget(expected),result);
    else{layout();idle();layout();View focused=grid().rv.findContainingItemView(a.root.findFocus());assertNotNull(focused);assertEquals(grid().adapterPosition(1+grid().cols),grid().lm.getPosition(focused));}
  }
  @Test public void headerDoesNotChangeAppIdentityBindingsOrSpringInstances(){
    home(80,true,false,false);IconGrid surface=grid().physics;
    IconSprings springs=surface.springs;List<String> ids=new ArrayList<String>();
    for(IconLayout.Item item:surface.visible)ids.add(item.id);
    View first=app(0);IconSurface.Binding binding=(IconSurface.Binding)first.getTag();
    assertEquals(0,binding.index);assertEquals(ids.get(0),binding.item.id);
    long stable=surface.adapter.getItemId(surface.adapterPosition(0));
    scroll(5000);beginning();
    assertSame(surface,grid().physics);assertSame(springs,surface.springs);
    assertEquals(stable,surface.adapter.getItemId(surface.adapterPosition(0)));
    for(int i=0;i<ids.size();i++)assertEquals(ids.get(i),surface.visible.get(i).id);
    assertNull(grid().lm.findViewByPosition(0).getTag());
  }
  @Test public void realRemoteMoveChangesOnlyAppOrderNotHeaderOrWidgetPrefs(){
    home(80,true,false,false);View header=grid().header;
    String homew=a.sp.getString("homew","");int columns=grid().cols;
    IconSurface.Binding b=(IconSurface.Binding)app(0).getTag();
    String first=b.item.id,second=grid().physics.visible.get(1).id;
    assertTrue(a.icons().begin(b,app(0),true));
    assertTrue(a.icons().key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT)));
    assertTrue(a.icons().key(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT)));
    assertEquals(second,a.icons().draft.row(IconLayout.HOME).get(0).id);
    assertEquals(first,a.icons().draft.row(IconLayout.HOME).get(1).id);
    assertSame(header,grid().header);assertEquals(homew,a.sp.getString("homew",""));
    a.icons().cancel();assertEquals(first,grid().physics.visible.get(0).id);assertEquals(columns,grid().cols);
  }
  @Test public void dragHoverOverHeaderNeverCountsItAsAnAppOrReorders(){
    home(100,true,false,false);
    IconSurface.Binding b=(IconSurface.Binding)app(0).getTag();
    assertTrue(a.icons().begin(b,app(0),true));
    List<String> before=new ArrayList<String>();
    for(IconLayout.Item i:a.icons().draft.row(IconLayout.HOME))before.add(i.id);
    a.icons().remote=false;a.icons().x=left(grid().header)+grid().header.getWidth()/2f;
    a.icons().y=top(grid().header)+grid().header.getHeight()/2f;a.icons().hover();
    for(int i=0;i<before.size();i++)assertEquals(before.get(i),a.icons().draft.row(IconLayout.HOME).get(i).id);
    assertNull(a.icons().groupId);assertNull(a.icons().hoverId);a.icons().cancel();
  }
  @Test public void remoteOffscreenMoveUsesOffsetAdapterPosition(){
    home(140,true,false,false);
    IconSurface.Binding b=(IconSurface.Binding)app(0).getTag();
    assertTrue(a.icons().begin(b,app(0),true));String id=a.icons().itemId;
    a.icons().moveTo(grid().physics,90);layout();
    a.icons().remotePosition(grid().physics);
    // Two pre-draw passes cover reveal request and positioning on the newly attached app.
    grid().rv.getViewTreeObserver().dispatchOnPreDraw();layout();idle();layout();
    grid().rv.getViewTreeObserver().dispatchOnPreDraw();layout();
    View moved=grid().physics.view(id);assertNotNull("moved app revealed, not preceding header-shifted cell",moved);
    assertEquals(grid().physics.adapterPosition(89),grid().lm.getPosition(moved));
    a.icons().cancel();
  }
  @Test public void dockBothRowsRemainOutsideScrollAndHideStillFreesHeight(){
    home(100,true,true,false);
    View first=a.dockRow1,second=a.dockRow2;int y=top(first),height=grid().rv.getHeight();
    scroll(2000);assertSame(first,a.dockRow1);assertSame(second,a.dockRow2);assertEquals(y,top(first));
    a.setDock(true);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));layout();
    assertTrue(a.dockOpen);assertEquals(View.VISIBLE,second.getVisibility());
    assertFalse(descendant(grid().rv,second));
    a.setDock(false);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));layout();
    assertEquals(View.GONE,second.getVisibility());assertEquals(y,top(first));
    a.sp.edit().putBoolean("hideDock",true).commit();a.select("home");layout();idle();layout();
    assertNull(a.dockRow1);assertNull(a.dockRow2);assertTrue(grid().rv.getHeight()>height);
  }
  @Test public void headerHorizontalGestureStillPagesAndLeavesOneHost(){
    home(100,true,true,false);
    float y=top(grid().header)-top(a.pager)+a.dp(10);
    gesture(a.pager.getWidth()-a.dp(20),y,-a.pager.getWidth()+a.dp(40),0);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300));layout();
    assertEquals("apps",a.cur);assertEquals(1,a.pager.getChildCount());assertFalse(a.pager.busy());
    a.select("home");layout();idle();layout();
    assertEquals(1,hostCount(a.page.view));assertTrue(descendant(grid().rv,findHost(a.page.view)));
  }
  @Test public void tallerWidgetStillLeavesAppsReachableWithoutClippingFirstRow(){
    home(140,true,true,false);
    a.sp.edit().putInt("wh_"+widgetId,600).commit();a.select("home");layout();idle();layout();
    AppWidgetHostView hv=findHost(a.page.view);
    assertEquals(a.dp(600),shellOf(hv).getHeight());
    scroll(a.dp(750));assertFalse(visible(hv));
    int first=grid().lm.findFirstVisibleItemPosition();assertTrue(first>=grid().headerCount());
    assertTrue(grid().rv.getChildCount()>0);assertNotNull(a.dockRow1);
    beginning();assertSame(hv,findHost(a.page.view));assertEquals(a.dp(600),shellOf(hv).getHeight());
  }
  @Test public void rotationRebuildKeepsWidgetIdsAppsAndFixedChrome(){
    home(100,true,true,false);
    String ids=a.sp.getString("homew",""),apps=a.sp.getString("homeApps","");
    scroll(2000);PageRecord old=a.page;
    a.getResources().getConfiguration().orientation=android.content.res.Configuration.ORIENTATION_PORTRAIT;
    a.build();layout();idle();layout();
    assertTrue(old.destroyed);assertEquals(ids,a.sp.getString("homew",""));assertEquals(apps,a.sp.getString("homeApps",""));
    assertEquals(100,grid().physics.visible.size());assertEquals(1,hostCount(a.page.view));
    assertFalse(descendant(grid().rv,a.tabScroll));assertFalse(descendant(grid().rv,a.dockRow1));
    assertEquals(a.homeAppsCols(),grid().cols);
  }
}
