package com.android.cts.kitsunebihome;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers="w1280dp-h720dp-land-mdpi",sdk={28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class GuideRecyclerTest {
 public static class Host extends MainActivity {
  @Override public void onCreate(Bundle b) { /* minimal real Activity window, no app/network bootstrap */ }
  @Override public boolean hasWindowFocus(){return true;}
  // ShadowActivity.getCurrentFocus is a manually assigned stub; traverse the real mounted tree.
  @Override public View getCurrentFocus(){return getWindow().getDecorView().findFocus();}
  @Override protected void onResume(){ /* no MainActivity bootstrap */ }
  @Override public void onWindowFocusChanged(boolean f){}
  @Override protected void onPause(){}
  @Override protected void onStop(){}
  @Override void refreshTabs(){}
 }
 Host a; PageRecord rec; FrameLayout content; GuidePager pager; ArrayList<LiveData.Channel> data;
 @Before public void setup(){
  org.robolectric.android.controller.ActivityController<Host> ctrl=Robolectric.buildActivity(Host.class);a=ctrl.get();ctrl.create().start().visible();new android.app.Instrumentation().setInTouchMode(false);a.sp=a.getSharedPreferences("k",0);a.sp.edit().clear().commit();a.land=true;
  rec=new PageRecord("livetv",1);rec.active=true;a.page=rec;a.cur="livetv";MainActivity.foreground=a;
  data=new ArrayList<LiveData.Channel>();
  LiveGuide.filter="all";LiveData.progs.clear();LiveData.channels.clear();GuideFocus.clear();GuideFocus.disarmAny();
  new java.io.File(a.getFilesDir(),"live_last_channel").delete();
  for(int i=0;i<420;i++){
   LiveData.Channel c=new LiveData.Channel();c.id="channel-"+i;c.name=String.format(java.util.Locale.US,"Station %03d",i);c.number="N"+i;c.url="https://example.invalid/"+i;c.slot=i%3;data.add(c);
   LiveData.Prog p=new LiveData.Prog();p.start=GuideTimeline.floorSlot(System.currentTimeMillis());p.stop=p.start+3600000;p.title="Program "+i;
   LiveData.progs.put(c.id,java.util.Arrays.asList(p));
  }
  LiveData.channels.addAll(data);LiveData.ready=true;LiveData.loading=false;
 }
 @After public void tear(){MainActivity.foreground=null;GuideFocus.disarmAny();if(pager!=null)pager.cancelPending();}
 void layout(){View decor=a.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));decor.layout(0,0,1280,720);shadowOf(Looper.getMainLooper()).idle();}
 void build(List<LiveData.Channel> source){
  content=new FrameLayout(a);a.setContentView(content);
  View guide=LiveGuide.grid(a,rec,new Runnable[]{new Runnable(){public void run(){}}},source);content.addView(guide,new FrameLayout.LayoutParams(-1,-1));
  rec.view=content;pager=rec.guidePager;layout();
 }
 void focus(int row,boolean program){pager.requestRow(row,program,GuideTimeline.floorSlot(System.currentTimeMillis()),null,null,true);layout();layout();}
 int focused(){View v=a.getCurrentFocus();View item=v==null?null:pager.findContainingItemView(v);return item==null?-1:pager.getChildAdapterPosition(item)-1;}
 @Test public void programmeAnchorFallbackBeforeGapsAfterAndRecycling(){
  build(data);focus(0,true);
  for(int row:new int[]{0,351,0,405}){
    focus(row,true);GuideRows.Holder h=pager.holder(row);
    h.programmes.removeAllViews();
    long[] starts={100,300,500},stops={200,400,600};
    View[] cells=new View[3];
    for(int i=0;i<3;i++){TextView v=new TextView(a);v.setFocusable(true);v.setTag(new long[]{starts[i],stops[i]});h.programmes.addView(v);cells[i]=v;}
    assertSame(cells[0],pager.content.programTarget(h,0));
    assertSame(cells[0],pager.content.programTarget(h,150));
    assertSame(cells[1],pager.content.programTarget(h,250));
    assertSame(cells[2],pager.content.programTarget(h,450));
    assertSame(cells[2],pager.content.programTarget(h,600));
    assertSame(cells[2],pager.content.programTarget(h,999));
    h.programmes.removeAllViews();TextView untagged=new TextView(a);untagged.setFocusable(true);h.programmes.addView(untagged);
    assertSame(h.channel,pager.content.programTarget(h,999));
  }
 }
 @Test public void allRowsExistButOnlyViewportViewsAndStableIdentity(){
  build(data);assertEquals(421,pager.getAdapter().getItemCount());assertTrue(pager.getChildCount()<30);
  long id=pager.getAdapter().getItemId(352);focus(351,false);assertEquals(351,focused());assertTrue(pager.getChildCount()<30);
  assertEquals("N351",pager.holder(351).number.getText().toString());
  ArrayList<LiveData.Channel> reversed=new ArrayList<LiveData.Channel>(data);Collections.reverse(reversed);build(reversed);
  assertEquals(id,pager.getAdapter().getItemId(reversed.indexOf(data.get(351))+1));
  focus(419,false);assertEquals(419,focused());focus(0,false);assertEquals(0,focused());
 }
 @Test public void continuousDpadAcrossOldCapsBothWays(){
  build(data);focus(148,false);
  for(int i=149;i<=306;i++){View v=a.getCurrentFocus();View target=pager.focusSearch(v,View.FOCUS_DOWN);if(target!=null&&target!=v)target.requestFocus();layout();assertEquals("down "+i,i,focused());}
  for(int i=305;i>=147;i--){View v=a.getCurrentFocus();View target=pager.focusSearch(v,View.FOCUS_UP);if(target!=null&&target!=v)target.requestFocus();layout();assertEquals("up "+i,i,focused());}
 }
 @Test public void recycledBindingClickTimeAxisAndBoundaryPaging(){
  build(data);focus(350,true);pager.content.setTimeX(a.dp(100));layout();
  pager.page(1);layout();layout();assertTrue(focused()>350);assertEquals(a.dp(100),pager.timeX);
  int row=focused();GuideRows.Holder h=pager.holder(row);assertNotNull(h);assertEquals(a.dp(100),h.axis.getScrollX());
  h.channel.performClick();Intent i=shadowOf(a).getNextStartedActivity();assertNotNull(i);
  assertEquals(data.get(row).id,i.getStringArrayExtra("channel_ids")[i.getIntExtra("index",-1)]);
  focus(0,false);focus(410,false);assertTrue(pager.getChildCount()<30);
  h=pager.holder(410);assertEquals("N410",h.number.getText().toString());assertEquals("",h.logo.getTag());assertNull(h.logo.getDrawable()); // empty logo resets old binding
  assertEquals(a.dp(100),h.axis.getScrollX());
 }
 @Test public void freshDiskIdentityIsNotStaticOrPreferencesAndBadFilesFailClosed()throws Exception{
  LiveData.rememberTuned(a,"channel-351");GuideFocus.clear();a.getSharedPreferences("k",0).edit().putString("lastChannel","wrong").commit();
  Context other=new android.content.ContextWrapper(a);assertEquals("channel-351",LiveData.lastTuned(other));
  LiveData.rememberTuned(other,"channel-12");assertEquals("channel-12",LiveData.lastTuned(a));
  LiveData.rememberTuned(a,new String(new char[257]).replace('\0','x'));assertEquals("channel-12",LiveData.lastTuned(a));
  java.io.File f=new java.io.File(a.getFilesDir(),"live_last_channel");try(java.io.FileOutputStream out=new java.io.FileOutputStream(f)){out.write(new byte[1027]);}
  assertEquals("",LiveData.lastTuned(a));
 }
 @Test public void restorationAfterLayoutAndMountedReturnChangedId(){
  build(data);focus(0,false);LiveData.rememberTuned(a,"channel-351");GuideFocus.clear();
  LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},data);layout();layout();
  assertEquals(351,focused());assertEquals("channel-351",rec.guideLastTuned);
  LiveData.rememberTuned(a,"channel-405");
  LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},data);layout();layout();assertEquals(405,focused());
  focus(407,false);LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},data);layout();layout();assertEquals(407,focused());
 }
 void collect(View v,List<String> out){if(v instanceof TextView&&"channelNumber".equals(v.getTag()))out.add(((TextView)v).getText().toString());if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)collect(g.getChildAt(i),out);}}
 @Test public void guideRowsShowRealAssignedNumbersWithHiddenGapKept(){
  a.sp.edit().clear().commit();ChannelOrder.bundled=new ChannelOrder();
  String[] names={"ABC","ESPN","CNN","Obscure One"};List<LiveData.Channel> whole=new ArrayList<LiveData.Channel>();
  for(int i=0;i<names.length;i++){LiveData.Channel c=new LiveData.Channel();c.id="real-"+i;c.name=names[i];c.number="";c.url="https://example.invalid/r"+i;c.slot=i;whole.add(c);
   LiveData.Prog p=new LiveData.Prog();p.start=GuideTimeline.floorSlot(System.currentTimeMillis());p.stop=p.start+3600000;p.title="P"+i;LiveData.progs.put(c.id,java.util.Arrays.asList(p));}
  LiveData.assignNumbers(a,whole);
  assertEquals("1",whole.get(0).number);assertEquals("23",whole.get(1).number);assertEquals("24",whole.get(2).number);
  List<LiveData.Channel> shown=new ArrayList<LiveData.Channel>();for(LiveData.Channel c:whole)if(!"real-1".equals(c.id))shown.add(c);
  build(shown);List<String> got=new ArrayList<String>();collect(content,got);
  assertTrue("guide shows 1 and 24, gap at 23 kept: "+got,got.contains("1")&&got.contains("24")&&!got.contains("23"));
  assertFalse("no compacted number 2: "+got,got.contains("2"));
  build(whole);got.clear();collect(content,got);assertTrue("recovered 23 returns: "+got,got.contains("23")&&got.contains("24")&&got.contains("1"));
  ChannelOrder.bundled=null;
 }
 @Test public void hiddenLastChannelFallsBackToDefaultAndRecoveryRestores(){
  List<LiveData.Channel> shown=new ArrayList<LiveData.Channel>();for(LiveData.Channel c:data)if(!"channel-351".equals(c.id))shown.add(c);
  build(shown);GuideFocus.clear();rec.guideLastTuned="";LiveData.rememberTuned(a,"channel-351");
  LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},shown);layout();layout();
  int row=focused();String[] ids=pager.content.ids;
  assertTrue("no focus restored onto a hidden row",row<0||!"channel-351".equals(ids[row]));
  assertEquals("hidden last channel is not marked as returned","",rec.guideLastTuned);
  // UNKNOWN or hide OFF: channel visible again, recall works
  build(data);GuideFocus.clear();
  LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},data);layout();layout();
  assertEquals(351,focused());assertEquals("channel-351",rec.guideLastTuned);
  // empty list is safe
  List<LiveData.Channel> none=new ArrayList<LiveData.Channel>();build(none);GuideFocus.clear();rec.guideLastTuned="";
  LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},none);layout();layout();assertEquals(-1,focused());
 }
 @Test public void staleAndOffscreenAndDeliberateOutsideFocusDoNotSteal(){
  build(data);focus(2,false);LiveData.rememberTuned(a,"channel-351");
  int[] generation={1};LiveGuide.restoreFocus(a,rec,content,content,content,1,generation,data);generation[0]++;layout();assertEquals(2,focused());
  rec.active=false;pager.requestRow(400,false,0,null,null,true);layout();assertEquals(2,focused());rec.active=true;
  Button header=new Button(a);header.setText("Existing header");content.addView(header);header.requestFocus();
  LiveGuide.restoreFocus(a,rec,content,content,content,2,generation,data);layout();assertTrue(header.hasFocus());
 }
 @Test public void duplicatesAndHashCollisionsNeverAlias(){
  data.get(1).id="Aa";data.get(2).id="BB"; // identical String.hashCode
  data.get(3).id="duplicate";data.get(4).id="duplicate";data.get(5).id="";
  build(data);Set<Long> ids=new HashSet<Long>();for(int i=0;i<pager.getAdapter().getItemCount();i++)assertTrue(ids.add(pager.getAdapter().getItemId(i)));
  assertFalse(pager.content.uniqueIds.contains("duplicate"));assertFalse(pager.content.uniqueIds.contains(""));
 }
 @Test public void everySortAndFilterUsesExactIdentityAndOnlyAbsentFallsBack(){
  String target="channel-405";data.get(405).name="ABC Target";data.get(120).name="FOX Other";
  a.sp.edit().putStringSet("live_favs",new HashSet<String>(Arrays.asList(target,"channel-20"))).commit();
  for(int mode=0;mode<3;mode++)for(String filter:new String[]{"all","slot0","favs"}){
   LiveGuide.filter=filter;List<LiveData.Channel> visible=LiveGuide.visible(a);
   assertFalse(visible.isEmpty());
   List<LiveData.Channel> sorted=new ChannelOrder().sorted(visible,mode);
   build(sorted);focus(0,false);GuideFocus.clear();rec.guideLastTuned="";LiveData.rememberTuned(a,target);
   LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},sorted);layout();layout();
   int expected=GuideFocus.indexOf(pager.content.ids,target);assertTrue(expected>=0);assertEquals(expected,focused());
   assertEquals("N405",pager.holder(expected).number.getText().toString());
  }
  LiveGuide.filter="slot1";List<LiveData.Channel> absent=LiveGuide.visible(a);build(absent);focus(2,false);GuideFocus.clear();rec.guideLastTuned="";
  LiveGuide.restoreFocus(a,rec,content,content,content,1,new int[]{1},absent);layout();layout();assertEquals(2,focused());LiveGuide.filter="all";
 }
 @Test public void recycledTouchScrollHasNoAddedControlsAndMountedClockDoesNotRebuild(){
  build(data);GuideRows.Holder header=(GuideRows.Holder)pager.findViewHolderForAdapterPosition(0);assertNotNull(header);
  View label=header.programmes.getChildAt(0);View root=pager.content.root;pager.content.refreshMounted();assertSame(label,header.programmes.getChildAt(0));assertSame(root,pager.content.root);
  pager.requestRow(400,false,0,null,null,true);
  long now=android.os.SystemClock.uptimeMillis();
  android.view.MotionEvent down=android.view.MotionEvent.obtain(now,now,0,300,500,0);pager.onInterceptTouchEvent(down);pager.onTouchEvent(down);down.recycle();
  for(int i=1;i<=12;i++){android.view.MotionEvent move=android.view.MotionEvent.obtain(now,now+i*16,2,300,500-i*100,0);pager.onTouchEvent(move);move.recycle();layout();}
  android.view.MotionEvent up=android.view.MotionEvent.obtain(now,now+220,1,300,-700,0);pager.onTouchEvent(up);up.recycle();pager.stopScroll();
  assertEquals(-1,pager.pendingRow);assertTrue(pager.verticalOffset()>0);assertTrue(pager.getChildCount()<30);
  pager.scrollBy(0,pager.rowHeight*390);layout();assertTrue(pager.rows.findFirstVisibleItemPosition()>300);
  pager.scrollBy(0,-pager.rowHeight*420);layout();assertEquals(0,pager.rows.findFirstVisibleItemPosition());
 }

 @Test public void pageKeysArePairedAndBoundariesRemainReachable(){
  build(data);focus(300,true);int old=focused();
  assertTrue(GuidePager.dispatch(new KeyEvent(0,KeyEvent.KEYCODE_CHANNEL_DOWN)));assertEquals(old,focused());
  assertTrue(GuidePager.dispatch(new KeyEvent(1,KeyEvent.KEYCODE_CHANNEL_DOWN)));layout();layout();assertTrue(focused()>old);
  focus(419,false);pager.page(1);layout();layout();assertEquals(419,focused());
  focus(0,false);pager.page(-1);layout();layout();assertEquals(0,focused());
 }
 @Test public void pendingRestoreLosesToHeaderMoveAndDeactivationAndDuplicateTuneIsNotSaved(){
  build(data);focus(2,false);
  pager.requestRow(401,false,0,null,null,true);
  Button b=new Button(a);content.addView(b);b.requestFocus();layout();layout();assertTrue(b.hasFocus());
  focus(2,false);pager.requestRow(401,false,0,null,null,true);rec.deactivate(a);assertEquals(-1,pager.pendingRow);
  LiveData.rememberTuned(a,"channel-2");data.get(5).id=data.get(4).id;
  LiveData.rememberTuned(a,data.toArray(new LiveData.Channel[0]),5);assertEquals("channel-2",LiveData.lastTuned(a));
 }

 @Test public void nativeRoutingKeysAndLifecycleGates(){
  build(data);focus(2,false);
  for(int key:new int[]{166,92,89})assertEquals(-1,GuidePager.direction(key));
  for(int key:new int[]{167,93,90})assertEquals(1,GuidePager.direction(key));
  assertEquals(0,GuidePager.direction(19));assertEquals(7,GuidePager.pageRows(500,66));assertEquals(1,GuidePager.pageRows(0,0));
  assertSame(pager,GuidePager.current());a.cur="home";assertNull(GuidePager.current());a.cur="livetv";
  MainActivity.foreground=null;assertNull(GuidePager.current());MainActivity.foreground=a;
  KeyEvent canceled=new KeyEvent(0,1,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_CHANNEL_DOWN,0,0,0,0,KeyEvent.FLAG_CANCELED);
  int old=focused();assertTrue(GuidePager.dispatch(canceled));layout();assertEquals(old,focused());
 }

 @Test public void identicalGeometrySharedHeaderLineAndDetachedClockLifecycle(){
  build(data);GuideRows model=pager.content;GuideRows.Holder row=pager.holder(0);
  assertEquals(a.dp(170),row.channel.getWidth());assertEquals(a.dp(64),row.channel.getHeight());assertEquals(a.dp(64)+2,row.itemView.getHeight());
  GuideRows.Holder header=(GuideRows.Holder)pager.findViewHolderForAdapterPosition(0);assertNotNull(header);
  assertEquals(a.dp(32),header.itemView.getHeight());assertEquals(a.dp(32),((FrameLayout.LayoutParams)model.line.getLayoutParams()).topMargin);
  assertEquals(12,header.programmes.getChildCount());assertEquals(GuideTimeline.slotWidth(model.ppm),header.programmes.getChildAt(0).getWidth());
  model.setTimeX(a.dp(100));layout();assertEquals(pager.timeX,header.axis.getScrollX());assertEquals(pager.timeX,row.axis.getScrollX());
  assertEquals(model.channelWidth+GuideTimeline.lineX(System.currentTimeMillis(),model.t0,model.ppm,6)-pager.timeX,model.line.getTranslationX(),2f);
  focus(351,false);assertEquals(0,((FrameLayout.LayoutParams)model.line.getLayoutParams()).topMargin);assertEquals(a.dp(100),pager.holder(351).axis.getScrollX());
  View focus=a.getCurrentFocus();rec.active=false;model.refreshMounted();layout();assertSame(focus,a.getCurrentFocus());assertTrue(model.clocks.system!=null);
  rec.active=true;content.removeAllViews();assertNull(model.clocks.system);assertNull(model.clocks.setting);assertNull(model.clocks.prefs);
  View afterDetach=a.getCurrentFocus();model.clocks.changed.run();assertSame(afterDetach,a.getCurrentFocus());assertEquals(-1,pager.pendingRow);
 }

}
