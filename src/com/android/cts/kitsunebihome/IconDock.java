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
  /** Landscape side dock: saved order runs top to bottom (row 1 slots, then row 2), one slot per line. */
  final boolean vertical;
  IconDock(MainActivity a,PageRecord owner,ViewGroup box,GridLayout first,GridLayout second,int columns,boolean vertical){
    super(a,owner,IconLayout.DOCK,columns);this.box=box;this.first=first;this.second=second;this.vertical=vertical;reload();
  }
  /** Edge auto-scroll while dragging an icon along an overflowing side dock. */
  @Override void scroll(float screenY){
    if(!vertical||owner.dockScroll==null)return;
    RectF b=visual(owner.dockScroll);int edge=a.dp(40);
    int dy=screenY<b.top+edge?-a.dp(12):screenY>b.bottom-edge?a.dp(12):0;
    if(dy!=0)owner.dockScroll.scrollBy(0,dy);
  }
  private View focusable(int from,int step){
    for(int i=from;i>=0&&i<slots.size();i+=step)if(slots.get(i).isFocusable()&&slots.get(i).getVisibility()==View.VISIBLE)return slots.get(i);
    return null;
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
        if(vertical){
          // Explicit saved-order mapping: Up/Down walk the stack (scroll follows focus), edges stay put, Left/Right use normal traversal into content.
          boolean toGrid=k==(a.dockRight()?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
          boolean away=k==(a.dockRight()?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT);
          if(toGrid||away){if(e.getAction()==KeyEvent.ACTION_DOWN&&toGrid){View g=a.gridNear(owner,w);if(g==null||!g.requestFocus())leaveUp(w);}return true;}
          if(k!=KeyEvent.KEYCODE_DPAD_UP&&k!=KeyEvent.KEYCODE_DPAD_DOWN)return false;
          if(e.getAction()==KeyEvent.ACTION_DOWN){View t=focusable(k==KeyEvent.KEYCODE_DPAD_UP?slot-1:slot+1,k==KeyEvent.KEYCODE_DPAD_UP?-1:1);if(t!=null)t.requestFocus();}
          return true;
        }
        if(k==KeyEvent.KEYCODE_DPAD_DOWN&&slot<columns){if(e.getAction()==KeyEvent.ACTION_DOWN){a.setDock(true);second.getChildAt(column).requestFocus();}return true;}
        if(k==KeyEvent.KEYCODE_DPAD_UP&&slot>=columns){if(e.getAction()==KeyEvent.ACTION_DOWN){first.getChildAt(column).requestFocus();a.setDock(false);}return true;}
        if(k==KeyEvent.KEYCODE_DPAD_UP&&slot<columns&&owner.favGrid!=null){
          if(e.getAction()==KeyEvent.ACTION_DOWN){int[] p=new int[2];w.getLocationOnScreen(p);if(!owner.favGrid.enterFromBelow(p[0]+w.getWidth()/2f,w))leaveUp(w);}return true;
        }
        return false;
      });
      GridLayout.LayoutParams lp=vertical?new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED),GridLayout.spec(0,1f)):new GridLayout.LayoutParams(GridLayout.spec(0),GridLayout.spec(column,1f));
      lp.width=vertical?ViewGroup.LayoutParams.MATCH_PARENT:0;if(vertical)lp.height=ViewGroup.LayoutParams.WRAP_CONTENT;
      (n<columns?first:second).addView(v,lp);
    }
    animateAfter(old);
  }
  void reveal(){
    LauncherProbe.get(a).pulse(LauncherProbe.DOCK, box, 140);
    if(owner.dockAnimator!=null){owner.dockAnimator.cancel();owner.dockAnimator=null;a.dockAnimator=null;}
    owner.dockOpen=true;a.dockOpen=true;second.setVisibility(View.VISIBLE);
    ViewGroup.LayoutParams p=second.getLayoutParams();p.height=ViewGroup.LayoutParams.WRAP_CONTENT;second.setLayoutParams(p);
    // One geometry change before hit testing, never a per-frame height animation.
  }
  @Override void destroy(){super.destroy();slots.clear();}
  /** True when v is this dock or lives inside it, so a fallback can never land back in the dock. */
  private boolean inDock(View v){if(v==box)return true;for(android.view.ViewParent p=v.getParent();p!=null;p=p.getParent())if(p==box)return true;return false;}
  /** Bounded escape from the dock: one focus search, else the nearest shown tab label. Never lands back in the dock. */
  void leaveUp(View w){
    View up=w.focusSearch(View.FOCUS_UP);
    if(up!=null&&up!=w&&up.isShown()&&up.isEnabled()&&up.isFocusable()&&!inDock(up)&&up.requestFocus())return;
    ViewGroup tabs=a.tabRow;if(tabs==null)return;
    int[] wl=new int[2];w.getLocationOnScreen(wl);float x=wl[0]+w.getWidth()/2f,best=Float.MAX_VALUE;View pick=null;
    for(int i=0;i<tabs.getChildCount();i++){View c=tabs.getChildAt(i);if(!c.isShown()||!c.isFocusable()||!c.isEnabled())continue;int[] l=new int[2];c.getLocationOnScreen(l);float dx=Math.abs(l[0]+c.getWidth()/2f-x);if(dx<best){best=dx;pick=c;}}
    if(pick!=null)pick.requestFocus();
  }
}
