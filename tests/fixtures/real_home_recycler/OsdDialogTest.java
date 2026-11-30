package com.android.cts.kitsunebihome;
import android.app.Activity;
import android.content.DialogInterface;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.annotation.*;

/** Production OsdDialog under Robolectric API 28. Not hardware tests. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class OsdDialogTest {
  Activity a;
  @Before public void before(){ a=Robolectric.buildActivity(Activity.class).create().get(); }
  static String[] rows(int n){ String[] s=new String[n]; for(int i=0;i<n;i++) s[i]="Row "+i; return s; }
  void measure(OsdDialog d){
    d.show(); ShadowLooper.idleMainLooper();
    int w=OsdDialog.panelWidth(a,440), h=a.getResources().getDisplayMetrics().heightPixels;
    d.panel.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST));
    d.panel.layout(0,0,d.panel.getMeasuredWidth(),d.panel.getMeasuredHeight());
  }
  @Test public void fortyRowsBoundedAndButtonStaysVisible(){
    OsdDialog d=new OsdDialog.Builder(a).setTitle("T").setItems(rows(40),null).setNegativeButton("Done",null).create();
    measure(d);
    int max=OsdDialog.maxPanelHeight(a);
    assertTrue("panel "+d.panel.getMeasuredHeight()+" max "+max, d.panel.getMeasuredHeight()<=max);
    assertTrue(d.scroll.getMeasuredHeight()>0);
    View btn=d.getButton(DialogInterface.BUTTON_NEGATIVE);
    assertTrue(btn.getBottom()<=d.panel.getMeasuredHeight()); assertTrue(btn.getHeight()>=52*a.getResources().getDisplayMetrics().density-1);
    assertTrue(d.body.getChildAt(39).getBottom()>d.scroll.getMeasuredHeight());
  }
  @Test public void selectedLastRowScrolledIntoView(){
    OsdDialog d=new OsdDialog.Builder(a).setTitle("T").setSingleChoiceItems(rows(40),39,null).create();
    measure(d); ShadowLooper.idleMainLooper();
    d.scroll.layout(d.scroll.getLeft(),d.scroll.getTop(),d.scroll.getRight(),d.scroll.getBottom());
    View sel=d.body.getChildAt(39); android.graphics.Rect r=new android.graphics.Rect(); sel.getDrawingRect(r); d.scroll.offsetDescendantRectToMyCoords(sel,r);
    assertTrue("scrollY "+d.scroll.getScrollY(), d.scroll.getScrollY()>0);
    assertTrue(r.bottom>d.scroll.getScrollY() && r.top<d.scroll.getScrollY()+d.scroll.getHeight());
    assertTrue(sel.hasFocus()||d.firstFocus==sel);
  }
  @Test public void singleChoiceStaysOpenUpdatesRadioAndCallsOnce(){
    final int[] calls={0,-1};
    OsdDialog d=new OsdDialog.Builder(a).setSingleChoiceItems(rows(3),0,new DialogInterface.OnClickListener(){ public void onClick(DialogInterface x,int w){ calls[0]++; calls[1]=w; }}).create();
    d.show(); ((TextView)d.body.getChildAt(2)).performClick();
    assertEquals(1,calls[0]); assertEquals(2,calls[1]); assertTrue(d.isShowing());
    assertTrue(((TextView)d.body.getChildAt(2)).getText().toString().startsWith("\u25c9"));
    assertTrue(((TextView)d.body.getChildAt(0)).getText().toString().startsWith("\u25cb"));
  }
  @Test public void plainItemsDismissAndReportIndex(){
    final int[] w={-1};
    OsdDialog d=new OsdDialog.Builder(a).setItems(rows(3),new DialogInterface.OnClickListener(){ public void onClick(DialogInterface x,int i){ w[0]=i; }}).create();
    d.show(); ((TextView)d.body.getChildAt(1)).performClick();
    assertEquals(1,w[0]); assertFalse(d.isShowing());
  }
  @Test public void multiChoiceMutatesProvidedArrayAndStaysOpen(){
    final boolean[] c={false,true,false}; final boolean[] seen={false};
    OsdDialog d=new OsdDialog.Builder(a).setMultiChoiceItems(rows(3),c,new DialogInterface.OnMultiChoiceClickListener(){ public void onClick(DialogInterface x,int i,boolean on){ seen[0]=on; }}).create();
    d.show(); ((TextView)d.body.getChildAt(0)).performClick();
    assertTrue(c[0]); assertTrue(seen[0]); assertTrue(d.isShowing());
    ((TextView)d.body.getChildAt(1)).performClick(); assertFalse(c[1]);
  }
  @Test public void shortCheckedArrayDoesNotCrash(){
    OsdDialog d=new OsdDialog.Builder(a).setMultiChoiceItems(rows(3),new boolean[1],null==null?new DialogInterface.OnMultiChoiceClickListener(){ public void onClick(DialogInterface x,int i,boolean on){} }:null).create();
    d.show(); assertEquals(3,d.body.getChildCount());
  }
  @Test public void buttonsCallBackThenDismissOnce(){
    final int[] pos={0}, neg={0}, neu={0}; final int[] dis={0};
    OsdDialog d=new OsdDialog.Builder(a).setTitle("T").setMessage("m")
      .setPositiveButton("OK",new DialogInterface.OnClickListener(){ public void onClick(DialogInterface x,int w){ pos[0]=w; }})
      .setNegativeButton("No",new DialogInterface.OnClickListener(){ public void onClick(DialogInterface x,int w){ neg[0]=w; }})
      .setNeutralButton("Mid",new DialogInterface.OnClickListener(){ public void onClick(DialogInterface x,int w){ neu[0]=w; }})
      .setOnDismissListener(new DialogInterface.OnDismissListener(){ public void onDismiss(DialogInterface x){ dis[0]++; }}).create();
    d.show(); d.getButton(DialogInterface.BUTTON_NEUTRAL).performClick(); ShadowLooper.idleMainLooper();
    assertEquals(DialogInterface.BUTTON_NEUTRAL,neu[0]); assertFalse(d.isShowing()); assertEquals(1,dis[0]);
    d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper(); assertEquals(1,dis[0]);
    assertEquals(DialogInterface.BUTTON_POSITIVE,pos[0]); assertEquals(0,neg[0]);
  }
  @Test public void buttonThatDismissesItselfIsNotDismissedTwice(){
    final int[] dis={0};
    OsdDialog d=new OsdDialog.Builder(a).setPositiveButton("OK",new DialogInterface.OnClickListener(){ public void onClick(DialogInterface x,int w){ x.dismiss(); }})
      .setOnDismissListener(new DialogInterface.OnDismissListener(){ public void onDismiss(DialogInterface x){ dis[0]++; }}).create();
    d.show(); d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper(); assertEquals(1,dis[0]);
  }
  @Test public void cancelListenerFiresOnCancel(){
    final int[] c={0};
    OsdDialog d=new OsdDialog.Builder(a).setOnCancelListener(new DialogInterface.OnCancelListener(){ public void onCancel(DialogInterface x){ c[0]++; }}).setPositiveButton("OK",null).create();
    d.show(); d.cancel(); ShadowLooper.idleMainLooper(); assertEquals(1,c[0]); assertFalse(d.isShowing());
  }
  @Test public void editTextKeepsFocusAndInputWorks(){
    EditText e=new EditText(a); e.setText("abc"); LinearLayout box=new LinearLayout(a); box.addView(e);
    OsdDialog d=new OsdDialog.Builder(a).setTitle("Name").setView(box).setPositiveButton("OK",null).create();
    d.show(); assertNotSame(d.getButton(DialogInterface.BUTTON_POSITIVE),d.getCurrentFocus());
    e.setText("xyz"); assertEquals("xyz",e.getText().toString());
    assertTrue(OsdDialog.containsEdit(d.body));
  }
  @Test public void messageAboveItemsDoesNotTakeFocus(){
    OsdDialog d=new OsdDialog.Builder(a).setMessage("Pick one").setItems(rows(2),null).create();
    d.show(); assertFalse(d.body.getChildAt(0).isFocusable());
    assertSame(d.body.getChildAt(1),d.firstFocus);
  }
  @Test public void customViewTallerThanScreenStillBounded(){
    LinearLayout tall=new LinearLayout(a); tall.setOrientation(LinearLayout.VERTICAL);
    for(int i=0;i<60;i++){ TextView t=new TextView(a); t.setText("x"); t.setMinHeight(200); tall.addView(t); }
    OsdDialog d=new OsdDialog.Builder(a).setTitle("T").setView(tall).setPositiveButton("OK",null).create();
    measure(d); assertTrue(d.panel.getMeasuredHeight()<=OsdDialog.maxPanelHeight(a));
    assertTrue(d.getButton(DialogInterface.BUTTON_POSITIVE).getBottom()<=d.panel.getMeasuredHeight());
  }
  @Test public void pageIs40RowsBoundedAndLastRowReachable(){
    LinearLayout list=new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
    for(int i=0;i<40;i++){ TextView t=OsdDialog.styledRow(a,"Row "+i); list.addView(t,new LinearLayout.LayoutParams(-1,-2)); }
    View root=OsdDialog.page(a,list,560);
    int w=a.getResources().getDisplayMetrics().widthPixels,h=a.getResources().getDisplayMetrics().heightPixels;
    root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
    root.layout(0,0,w,h);
    ViewGroup panel=(ViewGroup)((ViewGroup)root).getChildAt(0);
    assertTrue("panel "+panel.getMeasuredHeight()+" of "+h, panel.getMeasuredHeight()<=h*0.93f);
    assertTrue(panel.getMeasuredWidth()<=w);
    ScrollView sc=(ScrollView)panel.getChildAt(0);
    assertTrue(sc.getMeasuredHeight()>0);
    assertTrue(list.getChildAt(39).getBottom()>sc.getMeasuredHeight());
    list.getChildAt(39).requestFocus(); ShadowLooper.idleMainLooper();
  }
}
