package com.android.cts.kitsunebihome;

import android.content.pm.ApplicationInfo;
import android.graphics.RectF;
import android.view.*;
import android.widget.*;
import java.util.*;

abstract class IconSurface {
  final MainActivity a;
  final PageRecord owner;
  final String container;
  final int columns;
  final List<IconLayout.Item> visible=new ArrayList<IconLayout.Item>();
  final IconSprings springs=new IconSprings();
  boolean destroyed;
  int refresh;
  IconSurface(MainActivity a,PageRecord owner,String container,int columns){this.a=a;this.owner=owner;this.container=container;this.columns=columns;owner.iconSurfaces.add(this);}
  abstract ViewGroup root();
  abstract void reload();
  abstract View view(String id);
  boolean active(){return !destroyed&&owner==a.page&&owner.active&&root().isShown();}
  List<IconLayout.Item> model(){return a.icons().layout().row(container);}
  static RectF bounds(View v){int[] p=new int[2];v.getLocationOnScreen(p);return new RectF(p[0]-v.getTranslationX(),p[1]-v.getTranslationY(),p[0]-v.getTranslationX()+v.getWidth(),p[1]-v.getTranslationY()+v.getHeight());}
  static RectF visual(View v){int[] p=new int[2];v.getLocationOnScreen(p);return new RectF(p[0],p[1],p[0]+v.getWidth(),p[1]+v.getHeight());}
  boolean eligible(IconLayout.Item i){
    if(i==null)return false;
    if(IconLayout.folder(i.key))return a.icons().layout().names.contains(IconLayout.name(i.key));
    if(HiddenApps.get(a.sp).contains(i.key))return false;
    try{a.catalog().info(i.key);}catch(Exception e){return false;}
    if (!IconLayout.HOME.equals(container) && !IconLayout.DOCK.equals(container) && a.sp.getBoolean("hideGamesFromApps", true)) {
      try { if (a.isGame(a.catalog().info(i.key))) return false; } catch (Exception gone) { return false; }
    }
    if(IconLayout.APPS.equals(container)){
      for(String n:a.icons().layout().names)if(!a.icons().layout().local.contains(n))for(IconLayout.Item m:a.icons().layout().row(IconLayout.folderKey(n)))if(i.key.equals(m.key))return false;
    }
    return true;
  }
  static final class Binding {
    final IconSurface surface;final IconLayout.Item item;final int index;
    Binding(IconSurface s,IconLayout.Item i,int index){surface=s;item=i;this.index=index;}
  }
  View create(IconLayout.Item item,int index){
    View v;
    if(item==null||!eligible(item))v=a.emptyDock(index);
    else if(IconLayout.folder(item.key)){
      LinearLayout c=!IconLayout.DOCK.equals(container)&&PhonePortraitCell.enabled(a)?new PhonePortraitCell(a):new LinearLayout(a);c.setOrientation(LinearLayout.VERTICAL);c.setGravity(Gravity.CENTER_HORIZONTAL);
      c.setPadding(a.dp(4),a.dp(6),a.dp(4),a.dp(6));c.setFocusable(true);c.setClickable(true);c.setBackground(a.focusBg(0));
      TextView icon=new TextView(a);icon.setText("\uD83D\uDCC1");icon.setTextSize(a.land?36:32);icon.setGravity(Gravity.CENTER);
      int size=a.dp(c instanceof PhonePortraitCell?60:a.land?56:48);c.addView(icon,new LinearLayout.LayoutParams(size,size));
      TextView title=new TextView(a);title.setText(IconLayout.name(item.key));title.setTextSize(c instanceof PhonePortraitCell?13.5f:a.land?14:12);title.setTextColor(-1);title.setMaxLines(1);title.setGravity(Gravity.CENTER);a.shadow(title);
      if(c instanceof PhonePortraitCell)title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      c.addView(title,new LinearLayout.LayoutParams(-1,-2));v=c;
    }else {
      try{ApplicationInfo ai=a.catalog().info(item.key);v=IconLayout.DOCK.equals(container)?a.cell(ai,0,false):a.bindGridCell(null,ai,IconLayout.HOME.equals(container));}
      catch(Exception e){v=new View(a);}
    }
    a.styleTabletCell(v, false);
    bind(v,item,index);return v;
  }
  void bind(final View v,final IconLayout.Item item,int index){
    v.setTag(new Binding(this,item,index));
    if(item==null||!eligible(item))return;
    v.setOnClickListener(w->{
      if(a.icons().busy())return;
      if(IconLayout.folder(item.key)){a.openFolder=IconLayout.name(item.key);a.select("apps");}
      else a.launch(item.key);
    });
    v.setOnLongClickListener(w->{if(!a.icons().holdMenu())a.iconMenu(item,container,v);return true;});

  }
  // Newly rebound weighted cells have no usable animation origin until layout.
  static boolean laidOut(View v){return v!=null&&v.isLaidOut()&&v.getWidth()>0&&v.getHeight()>0;}
  Map<String,RectF> capture(){
    Map<String,RectF> p=new HashMap<String,RectF>();
    for(IconLayout.Item i:visible)if(i!=null){View v=view(i.id);if(laidOut(v))p.put(i.id,visual(v));}
    return p;
  }
  void animateAfter(final Map<String,RectF> old){
    final int token=++refresh;
    root().getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
      public boolean onPreDraw(){
        if(root().getViewTreeObserver().isAlive())root().getViewTreeObserver().removeOnPreDrawListener(this);
        if(destroyed||token!=refresh)return true;
        for(IconLayout.Item i:visible)if(i!=null){View v=view(i.id);RectF was=old.get(i.id);
          if(laidOut(v)&&was!=null){RectF now=bounds(v);springs.rebase(v,was.left-now.left,was.top-now.top);}
        }
        return true;
      }
    });
  }
  void scroll(float screenY){
    if(!(root() instanceof androidx.recyclerview.widget.RecyclerView))return;
    RectF b=visual(root());int edge=a.dp(40);
    int dy=screenY<b.top+edge?-a.dp(12):screenY>b.bottom-edge?a.dp(12):0;
    if(dy!=0)root().scrollBy(0,dy);
  }
  void destroy(){if(destroyed)return;destroyed=true;refresh++;springs.clear();visible.clear();}
}
