package com.android.cts.kitsunebihome;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.TextView;
import java.util.IdentityHashMap;

/** Two fixed columns inside the already inset safe-height host. No scroll or post-layout resize. */
final class SideDockColumns extends ViewGroup {
  final GridLayout first, second;
  final int rows;
  final boolean right;
  float fitScale = 1f;
  // Keep slot width/height fitting independent of the animated revealed extent.
  int columnWidth, revealWidth;
  private final IdentityHashMap<View, Metrics> originals = new IdentityHashMap<>();
  SideDockColumns(Context context, GridLayout first, GridLayout second, int rows, boolean right) {
    super(context); this.first=first;this.second=second;this.rows=rows;this.right=right;
    addView(first);addView(second);
  }
  private static final class Metrics {
    final int width,height,minHeight,textMinHeight,l,t,r,b;
    final float text;
    Metrics(View v) {
      ViewGroup.LayoutParams p=v.getLayoutParams();width=p.width;height=p.height;
      minHeight=v.getMinimumHeight();l=v.getPaddingLeft();t=v.getPaddingTop();r=v.getPaddingRight();b=v.getPaddingBottom();
      textMinHeight=v instanceof TextView?((TextView)v).getMinHeight():-1;
      text=v instanceof TextView?((TextView)v).getTextSize():0;
    }
    void apply(View v,float scale) {
      ViewGroup.LayoutParams p=v.getLayoutParams();
      int nextWidth=width>0?Math.round(width*scale):width,nextHeight=height>0?Math.round(height*scale):height;
      if(p.width!=nextWidth||p.height!=nextHeight){p.width=nextWidth;p.height=nextHeight;v.setLayoutParams(p);}
      int minimum=Math.round(minHeight*scale);
      if(v.getMinimumHeight()!=minimum)v.setMinimumHeight(minimum);
      int pl=Math.round(l*scale),pt=Math.round(t*scale),pr=Math.round(r*scale),pb=Math.round(b*scale);
      if(v.getPaddingLeft()!=pl||v.getPaddingTop()!=pt||v.getPaddingRight()!=pr||v.getPaddingBottom()!=pb)v.setPadding(pl,pt,pr,pb);
      if(v instanceof TextView){TextView label=(TextView)v;
        if(textMinHeight>=0 && label.getMinHeight()!=Math.round(textMinHeight*scale))label.setMinHeight(Math.round(textMinHeight*scale));
        if(label.getTextSize()!=text*scale)label.setTextSize(TypedValue.COMPLEX_UNIT_PX,text*scale);
      }
    }
  }
  private void scale(View v,float factor,IdentityHashMap<View,Metrics> live) {
    Metrics m=originals.get(v);if(m==null)m=new Metrics(v);live.put(v,m);m.apply(v,factor);
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)scale(g.getChildAt(i),factor,live);}
  }
  private int natural(int width,float factor) {
    IdentityHashMap<View,Metrics> live=new IdentityHashMap<>();
    int height=0;
    for(GridLayout g:new GridLayout[]{first,second}) {
      for(int i=0;i<g.getChildCount();i++) {
        View v=g.getChildAt(i);scale(v,factor,live);
        // Ignore the previous fitted slot height while measuring intrinsic content.
        v.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
        height=Math.max(height,v.getMeasuredHeight());
      }
    }
    originals.clear();originals.putAll(live);return height;
  }
  @Override protected void onMeasure(int ws,int hs) {
    int width=MeasureSpec.getSize(ws),height=MeasureSpec.getSize(hs),cw=columnWidth>0?columnWidth:width/2;
    int available=Math.max(0,height-getPaddingTop()-getPaddingBottom());
    int rowHeight=natural(cw,1f);fitScale=1f;
    // Every pass starts from immutable unscaled metrics, including current font-scale pixels.
    // Bounded local remeasurement handles font-metric/pixel rounding without layout callbacks.
    for(int i=0;rowHeight*rows>available && i<16;i++) {
      fitScale*=Math.max(0f,(float)available/(rowHeight*rows))*0.98f;
      rowHeight=natural(cw,fitScale);
    }
    int slotHeight=Math.min(rowHeight,available/rows);
    for(GridLayout g:new GridLayout[]{first,second}) {
      for(int i=0;i<g.getChildCount();i++) {
        GridLayout.LayoutParams p=(GridLayout.LayoutParams)g.getChildAt(i).getLayoutParams();
        if(p.height!=slotHeight||p.width!=cw){p.height=slotHeight;p.width=cw;g.getChildAt(i).setLayoutParams(p);}
      }
      g.measure(MeasureSpec.makeMeasureSpec(cw,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(slotHeight*rows,MeasureSpec.EXACTLY));
    }
    setMeasuredDimension(width,height);
  }
  @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
    int cw=columnWidth>0?columnWidth:getMeasuredWidth()/2, y=getPaddingTop();
    int inner=right?0:getMeasuredWidth()-cw,outer=right?cw:inner-cw;
    first.layout(inner,y,inner+cw,y+first.getMeasuredHeight());
    second.layout(outer,y,outer+cw,y+second.getMeasuredHeight());
  }
}
