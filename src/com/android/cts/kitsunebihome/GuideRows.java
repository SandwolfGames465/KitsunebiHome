package com.android.cts.kitsunebihome;

import android.content.*;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.text.SimpleDateFormat;
import java.util.*;

/** Immutable sorted channel model; only attached rows own views. */
final class GuideRows extends RecyclerView.Adapter<GuideRows.Holder> {
  final MainActivity a; final PageRecord owner; final GuidePager pager;
  final List<LiveData.Channel> channels;
  final String[] ids, uris, titles, subs;
  final long[] stable;
  final Set<String> favorites;
  final Runnable[] redraw;
  final long t0 = GuideTimeline.floorSlot(System.currentTimeMillis());
  final int channelWidth, rowHeight;
  final float ppm;
  final ClockEvents clocks;
  final FrameLayout root;
  final GuideNowLine line;
  // Stable ids are allocated by exact id, not hashCode (which can collide).
  // Duplicate/missing ids intentionally have no persistent focus identity.
  final Set<String> uniqueIds = new HashSet<String>();

  final class Axis extends HorizontalScrollView {
    boolean syncing;
    Axis() { super(a); setHorizontalScrollBarEnabled(false); setFillViewport(false); setSmoothScrollingEnabled(false); }
    @Override public boolean onTouchEvent(MotionEvent e) { return false; }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return false; }
    @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
      super.onScrollChanged(x,y,oldX,oldY);
      if (!syncing) setTimeX(x);
    }
    void sync(int x) { syncing = true; scrollTo(x,0); syncing = false; }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
      syncing=true;super.onLayout(changed,l,t,r,b);scrollTo(pager.timeX,0);syncing=false;
    }
  }
  static final class Holder extends RecyclerView.ViewHolder {
    final LinearLayout channel, programmes;
    final ImageView logo;
    final TextView number, name;
    final HorizontalScrollView axis;
    int position = -1;
    Holder(View item, LinearLayout c, ImageView logo, TextView number, TextView name, HorizontalScrollView axis, LinearLayout programmes) {
      super(item); channel=c;this.logo=logo;this.number=number;this.name=name;this.axis=axis;this.programmes=programmes;
    }
  }

  GuideRows(final MainActivity a, final PageRecord owner, final GuidePager pager, List<LiveData.Channel> source, final Runnable[] redraw) { this(a,owner,pager,source,source,redraw); }
  /** full = unfiltered playlist handed to the player so it can filter at navigation time and let recovered channels reappear. */
  final List<LiveData.Channel> full;
  GuideRows(final MainActivity a, final PageRecord owner, final GuidePager pager, List<LiveData.Channel> source, List<LiveData.Channel> fullList, final Runnable[] redraw) {
    this.full=Collections.unmodifiableList(new ArrayList<LiveData.Channel>(fullList));
    this.a=a;this.owner=owner;this.pager=pager;this.redraw=redraw;
    channels=Collections.unmodifiableList(new ArrayList<LiveData.Channel>(source));
    rowHeight=a.dp(64);channelWidth=a.dp(a.land?170:130);ppm=a.dp(LiveGuide.PPM_DP_X10)/10f;
    favorites=LiveData.favs(a);
    ids=new String[channels.size()];uris=new String[ids.length];titles=new String[ids.length];subs=new String[ids.length];stable=new long[ids.length];
    Map<String,Integer> counts=new HashMap<String,Integer>();
    for(int i=0;i<ids.length;i++){LiveData.Channel c=channels.get(i);ids[i]=c.id;uris[i]=c.url;titles[i]=c.name;Integer n=counts.get(c.id);counts.put(c.id,n==null?1:n+1);}
    for(String id:counts.keySet()) if(id!=null&&!id.isEmpty()&&counts.get(id)==1)uniqueIds.add(id);
    // The sorted snapshot is immutable throughout this adapter lifetime. Header is id 0.
    // An exact-id registry survives sort/filter/rebuild, duplicate rows receive distinct transient ids.
    for(int i=0;i<ids.length;i++) stable[i]=owner.guideStableId(uniqueIds.contains(ids[i])?ids[i]:null);
    setHasStableIds(true);
    root=new FrameLayout(a);root.addView(pager,new FrameLayout.LayoutParams(-1,-1));
    line=new GuideNowLine(a,t0,ppm,LiveGuide.HOURS,new Runnable(){public void run(){refreshMounted();}}){
      @Override void update(){super.update();float x=GuideTimeline.lineX(System.currentTimeMillis(),t0,ppm,LiveGuide.HOURS);
        setTranslationX(channelWidth+x-pager.timeX);
        setVisibility(x>=0&&x>=pager.timeX&&x-pager.timeX<Math.max(0,pager.getWidth()-channelWidth)?View.VISIBLE:View.INVISIBLE);
      }
    };
    root.addView(line,new FrameLayout.LayoutParams(Math.max(2,a.dp(2)),-1));
    pager.addOnScrollListener(new RecyclerView.OnScrollListener(){@Override public void onScrolled(RecyclerView r,int dx,int dy){updateLine();}});
    pager.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int orr,int ob){updateLine();}});
    clocks=new ClockEvents(a,new Runnable(){public void run(){refreshMounted();}});
    pager.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
      public void onViewAttachedToWindow(View v){clocks.start();}
      public void onViewDetachedFromWindow(View v){clocks.stop();}
    });
    updateSubtitles();
  }
  void updateLine(){
    View header=pager.rows.findViewByPosition(0);
    FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)line.getLayoutParams();
    int top=header==null?0:Math.max(0,header.getBottom());
    if(lp!=null&&lp.topMargin!=top){lp.topMargin=top;line.setLayoutParams(lp);}
    line.update();
  }
  void updateSubtitles(){for(int i=0;i<subs.length;i++)subs[i]=LiveData.nowNextText(a,ids[i]);}
  void refreshMounted(){
    if(!owner.alive())return;
    updateSubtitles();
    for(int i=0;i<pager.getChildCount();i++){
      RecyclerView.ViewHolder raw=pager.getChildViewHolder(pager.getChildAt(i));
      if(raw instanceof Holder){Holder h=(Holder)raw;if(h.position<0){
        SimpleDateFormat format=ClockFormat.timeFormatter(a);
        for(int j=0;j<h.programmes.getChildCount();j++)((TextView)h.programmes.getChildAt(j)).setText(format.format(new Date(t0+j*30*60000L)));
      }else color(h,h.position);}
    }
    updateLine();
  }
  void setTimeX(int x){
    int max=Math.max(0,Math.round(LiveGuide.HOURS*60*ppm)-Math.max(0,pager.getWidth()-channelWidth));
    x=Math.max(0,Math.min(x,max));
    if(x==pager.timeX)return;
    pager.timeX=x;
    for(int i=0;i<pager.getChildCount();i++){
      Holder h=(Holder)pager.getChildViewHolder(pager.getChildAt(i));((Axis)h.axis).sync(pager.timeX);
    }
    updateLine();
  }
  @Override public int getItemCount(){return channels.size()+1;}
  @Override public long getItemId(int p){return p==0?0:stable[p-1];}
  @Override public int getItemViewType(int p){return p==0?0:1;}
  @Override public Holder onCreateViewHolder(ViewGroup parent,int type){
    LinearLayout item=new LinearLayout(a);item.setOrientation(LinearLayout.HORIZONTAL);
    item.setLayoutParams(new RecyclerView.LayoutParams(-1,type==0?a.dp(32):pager.rowHeight));
    LinearLayout c=new LinearLayout(a);c.setGravity(Gravity.CENTER_VERTICAL);c.setPadding(a.dp(4),0,a.dp(4),0);
    LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(channelWidth,type==0?-1:rowHeight);
    if(type!=0)clp.setMargins(0,1,0,1);item.addView(c,clp);
    ImageView logo=new ImageView(a);c.addView(logo,new LinearLayout.LayoutParams(a.dp(36),a.dp(36)));
    LinearLayout texts=new LinearLayout(a);texts.setOrientation(LinearLayout.VERTICAL);texts.setPadding(a.dp(4),0,0,0);
    TextView number=new TextView(a);number.setTag("channelNumber");number.setTextColor(Accent.light());number.setTypeface(Typeface.DEFAULT_BOLD);number.setSingleLine();number.setTextSize(a.land?17:14);texts.addView(number);
    TextView name=new TextView(a);name.setTextColor(0xffffffff);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setTextSize(a.land?15:12);texts.addView(name);
    c.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
    Axis axis=new Axis();item.addView(axis,new LinearLayout.LayoutParams(0,-1,1));
    LinearLayout programmes=new LinearLayout(a);programmes.setOrientation(LinearLayout.HORIZONTAL);programmes.setGravity(Gravity.CENTER_VERTICAL);
    axis.addView(programmes,new HorizontalScrollView.LayoutParams(-2,-1));
    return new Holder(item,c,logo,number,name,axis,programmes);
  }
  void color(Holder h,int ix){h.channel.setBackground(a.focusBg(ChannelHealth.color(a,channels.get(ix))));}
  void header(Holder h){
    h.logo.setVisibility(View.GONE);h.number.setVisibility(View.GONE);
    h.name.setText("Channels");h.name.setTextSize(14);h.name.setPadding(a.dp(4),0,0,0);
    h.channel.setFocusable(false);h.channel.setClickable(false);
    h.programmes.removeAllViews();SimpleDateFormat f=ClockFormat.timeFormatter(a);
    for(int i=0;i<LiveGuide.HOURS*2;i++){
      TextView t=new TextView(a);t.setTextColor(0xff222222);t.setText(f.format(new Date(t0+i*30*60000L)));t.setPadding(a.dp(6),0,0,0);t.setGravity(Gravity.CENTER_VERTICAL);t.setBackgroundColor(i%2==0?0xffeeeeee:0xffe2e2e2);
      h.programmes.addView(t,new LinearLayout.LayoutParams(GuideTimeline.slotWidth(ppm),a.dp(32)));
    }
  }
  @Override public void onBindViewHolder(final Holder h,int position){
    h.position=position-1;h.logo.setTag(null);h.logo.setImageDrawable(null);
    h.channel.setOnClickListener(null);h.channel.setOnLongClickListener(null);h.channel.setOnFocusChangeListener(null);
    if(position==0){header(h);return;}
    final int ix=position-1;final LiveData.Channel ch=channels.get(ix);
    color(h,ix);h.channel.setFocusable(true);h.channel.setClickable(true);
    LiveGuide.loadLogo(a,ch.logo,h.logo);
    h.number.setText(ch.number.isEmpty()?"":ch.number);h.name.setText((favorites.contains(ch.id)?"\u2605 ":"")+ch.name);
    final View.OnClickListener play=new View.OnClickListener(){public void onClick(View v){
      if(h.position!=ix||!owner.active||!owner.alive())return;
      int n=full.size(),at=0;String[] fu=new String[n],fi=new String[n],ft=new String[n],fs=new String[n];for(int k=0;k<n;k++){LiveData.Channel c=full.get(k);fu[k]=c.url;fi[k]=c.id;ft[k]=c.name;fs[k]=LiveData.nowNextText(a,c.id);if(c==ch)at=k;}
      Intent in=new Intent(a,PlayerActivity.class);in.putExtra("uris",fu);in.putExtra("channel_ids",fi);in.putExtra("titles",ft);in.putExtra("subs",fs);in.putExtra("index",at);in.putExtra("live",true);a.startActivity(in);
    }};
    final View.OnLongClickListener fav=new View.OnLongClickListener(){public boolean onLongClick(View v){
      if(h.position!=ix||!owner.active||!owner.alive())return true;
      boolean on=LiveData.toggleFav(a,ch.id);Toast.makeText(a,on?"Added to favorites":"Removed from favorites",Toast.LENGTH_SHORT).show();
      new Thread(new Runnable(){public void run(){final long made=TvPublish.publish(a);if(made>=0)a.runOnUiThread(new Runnable(){public void run(){if(owner.alive()&&owner.active)TvPublish.requestBrowsable(a,made);}});}}).start();
      redraw[0].run();return true;
    }};
    h.channel.setOnClickListener(play);h.channel.setOnLongClickListener(fav);
    h.channel.setOnFocusChangeListener(new View.OnFocusChangeListener(){public void onFocusChange(View v,boolean has){if(has&&owner.active)LiveGuide.noteFocus(pager,ids,ix,false,0);}});
    h.programmes.removeAllViews();long end=t0+LiveGuide.HOURS*3600000L,cur=t0;
    List<LiveData.Prog> pl=null;
    synchronized(LiveData.progs){List<LiveData.Prog> original=LiveData.progs.get(ch.id);if(original!=null)pl=new ArrayList<LiveData.Prog>(original);}
    if(pl!=null)for(LiveData.Prog p:pl){
      if(p.stop<=cur||p.start>=end)continue;
      if(p.start>cur){h.programmes.addView(LiveGuide.cell(a,"",(p.start-cur)/60000f*ppm,rowHeight,null,null,false));cur=p.start;}
      long e2=Math.min(p.stop,end);View cell=LiveGuide.cell(a,p.title,(e2-cur)/60000f*ppm,rowHeight,play,fav,p.start<=System.currentTimeMillis()&&p.stop>System.currentTimeMillis());
      final long ps=cur,pe=e2;cell.setTag(new long[]{ps,pe});
      cell.setOnFocusChangeListener(new View.OnFocusChangeListener(){public void onFocusChange(View v,boolean has){if(has&&owner.active)LiveGuide.noteFocus(pager,ids,ix,true,ps);}});
      h.programmes.addView(cell);cur=e2;
    }
    if(cur<end)h.programmes.addView(LiveGuide.cell(a,pl==null?"No guide data":"",(end-cur)/60000f*ppm,rowHeight,play,fav,false));
    h.axis.post(new Runnable(){public void run(){if(h.position==ix)((Axis)h.axis).sync(pager.timeX);}});
  }
  @Override public void onViewRecycled(Holder h){
    h.logo.setTag(null);h.logo.setImageDrawable(null);h.position=-2;h.programmes.removeAllViews();
    h.channel.setOnClickListener(null);h.channel.setOnLongClickListener(null);h.channel.setOnFocusChangeListener(null);
  }
  long anchor(View v){Object tag=v==null?null:v.getTag();if(tag instanceof long[])return ((long[])tag)[0];return t0+Math.round(pager.timeX/ppm)*60000L;}
  View programTarget(Holder h,long anchor){
    int n=h.programmes.getChildCount(),k=0;
    long[] starts=new long[n],stops=new long[n];View[] cells=new View[n];
    for(int i=0;i<n;i++){
      View v=h.programmes.getChildAt(i);Object tag=v.getTag();
      if(v.isFocusable()&&tag instanceof long[]){
        long[] range=(long[])tag;starts[k]=range[0];stops[k]=range[1];cells[k++]=v;
      }
    }
    if(k==0)return h.channel;
    int ix=GuideFocus.programIndex(java.util.Arrays.copyOf(starts,k),java.util.Arrays.copyOf(stops,k),anchor);
    return ix<0?h.channel:cells[ix];
  }
}
