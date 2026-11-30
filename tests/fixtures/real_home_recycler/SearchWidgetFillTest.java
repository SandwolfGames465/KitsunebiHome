package com.android.cts.kitsunebihome;
import android.app.Activity;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real framework views under Robolectric API 28. Layout mirrors upstream Fenix search_widget_medium.xml (root 192dp x 50dp, gravity center, 50dp icon, text, 48dp mic). Not hardware tests. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class SearchWidgetFillTest {
  Activity a; float dn; FrameLayout host; RelativeLayout root; ImageView icon; TextView text; ImageButton mic;
  int dp(int v){ return Math.round(v*dn); }
  @Before public void before(){
    a=Robolectric.buildActivity(Activity.class).create().get(); dn=a.getResources().getDisplayMetrics().density;
    host=new FrameLayout(a); host.setPadding(0,0,0,0);
    root=new RelativeLayout(a); root.setPadding(0,0,0,0);
    FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(dp(192),dp(50)); rp.gravity=Gravity.CENTER;
    host.addView(root,rp);
    icon=new ImageView(a); icon.setId(101);
    RelativeLayout.LayoutParams ip=new RelativeLayout.LayoutParams(dp(50),dp(50)); ip.addRule(RelativeLayout.ALIGN_PARENT_START); root.addView(icon,ip);
    mic=new ImageButton(a); mic.setId(103);
    RelativeLayout.LayoutParams mp=new RelativeLayout.LayoutParams(dp(48),dp(48)); mp.addRule(RelativeLayout.ALIGN_PARENT_END); mp.addRule(RelativeLayout.CENTER_VERTICAL); mp.setMarginEnd(dp(1)); root.addView(mic,mp);
    text=new TextView(a); text.setId(102);
    RelativeLayout.LayoutParams tp=new RelativeLayout.LayoutParams(-1,-1); tp.setMarginStart(dp(9)); tp.addRule(RelativeLayout.END_OF,101); tp.addRule(RelativeLayout.ALIGN_END,103); root.addView(text,tp);
  }
  void layout(int wDp){ int w=dp(wDp),h=dp(48); host.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)); host.layout(0,0,w,h); }
  @Test public void upstreamRootIsCenteredBeforeFix(){
    layout(320); assertEquals(dp(192),root.getWidth()); assertEquals((dp(320)-dp(192))/2,root.getLeft());
  }
  @Test public void fillMakesWholePillCoverSlot(){
    layout(320); assertTrue(SearchWidgetFill.fill(host)); layout(320);
    assertEquals(0,root.getLeft()); assertEquals(dp(320),root.getRight()); assertEquals(0,root.getTop()); assertEquals(dp(48),root.getBottom());
  }
  @Test public void iconKeepsSizeAndTargetsStayInsideRoot(){
    layout(320); SearchWidgetFill.fill(host); layout(320);
    assertEquals(dp(50),icon.getWidth()); assertEquals(dp(48),icon.getHeight()); // 50dp icon is clamped by the 48dp slot, not shrunk by the fill assertEquals(0,icon.getLeft());
    assertEquals(dp(48),mic.getWidth()); assertEquals(dp(320)-dp(1),mic.getRight());
    assertEquals(mic.getRight(),text.getRight()); assertEquals(dp(50)+dp(9),text.getLeft());
  }
  @Test public void rootPaddingIsNotStripped(){
    root.setPadding(dp(7),dp(3),dp(5),dp(2)); layout(320); SearchWidgetFill.fill(host);
    assertEquals(dp(7),root.getPaddingLeft()); assertEquals(dp(3),root.getPaddingTop()); assertEquals(dp(5),root.getPaddingRight()); assertEquals(dp(2),root.getPaddingBottom());
  }
  @Test public void fillIsIdempotentSoLayoutCallbackNeverLoops(){
    layout(320); assertTrue(SearchWidgetFill.fill(host)); assertFalse(SearchWidgetFill.fill(host)); assertFalse(SearchWidgetFill.fill(host));
  }
  @Test public void reappliedRemoteViewsRootIsFilledAgain(){
    layout(320); SearchWidgetFill.fill(host); host.removeAllViews();
    root=new RelativeLayout(a); FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(dp(192),dp(50)); rp.gravity=Gravity.CENTER; rp.setMargins(dp(4),0,dp(4),0); host.addView(root,rp);
    assertTrue(SearchWidgetFill.fill(host)); layout(320); assertEquals(0,root.getLeft()); assertEquals(dp(320),root.getWidth());
  }
  @Test public void emptyHostIsNoop(){ assertFalse(SearchWidgetFill.fill(new FrameLayout(a))); }
}
