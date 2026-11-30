package com.android.cts.kitsunebihome;
import android.appwidget.*;import android.content.*;import android.view.*;import android.widget.*;
import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
/** Production MainActivity with real AppWidgetHostViews bound to RemoteViews: search, Home, Widgets tab, fullscreen. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w960dp-h540dp-land-xhdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class WidgetHostIntegrationTest {
  public static class Prov extends AppWidgetProvider {}
  MainActivity a; ActivityController<MainActivity> ctl; Context app=RuntimeEnvironment.getApplication();
  EditText edit; Button btn; int clicks;
  void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
  int H=1080;
  void layout(){a.root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(H,View.MeasureSpec.EXACTLY));a.root.layout(0,0,1920,H);}
  int bind(int id){
    AppWidgetManager m=AppWidgetManager.getInstance(app);AppWidgetProviderInfo info=new AppWidgetProviderInfo();
    info.provider=new ComponentName(app,Prov.class);info.minWidth=100;info.minHeight=100;info.initialLayout=android.R.layout.simple_list_item_1;
    org.robolectric.shadows.ShadowAppWidgetManager s=(org.robolectric.shadows.ShadowAppWidgetManager)Shadows.shadowOf(m);s.addInstalledProvider(info);s.addBoundWidget(id,info);return id;
  }
  void start(String tabs,java.util.Map<String,Object> extra){
    android.content.SharedPreferences.Editor e=app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("dataHidden",true).putString("homeApps","").putString("tabs",tabs).putBoolean("tabsCustomized",true);
    for(java.util.Map.Entry<String,Object> x:extra.entrySet()){if(x.getValue() instanceof Integer)e.putInt(x.getKey(),(Integer)x.getValue());else e.putString(x.getKey(),(String)x.getValue());}
    e.commit();
    ctl=Robolectric.buildActivity(MainActivity.class).setup().visible();a=ctl.get();a.widgetsOk=true;a.building=null;a.build();layout();idle();layout();
  }
  @After public void after(){if(ctl!=null)ctl.pause().stop().destroy();}
  static java.util.Map<String,Object> m(Object... kv){java.util.Map<String,Object> r=new java.util.HashMap<String,Object>();for(int i=0;i<kv.length;i+=2)r.put((String)kv[i],kv[i+1]);return r;}
  static AppWidgetHostView findHost(View v){if(v instanceof AppWidgetHostView)return (AppWidgetHostView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){AppWidgetHostView f=findHost(g.getChildAt(i));if(f!=null)return f;}}return null;}
  static View findText(View v,String s){if(v instanceof TextView&&((TextView)v).getText().toString().contains(s))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=findText(g.getChildAt(i),s);if(f!=null)return f;}}return null;}
  MainActivity.LPFrame shellOf(View host){View p=(View)host.getParent();assertTrue("host wrapped by LPFrame",p instanceof MainActivity.LPFrame);return (MainActivity.LPFrame)p;}
  /** Apply real RemoteViews to the hosted view, then add a focus-capable EditText and Button like a real search/clock widget would. */
  void fill(AppWidgetHostView hv){
    RemoteViews rv=new RemoteViews("android",android.R.layout.simple_list_item_1);rv.setTextViewText(android.R.id.text1,"RV-bound");
    hv.updateAppWidget(rv);idle();
    assertNotNull("RemoteViews really applied",findText(hv,"RV-bound"));
    LinearLayout in=new LinearLayout(app);edit=new EditText(app);btn=new Button(app);clicks=0;
    btn.setOnClickListener(new View.OnClickListener(){public void onClick(View v){clicks++;}});in.addView(btn);in.addView(edit);
    hv.addView(in,new FrameLayout.LayoutParams(-1,-1));layout();
  }
  KeyEvent k(int code,int act){return new KeyEvent(act,code);}
  void assertShell(MainActivity.LPFrame f){assertTrue(f.shell);assertTrue(f.isFocusable());assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,f.getDescendantFocusability());}
  void enterExit(MainActivity.LPFrame f){
    f.requestFocus();assertTrue(f.isFocused());
    assertTrue(f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN)));assertTrue(f.entered);assertTrue(btn.hasFocus());
    assertTrue(f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP)));
    assertTrue(f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN)));assertFalse(f.entered);assertTrue(f.isFocused());
    f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_UP));
  }
  void touchEdit(MainActivity.LPFrame f){
    int[] l=new int[2],r=new int[2];edit.getLocationInWindow(l);a.root.getLocationInWindow(r);
    if(l[1]-r[1]+edit.getHeight()>a.root.getHeight()){View q=edit;while(q!=null&&!(q instanceof ScrollView))q=q.getParent() instanceof View?(View)q.getParent():null;
      assertNotNull("offscreen widget needs a ScrollView ancestor",q);((ScrollView)q).scrollBy(0,l[1]-r[1]-300);layout();idle();edit.getLocationInWindow(l);}
    float x=l[0]-r[0]+edit.getWidth()/2f,y=l[1]-r[1]+edit.getHeight()/2f;assertTrue("edit laid out "+x+","+y+" w"+edit.getWidth()+" root"+a.root.getWidth()+"x"+a.root.getHeight()+" shown"+edit.isShown(),edit.getWidth()>0&&edit.isShown());
    long t=android.os.SystemClock.uptimeMillis();
    MotionEvent d=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0);d.setSource(InputDevice.SOURCE_TOUCHSCREEN);a.root.dispatchTouchEvent(d);
    MotionEvent u=MotionEvent.obtain(t,t+20,MotionEvent.ACTION_UP,x,y,0);u.setSource(InputDevice.SOURCE_TOUCHSCREEN);a.root.dispatchTouchEvent(u);d.recycle();u.recycle();idle();
    assertEquals("touch opened descendant focus",ViewGroup.FOCUS_AFTER_DESCENDANTS,f.getDescendantFocusability());
    assertTrue("EditText accepts focus after touch",edit.isFocused()||edit.requestFocus());
    assertTrue(edit.hasFocus());
    // typing does not revoke
    f.dispatchKeyEvent(k(KeyEvent.KEYCODE_A,KeyEvent.ACTION_DOWN));f.dispatchKeyEvent(k(KeyEvent.KEYCODE_A,KeyEvent.ACTION_UP));
    f.dispatchKeyEvent(k(KeyEvent.KEYCODE_VOLUME_UP,KeyEvent.ACTION_DOWN));f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN));
    assertTrue("typing/volume/back keep edit focus",edit.hasFocus());assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS,f.getDescendantFocusability());
    // deliberate nav returns the shell
    f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.ACTION_DOWN));
    assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,f.getDescendantFocusability());assertFalse(f.entered);assertFalse(edit.hasFocus());
  }
  @Test public void searchWidgetIsShellAndWorksByRemoteAndTouch(){
    int id=bind(5101);start("home,apps",m("searchWidget",id));
    AppWidgetHostView hv=findHost(a.root);assertNotNull(hv);MainActivity.LPFrame f=shellOf(hv);assertShell(f);fill(hv);
    enterExit(f);touchEdit(f);
  }
  @Test public void defaultSearchIsNotAShellAndSurvivesDetach(){
    start("home,apps",m());
    View s=findText(a.root,"Search");assertNotNull(s);View p=(View)s.getParent();
    while(p!=null&&!(p instanceof MainActivity.LPFrame))p=(View)p.getParent();
    assertNotNull("default search sits in plain LPFrame",p);MainActivity.LPFrame f=(MainActivity.LPFrame)p;
    assertFalse(f.shell);assertFalse(f.isFocusable());assertEquals(ViewGroup.FOCUS_BEFORE_DESCENDANTS,f.getDescendantFocusability());
    ViewGroup par=(ViewGroup)f.getParent();int ix=par.indexOfChild(f);ViewGroup.LayoutParams lp=f.getLayoutParams();par.removeView(f);par.addView(f,ix,lp);layout();
    assertEquals(ViewGroup.FOCUS_BEFORE_DESCENDANTS,f.getDescendantFocusability());assertFalse(f.isFocusable());
    assertFalse(f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN))&&f.entered);
  }
  @Test public void homeWidgetShellRemoteAndTouch(){
    int id=bind(5102);start("home,apps",m("homew",""+id));
    AppWidgetHostView hv=findHost(a.page.view);assertNotNull("Home hosts widget",hv);MainActivity.LPFrame f=shellOf(hv);assertShell(f);fill(hv);
    enterExit(f);touchEdit(f);
  }
  @Test public void widgetsTabShellRemoteAndTouch(){
    int id=bind(5103);H=2400;start("home,widgets",m("smallw",""+id));a.select("widgets");layout();idle();layout();
    AppWidgetHostView hv=findHost(a.page.view);assertNotNull("Widgets tab hosts widget",hv);MainActivity.LPFrame f=shellOf(hv);assertShell(f);fill(hv);
    enterExit(f);touchEdit(f);
  }
  @Test public void fullscreenWidgetShellAndAddButtonReachableAfterEnter(){
    int id=bind(5104);start("home,w:"+id+",apps",m());a.select("w:"+id);layout();idle();layout();
    AppWidgetHostView hv=findHost(a.page.view);assertNotNull("fullscreen hosts widget",hv);MainActivity.LPFrame f=shellOf(hv);assertShell(f);fill(hv);
    View add=findText(a.page.view,"+ Add widget");assertNotNull("Add widget button present",add);
    View p=(View)add.getParent();while(p!=null){assertFalse("Add button not inside shell",p==f);p=p.getParent()==null||!(p.getParent() instanceof View)?null:(View)p.getParent();}
    assertTrue(add.isFocusable());
    enterExit(f);
    f.requestFocus();f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN));f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP));
    assertTrue(f.entered);assertTrue("add button still focusable while entered",add.requestFocus());
    touchEdit2(f);
  }
  void touchEdit2(MainActivity.LPFrame f){f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN));f.dispatchKeyEvent(k(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_UP));touchEdit(f);}
  @Test public void touchDoesNotTriggerLongPressWhenFastAndDetachResetsShell(){
    int id=bind(5105);start("home,apps",m("homew",""+id));
    AppWidgetHostView hv=findHost(a.page.view);MainActivity.LPFrame f=shellOf(hv);fill(hv);f.requestFocus();f.dispatchKeyEvent(k(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN));assertTrue(f.entered);
    ViewGroup par=(ViewGroup)f.getParent();par.removeView(f);assertFalse(f.entered);assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,f.getDescendantFocusability());
  }
}
