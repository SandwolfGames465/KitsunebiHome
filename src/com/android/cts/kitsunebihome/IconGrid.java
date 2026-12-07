package com.android.cts.kitsunebihome;

import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import java.util.*;

final class IconGrid extends IconSurface {
  final RecyclerView rv;
  final GridLayoutManager lm;
  final Map<String,Long> ids=new HashMap<String,Long>();
  final RecyclerView.Adapter<Holder> adapter;
  HomeFavoritesGrid home;
  int phoneViewport = -1;
  final View header;
  int headerCount(){return header == null ? 0 : 1;}
  int adapterPosition(int iconPosition){return iconPosition + headerCount();}
  static final class Holder extends RecyclerView.ViewHolder {
    String id; int catalogGeneration=-1;
    Holder(FrameLayout v){super(v);}
  }
  IconGrid(MainActivity a,PageRecord owner,String container,int cols,RecyclerView rv,GridLayoutManager lm){
    this(a,owner,container,cols,rv,lm,null);
  }
  IconGrid(MainActivity a,PageRecord owner,String container,int cols,RecyclerView rv,GridLayoutManager lm,View header){
    super(a,owner,container,cols);this.rv=rv;this.lm=lm;this.header=header;
    final int phoneRows = PhoneGridRows.from(a);
    rv.setItemAnimator(null);rv.setClipToPadding(false);
    adapter=new RecyclerView.Adapter<Holder>(){
      public int getItemCount(){return visible.size()+headerCount();}
      public int getItemViewType(int position){return position<headerCount()?1:0;}
      public long getItemId(int position){if(position<headerCount())return Long.MIN_VALUE;String id=visible.get(position-headerCount()).id;Long v=ids.get(id);if(v==null){v=(long)ids.size()+1;ids.put(id,v);}return v;}
      public Holder onCreateViewHolder(ViewGroup parent,int type){
        FrameLayout box=new FrameLayout(a) {
          @Override protected void onMeasure(int width, int height) {
            if (a.compact() && type == 0) {
              int available = rv.getHeight() - rv.getPaddingTop() - rv.getPaddingBottom();
              if (available <= 0) available = rv.getMeasuredHeight() - rv.getPaddingTop() - rv.getPaddingBottom();
              if (available > 0) height = View.MeasureSpec.makeMeasureSpec(Math.max(1, available / 3), View.MeasureSpec.EXACTLY);
            }
            if (phoneRows > 0 && type == 0) {
              int available = lm.getHeight() - rv.getPaddingTop() - rv.getPaddingBottom();
              if (available > 0) {
                int position = rv.getChildAdapterPosition(this);
                int row = position < headerCount() ? 0 : (position - headerCount()) / cols % phoneRows;
                int pixels = available / phoneRows + (row < available % phoneRows ? 1 : 0);
                height = View.MeasureSpec.makeMeasureSpec(Math.max(1, pixels), View.MeasureSpec.EXACTLY);
              }
            }
            super.onMeasure(width, height);
          }
        };box.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));return new Holder(box);
      }
      public void onBindViewHolder(Holder h,int position){
        if (phoneRows > 0) h.itemView.forceLayout();
        if(position<headerCount()){
          FrameLayout box=(FrameLayout)h.itemView;
          if(header.getParent()!=box){if(header.getParent() instanceof ViewGroup)((ViewGroup)header.getParent()).removeView(header);box.removeAllViews();box.addView(header,new FrameLayout.LayoutParams(-1,-2));}
          h.itemView.setTag(null);h.itemView.setFocusable(false);h.itemView.setClickable(false);h.itemView.setLongClickable(false);
          return;
        }
        IconLayout.Item item=visible.get(position-headerCount());
        if(!item.id.equals(h.id)||h.catalogGeneration!=a.catalog().generation){
          springs.reset(h.itemView); FrameLayout box=(FrameLayout)h.itemView;
          View old=box.getChildCount()==1?box.getChildAt(0):null;
          View child=null;
          if(!IconLayout.folder(item.key))try{child=a.bindGridCell(old,a.catalog().info(item.key),IconLayout.HOME.equals(container));}catch(Exception gone){}
          if(child==null)child=create(item,model().indexOf(item));
          if(child!=old){if(old!=null)a.catalog().unbindTree(old);box.removeAllViews();box.addView(child,new FrameLayout.LayoutParams(-1,phoneRows > 0 || a.flip48() ? -1 : -2));}
          a.styleTabletCell(child, true);
          bind(child,item,model().indexOf(item));
          h.id=item.id;h.catalogGeneration=a.catalog().generation;
        }
        bind(h.itemView,item,model().indexOf(item));
        h.itemView.setAlpha(a.icons().isSource(item.id)?0:1);
        h.itemView.setFocusable(false);h.itemView.setClickable(false);h.itemView.setLongClickable(false);
      }
      public void onViewRecycled(Holder h){
        if(h.getItemViewType()==1)return; // retain the single widget-host tree for this page
        a.catalog().unbindTree(h.itemView);springs.reset(h.itemView);h.itemView.setTag(null);h.id=null;
      }
    };
    adapter.setHasStableIds(true);rv.setAdapter(adapter);
    if (phoneRows > 0) rv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
      public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        int available = b - t - rv.getPaddingTop() - rv.getPaddingBottom();
        if (available <= 0 || available == phoneViewport) return;
        phoneViewport = available;
        // Scrollable child height specs stay UNSPECIFIED across viewport changes.
        // Rebind once so View.measure cannot reuse a cached height from old insets.
        rv.post(() -> { if (!destroyed) adapter.notifyItemRangeChanged(0, adapter.getItemCount(), "viewport"); });
      }
    });
    rv.addOnScrollListener(new RecyclerView.OnScrollListener(){
      @Override public void onScrolled(RecyclerView view,int dx,int dy){a.catalog().refreshPriorities();}
    });
    reload();
  }
  static View focusTarget(View v){
    if(v instanceof ViewGroup&&((ViewGroup)v).getChildCount()>0)return ((ViewGroup)v).getChildAt(0);
    return v;
  }
  static boolean focusCell(View v){return focusTarget(v).requestFocus();}
  ViewGroup root(){return rv;}
  View view(String id){
    for(int n=0;n<rv.getChildCount();n++){View c=rv.getChildAt(n);Object b=c.getTag();if(b instanceof Binding&&((Binding)b).item!=null&&id.equals(((Binding)b).item.id))return c;}
    return null;
  }
  void reload(){
    if(destroyed)return;
    if(rv.isComputingLayout()){final int token=refresh;rv.post(()->{if(!destroyed&&token==refresh)reload();});return;}
    Map<String,android.graphics.RectF> old=capture();
    List<IconLayout.Item> next=new ArrayList<IconLayout.Item>();
    for(IconLayout.Item i:model())if(eligible(i))next.add(i);
    List<String> before=new ArrayList<String>(),after=new ArrayList<String>();
    for(IconLayout.Item i:visible)before.add(i.id);for(IconLayout.Item i:next)after.add(i.id);
    visible.clear();visible.addAll(next);
    if(home!=null){
      home.apps.clear();
      for(IconLayout.Item i:visible)try{home.apps.add(a.catalog().info(i.key));}catch(Exception e){home.apps.add(a.getApplicationInfo());}
    }
    // A crossing only changes slot order. Do not rebind or decode unaffected app icons.
    if(before.size()==after.size()&&new HashSet<String>(before).equals(new HashSet<String>(after))){
      for(int n=0;n<after.size();n++)if(!after.get(n).equals(before.get(n))){int from=before.indexOf(after.get(n));String moved=before.remove(from);before.add(n,moved);adapter.notifyItemMoved(adapterPosition(from),adapterPosition(n));}
      for(IconLayout.Item i:visible){View v=view(i.id);if(v!=null)v.setAlpha(a.icons().isSource(i.id)?0:1);}
    }else adapter.notifyDataSetChanged();
    animateAfter(old);
  }
  void invalidateCells(){
    for(int n=0;n<rv.getChildCount();n++){
      RecyclerView.ViewHolder holder=rv.getChildViewHolder(rv.getChildAt(n));
      if(holder instanceof Holder)((Holder)holder).id=null;
    }
    adapter.notifyDataSetChanged();
  }
  @Override void destroy(){super.destroy();rv.setAdapter(null);}
}
