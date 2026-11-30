package com.android.cts.kitsunebihome;
import android.os.*;import android.view.*;import android.widget.*;import java.util.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers="w1280dp-h720dp-land-mdpi",sdk={28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TabRibbonTest {
 public static class Host extends MainActivity{
  int gen;
  @Override public void onCreate(Bundle b){}
  @Override protected void onResume(){}
  @Override protected void onPause(){}
  @Override protected void onStop(){}
  @Override public void onWindowFocusChanged(boolean f){}
  @Override PageRecord buildRecord(String id){PageRecord r=new PageRecord(id,++gen);r.view=new FrameLayout(this);return r;}
  @Override public View getCurrentFocus(){return getWindow().getDecorView().findFocus();}
 }
 Host a;
 @Before public void setup(){
  org.robolectric.android.controller.ActivityController<Host> c=Robolectric.buildActivity(Host.class);a=c.get();c.create().start().visible();
  a.sp=a.getSharedPreferences("k",0);a.land=true;a.root=new LinearLayout(a);a.root.setOrientation(LinearLayout.VERTICAL);
  a.tabScroll=new HorizontalScrollView(a);a.tabScroll.setSmoothScrollingEnabled(false);a.tabRow=a.new TabRow(a);a.tabScroll.addView(a.tabRow);a.root.addView(a.tabScroll,new LinearLayout.LayoutParams(360,60));
  a.pager=new TabPager(a);a.root.addView(a.pager,new LinearLayout.LayoutParams(360,500));a.setContentView(a.root);
  for(int i=0;i<14;i++)a.tabs.add("station"+i);
  a.cur=a.tabs.get(0);a.refreshTabs();a.page=a.buildRecord(a.cur);a.page.active=true;a.pager.setPage(a.page.view);layout();
 }
 void layout(){a.root.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY));a.root.layout(0,0,360,560);}
 int expected(int d,float f){MainActivity.TabRow r=(MainActivity.TabRow)a.tabRow;View x=r.getChildAt(r.indexOf(a.cur)),y=r.getChildAt(r.indexOf(d==0?a.cur:a.neighbor(d)));float mid=(x.getLeft()+x.getWidth()/2f)*(1-f)+(y.getLeft()+y.getWidth()/2f)*f;return Math.max(0,Math.min(r.getWidth()-a.tabScroll.getWidth(),Math.round(mid-a.tabScroll.getWidth()/2f)));}
 void centered(int d,float f){assertEquals("center "+a.cur+" fraction "+f,expected(d,f),a.tabScroll.getScrollX());}
 void choose(int i){a.cur=a.tabs.get(i);a.refreshTabs();layout();}
 void event(int action,float x,long t){MotionEvent e=MotionEvent.obtain(1,t,action,x,230,0);a.pager.onTouchEvent(e);e.recycle();}
 void swipe(boolean left,boolean cancel){long t=SystemClock.uptimeMillis();event(MotionEvent.ACTION_DOWN,left?340:20,t);event(MotionEvent.ACTION_MOVE,left?30:330,t+300);event(cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,left?30:330,t+600);a.pager.settleNow();layout();}
 @Test public void actualCommittedSwipesKeepSelectedCenteredAfterRebuild(){for(int i=1;i<12;i++){swipe(true,false);assertEquals(a.tabs.get(i),a.cur);centered(0,0);}for(int i=10;i>=0;i--){swipe(false,false);assertEquals(a.tabs.get(i),a.cur);centered(0,0);}}
 @Test public void dragInterpolatesContinuouslyAndCancelledDragRestores(){choose(5);long t=SystemClock.uptimeMillis();event(0,340,t);for(int x:new int[]{300,240,180,100}){event(2,x,t+=100);centered(1,(340-x)/360f);}event(3,100,t+100);a.pager.settleNow();layout();assertEquals(a.tabs.get(5),a.cur);centered(0,0);}
 @Test public void directProgressSurvivesUnmeasuredRefreshAndClampsEdges(){choose(6);a.refreshTabs();a.tabProgress(1,.5f);layout();centered(1,.5f);choose(0);a.tabProgress(0,0);centered(0,0);choose(13);a.tabProgress(0,0);centered(0,0);}
 @Test public void existingRibbonFreeScrollAndTapAreNotRecenteredByOrdinaryLayout(){choose(6);a.tabScroll.scrollTo(100,0);layout();assertEquals(100,a.tabScroll.getScrollX());assertEquals(a.tabs.get(6),a.cur);a.tabRow.getChildAt(7).performClick();layout();assertEquals(a.tabs.get(7),a.cur);a.tabScroll.scrollTo(150,0);layout();assertEquals(Math.min(150,a.tabRow.getWidth()-a.tabScroll.getWidth()),a.tabScroll.getScrollX());}
 @Test public void pendingPagerCenterDoesNotOverrideRemoteTabFocus(){choose(7);a.refreshTabs();a.tabProgress(0,0);a.tabRow.getChildAt(8).requestFocus();a.select(a.tabs.get(8));layout();assertTrue(a.tabRow.getChildAt(8).hasFocus());assertEquals(a.tabs.get(8),a.cur);}
 @Test public void reversedDragAndBothOverscrollEdgesKeepCurrentTabCentered(){
  choose(6);long t=SystemClock.uptimeMillis();event(0,200,t);event(2,80,t+100);centered(1,120/360f);event(2,310,t+200);centered(-1,110/360f);event(3,310,t+300);a.pager.settleNow();layout();centered(0,0);
  choose(0);swipe(false,false);assertEquals(a.tabs.get(0),a.cur);centered(0,0);
  choose(13);swipe(true,false);assertEquals(a.tabs.get(13),a.cur);centered(0,0);
 }
 @Test public void settlingAnimationKeepsFractionalCenterThenSelectedAfterLayout(){
  choose(6);long t=SystemClock.uptimeMillis();event(0,340,t);event(2,30,t+300);event(1,30,t+600);
  shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(80));
  MainActivity.TabRow row=(MainActivity.TabRow)a.tabRow;
  if(row.dir!=0)centered(row.dir,row.frac);
  shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));layout();centered(0,0);
 }

}
