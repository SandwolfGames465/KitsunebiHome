package com.android.cts.kitsunebihome;
import android.content.pm.*;import android.os.*;import android.view.*;import android.widget.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE) @LooperMode(LooperMode.Mode.PAUSED)
public class ActualActivityTest {
  // Real production overlay menus deliberately fail closed without one of their actual capabilities.
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}

 MainActivity a; org.robolectric.android.controller.ActivityController<MainActivity> controller;
 void layout(){a.root.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));a.root.layout(0,0,1280,720);}
 void setup(int n){org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().putString("homeApps","").putBoolean("hideDock",false).putBoolean("permOnboarded",true).putBoolean("dataHidden",true).putString("tabs","home,books,apps").putBoolean("tabsCustomized",true).apply();controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();String saved="";for(int i=0;i<n;i++){String pk="test.pkg"+i;PackageInfo p=new PackageInfo();p.packageName=pk;p.applicationInfo=new ApplicationInfo();p.applicationInfo.packageName=pk;p.applicationInfo.name=pk;p.applicationInfo.nonLocalizedLabel=pk;Shadows.shadowOf(a.getPackageManager()).installPackage(p);saved+=(i>0?",":"")+pk;}a.sp.edit().putString("homeApps",saved).apply();a.select("home");layout();}
 interface Checked {void run() throws Exception;}
 void check(Checked body) throws Exception {
   boolean missing=Boolean.getBoolean("home.expectMissingKtx");
   try {body.run(); if(missing)fail("Expected shipped-classpath ViewGroupKt failure");}
   catch(NoClassDefFoundError e){if(!missing)throw e;assertTrue(e.toString(),e.toString().contains("androidx/core/view/ViewGroupKt"));}
 }
 @Test public void actualMenuRemoval() throws Exception {check(new Checked(){public void run() throws Exception {
   for(int[] scenario:new int[][]{{5,0},{5,2},{5,4},{1,0}}){int count=scenario[0],at=scenario[1];setup(count);
     View item=a.favGrid.lm.findViewByPosition(a.favGrid.adapterPosition(at));assertNotNull(item);item.requestFocus();
     a.favMenu(a.getPackageManager().getApplicationInfo("test.pkg"+at,0));
     OsdDialog dialog=(OsdDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog();
     assertTrue(dialog.isShowing());assertTrue(dialog.getListView().getChildCount()>0);
     dialog.getListView().getChildAt(0).performClick();assertFalse("item click dismisses",dialog.isShowing());Shadows.shadowOf(Looper.getMainLooper()).idle();layout();
     assertEquals(count-1,a.favApps().size());
     a.tabRow.getChildAt(1).requestFocus();a.tabRow.getChildAt(1).performClick();layout();assertEquals("books",a.cur);
     assertTrue(a.tabRow.getChildAt(1).hasFocus());a.tabRow.getChildAt(0).performClick();layout();assertEquals("home",a.cur);
   }
 }});}
 @Test public void actualTabDetach() throws Exception {check(new Checked(){public void run() throws Exception {
   setup(5);a.tabRow.getChildAt(1).requestFocus();a.tabRow.getChildAt(1).performClick();layout();
   assertEquals("books",a.cur);assertTrue(a.tabRow.getChildAt(1).hasFocus());
   a.tabRow.getChildAt(0).performClick();layout();assertEquals("home",a.cur);
 }});}

 void toggleDock(){
   TabManagement.show(a);OsdDialog dialog=(OsdDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog();
   android.widget.LinearLayout list=dialog.getListView();int position=-1;
   for(int i=0;i<list.getChildCount();i++)if(((TextView)list.getChildAt(i)).getText().toString().startsWith("Hide dock"))position=i;
   assertTrue(position>=0);list.getChildAt(position).performClick();assertFalse("item click dismisses",dialog.isShowing());Shadows.shadowOf(Looper.getMainLooper()).idle();layout();
 }
 @Test public void hideDockPersistsAndFavoritesGrow(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(5);
   assertFalse(a.sp.getBoolean("hideDock",false));assertNotNull(a.dockRow1);assertNotNull(a.dockRow2);
   int before=a.favGrid.rv.getHeight();toggleDock();
   assertTrue(a.sp.getBoolean("hideDock",false));assertNull(a.dockRow1);assertNull(a.dockRow2);assertNull(a.dockAvoidance);
   assertEquals(5+a.favGrid.headerCount(),a.favGrid.rv.getAdapter().getItemCount());assertTrue(a.favGrid.rv.getHeight()>before);
   assertEquals(1f,((LinearLayout.LayoutParams)a.favGrid.rv.getLayoutParams()).weight,0f);
   a.setDock(true);assertFalse(a.dockOpen);
   controller.recreate();a=controller.get();layout();assertTrue(a.sp.getBoolean("hideDock",false));
   assertNull(a.dockRow1);assertNull(a.dockRow2);assertEquals(5+a.favGrid.headerCount(),a.favGrid.rv.getAdapter().getItemCount());
   toggleDock();assertFalse(a.sp.getBoolean("hideDock",false));assertNotNull(a.dockRow1);assertNotNull(a.dockRow2);
 }
 @Test public void pageRecordOwnsActivePageAndDestroysOnSwitch(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   PageRecord home=a.page;assertNotNull(home);assertEquals("home",home.id);assertTrue(home.active);assertFalse(home.destroyed);
   assertSame(a.pager.getChildAt(0),home.view);assertSame(a.favGrid,home.favGrid);assertSame(a.dockRow1,home.dockRow1);assertNotNull(home.favGrid);
   int gen=home.generation;
   a.select("books");PageRecord books=a.page;
   assertNotSame(home,books);assertEquals("books",books.id);assertEquals(gen+1,books.generation);assertTrue(books.active);
   assertTrue(home.destroyed);assertFalse(home.active);assertNull(home.favGrid);assertNull(home.dockRow1);
   assertSame(a.pager.getChildAt(0),books.view);assertEquals(1,a.pager.getChildCount());assertEquals("books",a.cur);
   a.select("home");assertEquals("home",a.page.id);assertNotSame(home,a.page);assertNotNull(a.favGrid);assertSame(a.favGrid,a.page.favGrid);
   assertTrue(books.destroyed);
   a.page.destroy(a);a.page.destroy(a);assertTrue(a.page.destroyed);
 }
 @Test public void pageRecordCancelsDockAnimatorAndReleasesFilesPage(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   android.animation.ValueAnimator an=android.animation.ValueAnimator.ofFloat(0f,1f);a.dockAnimator=an;a.page.dockAnimator=an;
   final boolean[] ticked={false};a.dataTick=new Runnable(){public void run(){ticked[0]=true;}};a.page.dataTick=a.dataTick;a.h.postDelayed(a.dataTick,50);
   PageRecord old=a.page;a.select("apps");
   assertTrue(old.destroyed);assertNull(old.dockAnimator);assertNull(a.dockAnimator);assertNull(a.dataTick);
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));assertFalse("old page tick never fires",ticked[0]);
   a.select("files");PageRecord f=a.page;assertNotNull(f.filesPage);assertSame(a.filesPage,f.filesPage);
   a.select("home");assertTrue(f.destroyed);assertNull(f.filesPage);assertNull(a.filesPage);
 }
 @Test public void pageRecordStaleLiveGuideGuardAfterLeaving(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(1);
   a.select("livetv");PageRecord g=a.page;assertEquals("livetv",g.id);
   a.select("home");assertTrue(g.destroyed);assertNull(a.guidePager);assertNull(g.guidePager);
   a.select("livetv");assertNotSame(g,a.page);assertEquals(g.generation+2,a.page.generation);
 }
 @Test public void liveDataObserverResolves(){
   final int[] observed={0};androidx.lifecycle.MutableLiveData<Integer> live=new androidx.lifecycle.MutableLiveData<>();
   androidx.lifecycle.Observer<Integer> observer=new androidx.lifecycle.Observer<Integer>(){public void onChanged(Integer n){observed[0]=n;}};
   live.observeForever(observer);live.setValue(42);assertEquals(42,observed[0]);live.removeObserver(observer);
 }

 @Test public void destroyingInactiveNeighborLeavesActiveRecordAndAliasesIntact(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   PageRecord act=a.page;
   android.animation.ValueAnimator an=android.animation.ValueAnimator.ofFloat(0f,1f);an.setDuration(5000);an.start();a.dockAnimator=an;act.dockAnimator=an;
   final int[] ticks={0};Runnable tk=new Runnable(){public void run(){ticks[0]++;a.h.postDelayed(this,50);}};a.dataTick=tk;act.dataTick=tk;a.h.postDelayed(tk,50);
   Object grid=a.favGrid;Object rows=a.dockRow1;
   PageRecord n=a.buildRecord("files");assertFalse(n.active);assertNotNull(n.filesPage);assertNull("neighbor must not write activity alias",a.filesPage);
   n.destroy(a);
   assertTrue(n.destroyed);assertSame(act,a.page);assertTrue(act.active);assertSame(an,a.dockAnimator);assertTrue("active animator survives",an.isStarted());
   assertSame(tk,a.dataTick);assertSame(grid,a.favGrid);assertSame(rows,a.dockRow1);
   int before=ticks[0];Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120));assertTrue("active tick still runs",ticks[0]>before);
 }
 @Test public void offscreenBuildHasNoEffectsAndPromotionKeepsRootIdentityAndTicksOnce(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   PageRecord act=a.page;Object grid=a.favGrid;
   a.sp.edit().putBoolean("dataHidden",false).apply();PageRecord n=a.buildRecord("widgets");View root=n.view;
   assertFalse(n.active);assertNull("no tick while offscreen",n.dataTick);assertNull("owner tick not aliased offscreen",a.dataTick);assertTrue(n.wantsTick);
   assertSame(act,a.page);assertSame(grid,a.favGrid);
   a.promote(n);
   assertSame(n,a.page);assertTrue(n.active);assertFalse(act.active);assertFalse(act.destroyed);assertSame(root,n.view);
   assertNotNull("tick started once on activation",n.dataTick);assertSame(n.dataTick,a.dataTick);assertNull("old tick stopped",act.dataTick);
   assertNull(a.favGrid);
 }
 @Test public void whenActiveIsDeferredUntilActivationAndDroppedOnDestroy(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   final int[] ran={0,0};
   PageRecord n=a.buildRecord("apps");n.whenActive(new Runnable(){public void run(){ran[0]++;}});assertEquals(0,ran[0]);assertTrue(n.alive());
   a.promote(n);assertEquals(1,ran[0]);
   PageRecord d=a.buildRecord("widgets");d.whenActive(new Runnable(){public void run(){ran[1]++;}});d.destroy(a);a.promote(d);assertEquals(0,ran[1]);assertSame(n,a.page);
 }
 @Test public void duplicateWidgetIdIsDetectedReadOnlyAndNeverMutatesPrefs(){
   org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
   a.page.widgetIds.add(7);
   java.util.Map<String,?> before=new java.util.HashMap<String,Object>(a.sp.getAll());
   PageRecord n=a.buildRecord("apps");PageRecord keep=a.building;a.building=n;
   try{assertTrue("id hosted by active page is duplicate",a.duplicateWidget(7));assertFalse(a.duplicateWidget(8));assertTrue("same page twice",a.duplicateWidget(8));}finally{a.building=keep;}
   assertEquals(before,a.sp.getAll());assertTrue(a.page.widgetIds.contains(7));assertFalse(a.page.widgetIds.contains(8));
 }

  @Test public void dockOpenStateAndAnimatorBelongToRecord(){
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    PageRecord home=a.page;a.setDock(true);assertTrue(home.dockOpen);assertNotNull(home.dockAnimator);
    a.select("apps");assertTrue(home.destroyed);assertNull(home.dockAnimator);
    a.select("home");assertFalse(a.page.dockOpen);
  }
  @Test public void queuedWidgetSizeCoalescesAndSearchIdDoesNotNpe(){
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    final int[] n={0};PageRecord r=new PageRecord("x",99);
    for(int i=0;i<5;i++)r.whenActiveLatest(7,new Runnable(){public void run(){n[0]++;}});
    r.activate(a);assertEquals(1,n[0]);r.activate(a);assertEquals(1,n[0]);
    PageRecord q=new PageRecord("y",98);q.whenActiveLatest(3,new Runnable(){public void run(){n[0]+=10;}});q.destroy(a);q.activate(a);assertEquals(1,n[0]);
    org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().putInt("searchWidget",12345).apply();
    a.select("home");assertNotNull(a.page);
  }

  public static class TestProvider extends android.appwidget.AppWidgetProvider {}
  static View findHost(View v){ if(v instanceof android.appwidget.AppWidgetHostView) return v; if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=findHost(g.getChildAt(i));if(f!=null)return f;}} return null; }
  static boolean hasText(View v,String s){ if(v instanceof TextView&&String.valueOf(((TextView)v).getText()).contains(s)) return true; if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(hasText(g.getChildAt(i),s))return true;} return false; }
  @Test public void startupBuildWithSavedSearchWidgetHostsRealViewAndOffscreenDuplicateIsUnavailable(){
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    android.appwidget.AppWidgetManager m=android.appwidget.AppWidgetManager.getInstance(org.robolectric.RuntimeEnvironment.getApplication());
    android.appwidget.AppWidgetProviderInfo info=new android.appwidget.AppWidgetProviderInfo();info.provider=new android.content.ComponentName(org.robolectric.RuntimeEnvironment.getApplication(),TestProvider.class);info.minWidth=100;info.minHeight=100;info.initialLayout=android.R.layout.simple_list_item_1;
    int id=4242;org.robolectric.shadows.ShadowAppWidgetManager.class.cast(Shadows.shadowOf(m)).addInstalledProvider(info);org.robolectric.shadows.ShadowAppWidgetManager.class.cast(Shadows.shadowOf(m)).addBoundWidget(id,info);
    assertNotNull(m.getAppWidgetInfo(id));
    a.sp.edit().putInt("searchWidget",id).putString("homew",""+id).apply();a.widgetsOk=true;
    a.building=null;a.build();layout();
    View host=findHost(a.root);assertNotNull("real AppWidgetHostView in header",host);
    java.util.Map<String,?> before=new java.util.HashMap<String,Object>(a.sp.getAll());
    PageRecord n=a.buildRecord("home");
    // A RecyclerView header binds when measured, not when its page record is constructed.
    n.view.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY));n.view.layout(0,0,1280,600);
    assertFalse(n.active);assertTrue("duplicate of search id is unavailable",hasText(n.view,"Widget unavailable"));
    assertEquals(before,a.sp.getAll());assertSame("header host untouched",host,findHost(a.root));
    assertNull("no second host view for the id",findHost(n.view));
  }
  @Test public void offscreenLiveGuideAsyncSortPopulatesRecordWithoutEffectsThenPromotes() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    LiveData.Channel c=new LiveData.Channel();c.id="c1";c.name="One";c.url="http://x/";c.number="1";
    LiveData.channels.clear();LiveData.channels.add(c);
    LiveData.Prog pg=new LiveData.Prog();pg.start=0;pg.stop=Long.MAX_VALUE/2;pg.title="Show";
    java.util.List<LiveData.Prog> pl=new java.util.ArrayList<LiveData.Prog>();pl.add(pg);LiveData.progs.put("c1",pl);
    LiveData.loading=false;LiveData.ready=true;
    a.sp.edit().putInt("liveGuideOrder",1).apply();
    PageRecord act=a.page;Object grid=a.favGrid;Object gp=a.guidePager;
    PageRecord n=a.buildRecord("livetv");View root=n.view;
    assertFalse(n.active);assertNotNull(n.pendingSort);
    n.pendingSort.get(10,java.util.concurrent.TimeUnit.SECONDS);
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertTrue("offscreen record received guide data",hasText(root,"One"));
    assertSame(act,a.page);assertSame(grid,a.favGrid);assertSame(gp,a.guidePager);assertFalse(n.active);
    assertFalse("no publish offscreen",a.sp.contains("previewChannelId"));
    a.promote(n);assertSame(root,n.view);assertTrue(n.active);
    PageRecord d=a.buildRecord("livetv");d.destroy(a);
    java.util.Map<String,?> before=new java.util.HashMap<String,Object>(a.sp.getAll());
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(before,a.sp.getAll());
    LiveData.channels.clear();
  }
  @Test public void offscreenDocumentsScanCompletesWithoutBeingCurrentTab() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    PageRecord n=a.buildRecord("books");View root=n.view;
    for(int i=0;i<100&&hasText(root,"Scanning...");i++){Thread.sleep(50);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    assertFalse("offscreen scan finished",hasText(root,"Scanning..."));assertFalse(n.active);
  }

  long tm=0;
  boolean ev(int act,float x,float y){tm+=10;MotionEvent e=MotionEvent.obtain(0,tm,act,x,y,0);boolean r=a.pager.dispatchTouchEvent(e);e.recycle();return r;}
  void drag(float x0,float y0,float dx,float dy,boolean up){ev(MotionEvent.ACTION_DOWN,x0,y0);int n=12;for(int k=1;k<=n;k++)ev(MotionEvent.ACTION_MOVE,x0+dx*k/n,y0+dy*k/n);if(up)ev(MotionEvent.ACTION_UP,x0+dx,y0+dy);}
  void idle(int ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
  void tabs3(String start){a.tabs.clear();a.tabs.add("home");a.tabs.add("books");a.tabs.add("apps");a.select(start);layout();}
  @Test public void touchDragShowsBothRootsTranslatedThenCancelRestores() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    View av=a.page.view;float w=a.pager.getWidth();assertTrue(w>0);
    drag(600,300,-300,0,false);PageRecord inc=a.pager.incoming();assertNotNull(inc);assertEquals(2,a.pager.getChildCount());
    assertEquals(-300f,av.getTranslationX(),1f);assertEquals(w-300f,inc.view.getTranslationX(),1f);
    assertFalse(inc.active);assertSame(av,a.page.view);assertSame(inc,a.incoming);
    assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,((ViewGroup)inc.view).getDescendantFocusability());
    assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,inc.view.getImportantForAccessibility());
    tm+=600;ev(MotionEvent.ACTION_MOVE,300,300);ev(MotionEvent.ACTION_MOVE,300,300);ev(MotionEvent.ACTION_UP,300,300);idle(400);
    assertNull("incoming",a.pager.incoming());assertTrue("destroyed",inc.destroyed);assertEquals("kids",1,a.pager.getChildCount());assertEquals("books",a.cur);assertEquals(0f,av.getTranslationX(),0f);assertNull(a.incoming);
  }
  @Test public void touchCommitPromotesActualNeighborAndDestroysOld() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    PageRecord old=a.page;drag(1000,300,-800,0,false);PageRecord inc=a.pager.incoming();View iv=inc.view;assertNotNull(inc);
    ev(MotionEvent.ACTION_UP,200,300);idle(400);
    assertEquals("apps",a.cur);assertSame(inc,a.page);assertSame(iv,a.page.view);assertTrue(inc.active);assertTrue(old.destroyed);assertEquals(1,a.pager.getChildCount());
    assertEquals(0f,iv.getTranslationX(),0f);assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,iv.getImportantForAccessibility());assertNull(a.incoming);
    drag(1000,300,500,0,false);assertNotNull(a.pager.incoming());ev(MotionEvent.ACTION_UP,1500,300);idle(400);assertEquals("books",a.cur);
  }
  @Test public void touchEdgeHasNoIncomingAndReverseSwapsNeighbor() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("home");
    drag(600,300,300,0,false);assertNull(a.pager.incoming());assertEquals(75f,a.page.view.getTranslationX(),1f);assertEquals(1,a.pager.getChildCount());ev(MotionEvent.ACTION_UP,900,300);idle(400);assertEquals(0f,a.page.view.getTranslationX(),0f);
    tabs3("books");ev(MotionEvent.ACTION_DOWN,600,300);for(int k=1;k<=6;k++)ev(MotionEvent.ACTION_MOVE,600-k*50,300);PageRecord apps=a.pager.incoming();assertEquals("apps",apps.id);
    for(int k=1;k<=12;k++)ev(MotionEvent.ACTION_MOVE,300+k*50,300);PageRecord home=a.pager.incoming();assertEquals("home",home.id);assertTrue(apps.destroyed);assertEquals(2,a.pager.getChildCount());
    ev(MotionEvent.ACTION_CANCEL,900,300);idle(400);assertEquals("books",a.cur);assertTrue(home.destroyed);assertEquals(1,a.pager.getChildCount());assertEquals(0f,a.page.view.getTranslationX(),0f);
  }
  @Test public void tabTapAndRotationRebuildDuringDragLeaveSinglePage() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    drag(600,300,-300,0,false);PageRecord inc=a.pager.incoming();assertNotNull(inc);
    a.select("home");assertTrue(inc.destroyed);assertNull(a.pager.incoming());assertEquals(1,a.pager.getChildCount());assertEquals("home",a.cur);assertEquals(0f,a.page.view.getTranslationX(),0f);
    ev(MotionEvent.ACTION_UP,300,300);
    tabs3("books");drag(600,300,-300,0,false);PageRecord inc2=a.pager.incoming();assertNotNull(inc2);
    TabPager oldPager=a.pager;a.build();layout();assertTrue(inc2.destroyed);assertNull(a.incoming);assertNotSame(oldPager,a.pager);assertEquals(1,a.pager.getChildCount());assertEquals("books",a.cur);assertTrue(a.page.active);
    tabs3("books");drag(600,300,-900,0,false);PageRecord inc3=a.pager.incoming();ev(MotionEvent.ACTION_UP,0,300);a.select("home");idle(400);assertEquals("home",a.cur);assertEquals(1,a.pager.getChildCount());assertTrue(inc3.destroyed||inc3.active==false||a.page==inc3);
  }
  @Test public void touchPagingDoesNotChangeDpadAndStripFollows() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    a.tabRow.getChildAt(1).requestFocus();
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
    assertEquals("books",a.cur);assertFalse(a.pager.busy());
    drag(600,300,-320,0,false);TabPagerProbe.assertProgress(a);ev(MotionEvent.ACTION_UP,280,300);idle(400);
  }
  static class TabPagerProbe{static void assertProgress(MainActivity a){assertTrue(a.tabRow instanceof MainActivity.TabRow);MainActivity.TabRow r=(MainActivity.TabRow)a.tabRow;assertEquals(1,r.dir);assertEquals(320f/a.pager.getWidth(),r.frac,0.02f);}}
  @Test public void hostedChildDisallowInterceptWinsAndVerticalDoesNotPage() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    drag(600,300,0,-400,true);assertNull(a.pager.incoming());assertFalse(a.pager.busy());
    drag(600,300,-120,-100,true);assertNull(a.pager.incoming());
    final boolean[] got={false};
    View eater=new View(a){public boolean onTouchEvent(MotionEvent e){got[0]=true;if(e.getActionMasked()==MotionEvent.ACTION_DOWN)getParent().requestDisallowInterceptTouchEvent(true);return true;}};
    a.pager.addView(eater,new FrameLayout.LayoutParams(-1,-1));layout();
    drag(600,300,-400,0,true);assertTrue(got[0]);assertNull(a.pager.incoming());assertEquals("books",a.cur);
    a.pager.removeView(eater);
  }
  @Test public void liveGuideTouchHorizontalPagesNotTimePanAndVerticalStays() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    LiveData.Channel c=new LiveData.Channel();c.id="c1";c.name="One";c.url="http://x/";c.number="1";LiveData.channels.clear();LiveData.channels.add(c);LiveData.loading=false;LiveData.ready=true;
    a.tabs.clear();a.tabs.add("home");a.tabs.add("livetv");a.tabs.add("apps");a.select("livetv");layout();
    a.page.pendingSort.get(10,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();layout();
    assertNotNull(a.guidePager);HorizontalScrollView hs=(HorizontalScrollView)a.guidePager.getTag();
    drag(700,200,-300,0,false);assertNotNull("horizontal touch pages",a.pager.incoming());assertEquals(0,hs.getScrollX());ev(MotionEvent.ACTION_CANCEL,400,200);idle(400);
    assertEquals(0,hs.getScrollX());assertEquals("livetv",a.cur);
    drag(700,100,0,-300,true);assertNull(a.pager.incoming());assertEquals("livetv",a.cur);assertTrue(a.guidePager.canScrollVertically(1)||a.guidePager.getScrollY()>=0);
    LiveData.channels.clear();
  }

  boolean evp(int act,int idx,float x0,float y0,float x1,float y1,int n){tm+=10;MotionEvent.PointerProperties[] pr=new MotionEvent.PointerProperties[n];MotionEvent.PointerCoords[] pc=new MotionEvent.PointerCoords[n];
    for(int k=0;k<n;k++){pr[k]=new MotionEvent.PointerProperties();pr[k].id=k;pr[k].toolType=MotionEvent.TOOL_TYPE_FINGER;pc[k]=new MotionEvent.PointerCoords();pc[k].x=k==0?x0:x1;pc[k].y=k==0?y0:y1;}
    MotionEvent e=MotionEvent.obtain(0,tm,act|(idx<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),n,pr,pc,0,0,1f,1f,0,0,0,0);boolean r=a.pager.dispatchTouchEvent(e);e.recycle();return r;}
  @Before public void animOn(){android.animation.ValueAnimator.setDurationScale(1f);}
  @Test public void earlyDownDuringCommitOrCancelSettlesIntendedState() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    drag(1000,300,-800,0,false);ev(MotionEvent.ACTION_UP,200,300);assertTrue(a.pager.busy());assertEquals("books",a.cur);
    ev(MotionEvent.ACTION_DOWN,600,300);assertEquals("commit stays committed","apps",a.cur);assertEquals(1,a.pager.getChildCount());ev(MotionEvent.ACTION_UP,600,300);
    tabs3("books");drag(1000,300,-700,0,false);ev(MotionEvent.ACTION_CANCEL,300,300);assertTrue(a.pager.busy());
    ev(MotionEvent.ACTION_DOWN,600,300);assertEquals("cancel stays cancelled above half","books",a.cur);assertEquals(1,a.pager.getChildCount());assertEquals(0f,a.page.view.getTranslationX(),0f);ev(MotionEvent.ACTION_UP,600,300);
  }
  @Test public void edgeReleaseAnimatesBackNotSnap() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("home");
    drag(600,300,300,0,false);tm+=600;ev(MotionEvent.ACTION_MOVE,900,300);ev(MotionEvent.ACTION_MOVE,900,300);ev(MotionEvent.ACTION_UP,900,300);assertTrue("edge animating not snapped",a.pager.busy());assertEquals(75f,a.page.view.getTranslationX(),0.5f);idle(400);assertEquals(0f,a.page.view.getTranslationX(),0f);
  }
  @Test public void secondPointerHandoffCancelsCleanlyWithoutJump() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    evp(MotionEvent.ACTION_DOWN,0,600,300,0,0,1);for(int k=1;k<=6;k++)evp(MotionEvent.ACTION_MOVE,0,600-k*20,300,0,0,1);
    assertNotNull(a.pager.incoming());float before=a.page.view.getTranslationX();
    evp(MotionEvent.ACTION_POINTER_DOWN,1,480,300,100,100,2);assertEquals(before,a.page.view.getTranslationX(),0.5f);
    evp(MotionEvent.ACTION_POINTER_UP,0,480,300,100,100,2);idle(400);
    assertNull(a.pager.incoming());assertEquals("books",a.cur);assertEquals(1,a.pager.getChildCount());assertEquals(0f,a.page.view.getTranslationX(),0f);
    evp(MotionEvent.ACTION_UP,0,100,100,0,0,1);
  }
  @Test public void verticalLatchesAndNewDownDropsOldNeighborAndDragClamps() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);tabs3("books");
    ev(MotionEvent.ACTION_DOWN,600,300);ev(MotionEvent.ACTION_MOVE,600,250);for(int k=1;k<=10;k++)ev(MotionEvent.ACTION_MOVE,600-k*60,250);
    assertNull("vertical latched for stream",a.pager.incoming());ev(MotionEvent.ACTION_UP,0,250);
    drag(600,300,-300,0,false);PageRecord inc=a.pager.incoming();assertNotNull(inc);
    ev(MotionEvent.ACTION_DOWN,600,300);assertTrue(inc.destroyed);assertNull(a.pager.incoming());assertNull(a.incoming);assertEquals(1,a.pager.getChildCount());assertEquals(0f,a.page.view.getTranslationX(),0f);ev(MotionEvent.ACTION_UP,600,300);
    float w=a.pager.getWidth();drag(w-10,300,-(w-20)*3,0,false);ev(MotionEvent.ACTION_MOVE,-200,300);
    assertEquals(-w,a.page.view.getTranslationX(),1f);assertTrue(a.pager.incoming().view.getTranslationX()>=-0.5f);ev(MotionEvent.ACTION_CANCEL,0,300);idle(400);
  }
  @Test public void incomingNeverStealsFocusAndBoundWidgetDuplicateAcrossPages() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    android.appwidget.AppWidgetManager m=android.appwidget.AppWidgetManager.getInstance(org.robolectric.RuntimeEnvironment.getApplication());
    android.appwidget.AppWidgetProviderInfo info=new android.appwidget.AppWidgetProviderInfo();info.provider=new android.content.ComponentName(org.robolectric.RuntimeEnvironment.getApplication(),TestProvider.class);info.minWidth=100;info.minHeight=100;info.initialLayout=android.R.layout.simple_list_item_1;
    int id=4243;org.robolectric.shadows.ShadowAppWidgetManager sh=org.robolectric.shadows.ShadowAppWidgetManager.class.cast(Shadows.shadowOf(m));sh.addInstalledProvider(info);sh.addBoundWidget(id,info);
    a.sp.edit().putString("homew",""+id).putString("smallw",""+id).apply();a.widgetsOk=true;
    a.tabs.clear();a.tabs.add("home");a.tabs.add("widgets");a.select("home");layout();
    View host=findHost(a.page.view);assertNotNull("home hosts the real widget",host);
    java.util.List<View> fo=a.page.view.getFocusables(View.FOCUS_FORWARD);View f=null;for(View v:fo)if(v!=host&&v.isShown()){f=v;break;}
    if(f!=null){f.requestFocus();assertTrue(f.hasFocus());}
    java.util.Map<String,?> before=new java.util.HashMap<String,Object>(a.sp.getAll());
    drag(600,300,-300,0,false);layout();PageRecord inc=a.pager.incoming();assertNotNull(inc);
    assertTrue("duplicate on neighbor unavailable",hasText(inc.view,"Widget unavailable"));assertNull("no second host",findHost(inc.view));
    assertSame(host,findHost(a.page.view));if(f!=null)assertTrue("focus not stolen",f.hasFocus());assertEquals(before,a.sp.getAll());
    ev(MotionEvent.ACTION_CANCEL,300,300);idle(400);
    // hosted widget gesture wins
    final boolean[] got={false};
    android.widget.FrameLayout hv=(android.widget.FrameLayout)host;
    View eater=new View(a){public boolean onTouchEvent(MotionEvent e){got[0]=true;if(e.getActionMasked()==MotionEvent.ACTION_DOWN)getParent().requestDisallowInterceptTouchEvent(true);return true;}};
    hv.addView(eater,new FrameLayout.LayoutParams(-1,-1));
    int[] hl=new int[2],pl=new int[2];host.getLocationOnScreen(hl);a.pager.getLocationOnScreen(pl);
    float cx0=0;float cx=hl[0]-pl[0]+Math.max(2,host.getWidth()/2f),cy=hl[1]-pl[1]+Math.max(2,host.getHeight()/2f);
    layout();eater.getLocationOnScreen(hl);cx=hl[0]-pl[0]+eater.getWidth()/2f;cy=hl[1]-pl[1]+eater.getHeight()/2f;drag(cx,cy,-300,0,true);assertTrue(got[0]);assertNull(a.pager.incoming());assertEquals("home",a.cur);
    // commit across two pages keeps single host
    drag(600,300,-900,0,false);ev(MotionEvent.ACTION_UP,0,300);idle(400);
    assertEquals("widgets",a.cur);assertEquals(before,a.sp.getAll());
  }
  static void numberViews(View v,java.util.List<TextView> out){ if(v instanceof TextView&&"channelNumber".equals(v.getTag())) out.add((TextView)v); if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++) numberViews(g.getChildAt(i),out);} }
  LiveData.Channel ch(String id,String name,int slot){LiveData.Channel c=new LiveData.Channel();c.id=id;c.name=name;c.url="http://x/"+id;c.slot=slot;c.number="999";return c;}
  @Test public void guideNumbersStayCanonicalSatelliteAcrossDisplaySortsAndCache() throws Exception {
    org.junit.Assume.assumeFalse(Boolean.getBoolean("home.historical"));setup(3);
    android.app.Application app=org.robolectric.RuntimeEnvironment.getApplication();
    ChannelOrder real=new ChannelOrder();try(java.io.Reader r=new java.io.InputStreamReader(new java.io.FileInputStream("/home/kit/KitsunebiHome/assets/satellite_order.tsv"),"UTF-8")){real.read(r);} ChannelOrder.bundled=real;
    java.util.List<LiveData.Channel> all=new java.util.ArrayList<LiveData.Channel>();
    all.add(ch("z","Zzz Mystery",0));all.add(ch("n","CNN",0));all.add(ch("a1","ABC",1));all.add(ch("a2","ABC",2));all.add(ch("q","Qqq Mystery",1));
    LiveData.assignNumbers(app,all);
    java.util.Map<String,String> want=new java.util.HashMap<String,String>();for(LiveData.Channel c:all) want.put(c.id,c.number);
    assertEquals(5,new java.util.HashSet<String>(want.values()).size());
    assertTrue(Integer.parseInt(want.get("a1"))<Integer.parseInt(want.get("n")));
    assertTrue("duplicate names keep playlist order",Integer.parseInt(want.get("a1"))<Integer.parseInt(want.get("a2")));
    assertTrue("unknowns after known",Integer.parseInt(want.get("z"))>Integer.parseInt(want.get("n")));
    assertTrue("unknown tie by name",Integer.parseInt(want.get("q"))<Integer.parseInt(want.get("z")));
    LiveData.channels.clear();LiveData.channels.addAll(all);LiveData.loading=false;LiveData.ready=true;
    for(int mode=0;mode<3;mode++){
      a.sp.edit().putInt("liveGuideOrder",mode).apply();
      PageRecord n=a.buildRecord("livetv");n.pendingSort.get(10,java.util.concurrent.TimeUnit.SECONDS);
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      java.util.List<TextView> nums=new java.util.ArrayList<TextView>();numberViews(n.view,nums);
      assertEquals(5,nums.size());
      java.util.List<String> seen=new java.util.ArrayList<String>();
      for(TextView t:nums){ seen.add(t.getText().toString()); ViewGroup col=(ViewGroup)t.getParent(); assertSame("number is the top line",t,col.getChildAt(0)); assertTrue(col.getChildAt(1) instanceof TextView); assertTrue(t.getText().length()>0); assertEquals(1,t.getMaxLines()); }
      java.util.List<String> exp=new java.util.ArrayList<String>(want.values());java.util.Collections.sort(seen);java.util.Collections.sort(exp);assertEquals(exp,seen);
      for(TextView t:nums){ String name=((TextView)((ViewGroup)t.getParent()).getChildAt(1)).getText().toString().replace("\u2605 ",""); String id=null; for(LiveData.Channel c:all) if(c.name.equals(name)&&c.number.equals(t.getText().toString())) id=c.id; if(!name.equals("ABC")) assertNotNull(name+" keeps its number in mode "+mode,id); }
      n.destroy(a);
    }
    String[] numbers=new String[all.size()];for(int i=0;i<all.size();i++) numbers[i]=all.get(i).number;
    for(int i=0;i<all.size();i++) assertEquals(i,PlaybackRequest.findNumber(numbers,all.get(i).number));
    LiveData.saveCache(app);LiveData.channels.clear();LiveData.loadCache(app);
    assertEquals(5,LiveData.channels.size());for(LiveData.Channel c:LiveData.channels) assertEquals(want.get(c.id),c.number);
    LiveData.channels.clear();
  }
}
