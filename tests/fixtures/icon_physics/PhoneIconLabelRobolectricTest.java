package com.android.cts.kitsunebihome;
import android.view.View;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="sw320dp-w320dp-h570dp-port-hdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhoneIconLabelRobolectricTest {
 final PhonePortraitGeometryRobolectricTest f=new PhonePortraitGeometryRobolectricTest();
 @Before public void start() throws Exception {f.prepare();f.start();}
 @After public void stop(){f.stop();}
 @Test public void allFourPhoneRoutesUse13_5spWithoutGridPolicyChanges() throws Exception {
  assertEquals(4,PhoneGridRows.from(f.a));f.allRoutes();
  assertEquals(4,PhoneGridRows.from(f.a));assertEquals(4,f.a.homeAppsCols());
 }
 @Test public void recycledGridLabelsStay13_5spWhileDockAndRecentsStay12sp() throws Exception {
  MainActivity a=f.a;
  LinearLayout grid=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);
  assertSame(grid,a.bindGridCell(grid,a.getApplicationInfo(),false));
  assertEquals(13.5f*a.getResources().getDisplayMetrics().scaledDensity,((TextView)grid.getChildAt(1)).getTextSize(),.01);
  assertEquals(a.dp(60),grid.getChildAt(0).getLayoutParams().width);
  LinearLayout recent=(LinearLayout)a.cell(a.getApplicationInfo(),a.dp(84));
  assertFalse(recent instanceof PhonePortraitCell);
  assertEquals(12*a.getResources().getDisplayMetrics().scaledDensity,((TextView)recent.getChildAt(1)).getTextSize(),.01);
  assertEquals(a.dp(48),recent.getChildAt(0).getLayoutParams().width);
  LinearLayout dock=(LinearLayout)a.page.dock.slots.get(0);
  assertEquals(12*a.getResources().getDisplayMetrics().scaledDensity,((TextView)dock.getChildAt(1)).getTextSize(),.01);
  assertEquals(5,a.dockCols());assertEquals(4,a.homeAppsCols());assertEquals(4,PhoneGridRows.from(a));
 }

 @Test public void measuredSamsungLabelSizeIsFontScaledAndNeverShrinksTheIcon() throws Exception {
  MainActivity a=f.a;
  android.util.DisplayMetrics dm=a.getResources().getDisplayMetrics();
  float density=dm.density;
  int[] widths={320,360,393,411};
  for(float scale:new float[]{1f,1.3f}){
   dm.scaledDensity=density*scale;
   LinearLayout cell=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);
   TextView label=(TextView)cell.getChildAt(1);
   assertEquals(13.5f*density*scale,label.getTextSize(),.01);
   for(int w:widths){
    int col=a.dp(w)/4;
    cell.measure(View.MeasureSpec.makeMeasureSpec(col,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    assertEquals("icon "+w+" scale "+scale,a.dp(60),cell.getChildAt(0).getLayoutParams().width);
    assertEquals(a.dp(60),cell.getChildAt(0).getLayoutParams().height);
   }
  }
  dm.scaledDensity=density;
  assertEquals(4,PhoneGridRows.from(a));assertEquals(4,a.homeAppsCols());
 }

 @Test public void boundedRealRowHeightsKeepOrdinaryIconsAndPreserveImpossibleFitFallback() throws Exception {
  MainActivity a=f.a;android.util.DisplayMetrics dm=a.getResources().getDisplayMetrics();
  // px width, px height, dp width, expected rows; same pixel-math fixtures as exactPreviewPixelMathAndNarrowWidthRecovery plus a 360dp phone
  int[][] cases={{480,854,320,4},{720,1280,411,4},{1080,2340,393,6},{1080,2400,360,6}};
  for(int[] c:cases){
   float density=(float)c[0]/c[2];dm.density=density;
   assertEquals(c[3],PhoneGridRows.count(c[0],c[1]));
   for(float scale:new float[]{1f,1.3f}){
    dm.scaledDensity=density*scale;
    LinearLayout cell=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);
    int width=(c[0]-2*a.dp(8))/4,row=(c[1]-a.dp(118)-a.dp(34)-2*a.dp(4))/c[3];
    cell.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(row,View.MeasureSpec.EXACTLY));
    TextView label=(TextView)cell.getChildAt(1);
    assertEquals(13.5f*density*scale,label.getTextSize(),.01);
    int fit=row-cell.getPaddingTop()-cell.getPaddingBottom()-label.getMeasuredHeight();
    int icon=cell.getChildAt(0).getMeasuredHeight();
    assertEquals("expected fallback arithmetic "+c[2]+"dp scale "+scale,Math.min(a.dp(60),Math.min(width-cell.getPaddingLeft()-cell.getPaddingRight(),fit)),icon);
    if(scale==1f)assertEquals("ordinary phone row keeps 60dp icon at "+c[2]+"dp",a.dp(60),icon);
   }
  }
  dm.density=1;dm.scaledDensity=1;
  LinearLayout cell=(LinearLayout)a.bindGridCell(null,a.getApplicationInfo(),false);int row=a.dp(55);
  cell.measure(View.MeasureSpec.makeMeasureSpec(a.dp(76),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(row,View.MeasureSpec.EXACTLY));
  TextView label=(TextView)cell.getChildAt(1);
  assertEquals(row-cell.getPaddingTop()-cell.getPaddingBottom()-label.getMeasuredHeight(),cell.getChildAt(0).getMeasuredHeight());
 }
}
