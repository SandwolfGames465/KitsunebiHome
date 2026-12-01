package com.android.cts.kitsunebihome;

import android.graphics.RectF;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Both rows form one fixed-slot surface. Slots outside the visible two rows are never rewritten by hover. */
final class IconDock extends IconSurface {
  final ViewGroup box;
  final GridLayout first,second;
  final List<View> slots=new ArrayList<View>();
  IconDock(MainActivity a,PageRecord owner,ViewGroup box,GridLayout first,GridLayout second,int columns){
    super(a,owner,IconLayout.DOCK,columns);this.box=box;this.first=first;this.second=second;reload();
  }
  ViewGroup root(){return box;}
  View view(String id){for(View v:slots){Object t=v.getTag();if(t instanceof Binding){IconLayout.Item i=((Binding)t).item;if(i!=null&&i.id.equals(id))return v;}}return null;}
  void reload(){
    if(destroyed)return;
    Map<String,RectF> old=capture();springs.clear();first.removeAllViews();second.removeAllViews();slots.clear();visible.clear();
    List<IconLayout.Item> row=model();
    for(int n=0;n<2*columns;n++){
      final int slot=n,column=n%columns;IconLayout.Item item=n<row.size()?row.get(n):null;
      visible.add(item);View v=create(item,n);v.setAlpha(item!=null&&a.icons().isSource(item.id)?0:1);slots.add(v);
      v.setOnKeyListener((w,k,e)->{
        if(a.icons().busy())return false;
        if(k==KeyEvent.KEYCODE_DPAD_DOWN&&slot<columns){if(e.getAction()==KeyEvent.ACTION_DOWN){a.setDock(true);second.getChildAt(column).requestFocus();}return true;}
        if(k==KeyEvent.KEYCODE_DPAD_UP&&slot>=columns){if(e.getAction()==KeyEvent.ACTION_DOWN){first.getChildAt(column).requestFocus();a.setDock(false);}return true;}
        if(k==KeyEvent.KEYCODE_DPAD_UP&&slot<columns&&owner.favGrid!=null){
          if(e.getAction()==KeyEvent.ACTION_DOWN){int[] p=new int[2];w.getLocationOnScreen(p);owner.favGrid.enterFromBelow(p[0]+w.getWidth()/2f,w);}return true;
        }
        return false;
      });
      GridLayout.LayoutParams lp=new GridLayout.LayoutParams(GridLayout.spec(0),GridLayout.spec(column,1f));lp.width=0;
      (n<columns?first:second).addView(v,lp);
    }
    animateAfter(old);
  }
  void reveal(){
    PerformanceReport.get(a).pulse(PerformanceReport.DOCK, box, 140);
    if(owner.dockAnimator!=null){owner.dockAnimator.cancel();owner.dockAnimator=null;a.dockAnimator=null;}
    owner.dockOpen=true;a.dockOpen=true;second.setVisibility(View.VISIBLE);
    ViewGroup.LayoutParams p=second.getLayoutParams();p.height=ViewGroup.LayoutParams.WRAP_CONTENT;second.setLayoutParams(p);
    // One geometry change before hit testing, never a per-frame height animation.
  }
  @Override void destroy(){super.destroy();slots.clear();}
}
