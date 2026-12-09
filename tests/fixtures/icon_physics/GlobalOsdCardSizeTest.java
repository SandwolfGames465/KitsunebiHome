package com.android.cts.kitsunebihome;
import android.app.Application;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;

/** Top-level Control Panel card: sized to its entries plus one blank row, not the screen. Native View geometry, API 28. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",qualifiers="w360dp-h640dp-port-xxhdpi")
public class GlobalOsdCardSizeTest {
  Application app;
  @Before public void before(){ app=RuntimeEnvironment.getApplication(); GlobalOsd.dismiss(); OsdDialog.dismissAll(); ShadowSettings.setCanDrawOverlays(true); org.robolectric.Shadows.shadowOf(app).denyPermissions(SecureSettingsAccess.WRITE_SECURE); }
  @After public void after(){ GlobalOsd.dismiss(); OsdDialog.dismissAll(); }
  float d(){ return app.getResources().getDisplayMetrics().density; }
  ViewGroup open(){
    assertTrue(GlobalOsd.open(app));
    ViewGroup p=(ViewGroup)GlobalOsd.panelForTest(); WindowManager.LayoutParams lp=GlobalOsd.paramsForTest();
    p.measure(View.MeasureSpec.makeMeasureSpec(lp.width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(lp.height,View.MeasureSpec.EXACTLY));
    p.layout(0,0,lp.width,lp.height); return p;
  }
  TextView row(View v,String text){
    if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(text))return (TextView)v;
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView t=row(((ViewGroup)v).getChildAt(i),text);if(t!=null)return t;}
    return null;
  }
  int topIn(View v,View root){int y=0;while(v!=root){y+=v.getTop()-(v.getParent() instanceof ScrollView?((ScrollView)v.getParent()).getScrollY():0);v=(View)v.getParent();}return y;}
  int rows(ViewGroup p){ScrollView s=(ScrollView)p.getChildAt(1);return ((ViewGroup)s.getChildAt(0)).getChildCount();}

  @Test public void cardIsNotScreenHeightAndFitsEntriesBlankRowAndClose(){
    ViewGroup p=open(); WindowManager.LayoutParams lp=GlobalOsd.paramsForTest();
    int screen=app.getResources().getDisplayMetrics().heightPixels;
    assertTrue("not near full screen: "+lp.height+"/"+screen,lp.height<GlobalOsd.cardMaxHeight(app));
    assertNotEquals(WindowManager.LayoutParams.MATCH_PARENT,lp.height); assertNotEquals(WindowManager.LayoutParams.WRAP_CONTENT,lp.height);
    int entries=rows(p); assertTrue(entries>=2);
    TextView close=row(p,"Close menu"); ViewGroup body=(ViewGroup)((ScrollView)p.getChildAt(1)).getChildAt(0); TextView last=(TextView)body.getChildAt(entries-1);
    int row=(int)(GlobalOsd.OSD_ROW_DP*d()+0.5f);
    int gap=topIn(close,p)-(topIn(last,p)+last.getHeight());
    int slots=Math.max(entries+GlobalOsd.BLANK_ROWS,GlobalOsd.ACTION_SLOTS+GlobalOsd.BLANK_ROWS);
    assertEquals("space after last entry = remaining slots",(slots-entries)*row,gap,3*d());
    assertEquals("Close sits at the card bottom edge (padding only)",lp.height,close.getBottom()+(int)(12*d()),2);
    int expected=p.getPaddingTop()+p.getPaddingBottom()+row(p,"Control Panel").getHeight()+slots*row+close.getHeight();
    assertEquals(expected,lp.height,3*d());
  }
  @Test public void softmodGrantChangesOnlyRealRowCountNotReservedCardHeight(){
    ViewGroup p=open(); int n=rows(p),h=GlobalOsd.paramsForTest().height;
    assertEquals(LauncherControls.topLevelModel(app).size(),n);assertNull(row(p,"Softmod Settings"));GlobalOsd.dismiss();
    org.robolectric.Shadows.shadowOf(app).grantPermissions(SecureSettingsAccess.WRITE_SECURE);
    ViewGroup granted=open();assertEquals(n+1,rows(granted));assertNotNull(row(granted,"Softmod Settings"));
    assertEquals("permission gating keeps the reserved six-row footprint",h,GlobalOsd.paramsForTest().height);
  }
  @Test public void ceilingIsTheOldFixedSizeSoSmallWindowsClamp(){
    assertEquals(Math.min((int)(560*d()),(int)(app.getResources().getDisplayMetrics().heightPixels*0.85f)),GlobalOsd.cardMaxHeight(app));
    assertTrue(GlobalOsd.paramsForTest()==null);
    assertTrue(GlobalOsd.open(app)); assertTrue(GlobalOsd.paramsForTest().height<=GlobalOsd.cardMaxHeight(app));
    assertEquals(GlobalOsd.cardWidth(app),GlobalOsd.paramsForTest().width);
  }
  @Test @Config(qualifiers="w360dp-h200dp-port-xxhdpi")
  public void tinyWindowClampsToCeiling(){
    assertTrue(GlobalOsd.open(app));
    int max=GlobalOsd.cardMaxHeight(app); assertEquals(max,(int)(app.getResources().getDisplayMetrics().heightPixels*0.85f));
    assertTrue(GlobalOsd.paramsForTest().height<=max);
    ViewGroup p=(ViewGroup)GlobalOsd.panelForTest(); assertNotNull(row(p,"Close menu"));
  }
  @Test public void submenuDialogsKeepTheirOwnSizing(){
    assertTrue(GlobalOsd.open(app)); GlobalOsd.dismiss();
    OsdDialog d=new OsdDialog.Builder(app).setTitle("T").setItems(new CharSequence[]{"a","b"},null).create();
    assertNotNull(d); assertTrue(OsdDialog.panelWidth(app,440)>0);
  }
}
