package com.android.cts.kitsunebihome;

import android.content.pm.ApplicationInfo;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Activity-owned drag transaction. Page records own only surfaces, never the cross-page session. */
final class IconDrag {
  final MainActivity a;
  IconLayout.State cached,draft;
  String expected,container,itemId;
  SharedPreferences observed;
  int cachedAppsVersion=-1;
  final SharedPreferences.OnSharedPreferenceChangeListener layoutChanged=(prefs,key)->cached=null;
  final List<String> catalog=new ArrayList<String>();
  IconSurface.Binding candidate, held;
  View candidateView,heldView,ghost;
  IconSurface target;
  String groupId,groupContainer,hoverId,remoteNeighbor,remoteNeighborContainer;
  float downX,downY,x,y,offsetX,offsetY;
  int pointer,edgeDir,serial;
  long downTime,edgeSince,hoverSince;
  boolean active,remote,transfer,settling,eatStream,eject;
  VelocityTracker velocity;
  final Set<Integer> eatenKeys=new HashSet<Integer>();
  final IconSprings ghostSprings=new IconSprings();
  IconDrag(MainActivity a){this.a=a;}
  IconLayout.State layout(){
    if(draft!=null)return draft;
    // Binding each visible cell used to serialize every preference and installed
    // package again. Invalidate once on actual preference/catalog changes instead.
    if(observed!=a.sp){
      if(observed!=null)observed.unregisterOnSharedPreferenceChangeListener(layoutChanged);
      observed=a.sp;observed.registerOnSharedPreferenceChangeListener(layoutChanged);cached=null;
    }
    if(cached==null||cachedAppsVersion!=a.appsVersion){
      catalog.clear();for(ApplicationInfo i:a.allApps)catalog.add(i.packageName);
      cached=IconLayout.read(a.sp,catalog);cachedAppsVersion=a.appsVersion;
    }
    return cached;
  }
  void close(){if(observed!=null){observed.unregisterOnSharedPreferenceChangeListener(layoutChanged);observed=null;}}
  boolean busy(){return active||settling;}
  boolean isSource(String id){return (active||settling)&&id!=null&&id.equals(itemId);}
  List<IconSurface> surfaces(){
    return a.page==null?Collections.<IconSurface>emptyList():new ArrayList<IconSurface>(a.page.iconSurfaces);
  }
  void refresh(){for(IconSurface s:surfaces())if(!s.destroyed)s.reload();}
  IconSurface.Binding binding(View v){
    for(View p=v;p!=null;){
      Object t=p.getTag();if(t instanceof IconSurface.Binding)return (IconSurface.Binding)t;
      if(!(p.getParent() instanceof View))break;p=(View)p.getParent();
    }
    return null;
  }
  View findTouch(View v,float sx,float sy){
    if(v.getVisibility()!=View.VISIBLE)return null;
    RectF b=IconSurface.visual(v);if(!b.contains(sx,sy))return null;
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=g.getChildCount()-1;n>=0;n--){View found=findTouch(g.getChildAt(n),sx,sy);if(found!=null)return found;}}
    Object tag=v.getTag();return tag instanceof IconSurface.Binding?v:null;
  }
  void clearCandidate(){candidate=null;candidateView=null;a.h.removeCallbacks(arm);}
  final Runnable arm=()->liftCandidate();
  boolean liftCandidate(){
    IconSurface.Binding b=candidate;View v=candidateView;
    if(b==null||v==null||active||!v.isAttachedToWindow()||!v.isShown())return false;
    if(!begin(b,v,false)){clearCandidate();return false;}
    held=b;heldView=v;
    // Take the stream from the child now, not on the first movement. Its own
    // long-click/click must not open the menu or launch underneath the lift.
    MotionEvent stop=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,0,0,0);
    a.cancelIconTouch(stop);stop.recycle();
    a.root.requestDisallowInterceptTouchEvent(true);disallowDockAncestors(true);
    velocity=VelocityTracker.obtain();return true;
  }
  /** A side-dock icon lives in a ScrollView outside a.root: keep that chain from stealing the drag, and release it after. */
  private void disallowDockAncestors(boolean on){
    if(heldView!=null&&heldView.getParent()!=null)heldView.getParent().requestDisallowInterceptTouchEvent(on);
    if(a.shell!=null)a.shell.requestDisallowInterceptTouchEvent(on);
  }
  boolean holdMenu(){
    if(held!=null)return true;
    if(candidate==null)return false; // keyboard/accessibility long-click keeps its menu
    liftCandidate();return true;
  }
  boolean moved(){return Math.hypot(x-downX,y-downY)>ViewConfiguration.get(a).getScaledTouchSlop();}
  void releaseMenu(){
    IconSurface.Binding b=held;View v=heldView;
    boolean show=b!=null&&valid()&&b.surface.active();
    cancel();eatStream=false;
    if(show){View current=b.surface.view(b.item.id);a.iconMenu(b.item,b.surface.container,current==null?v:current);}
  }
  boolean touch(MotionEvent e){
    int action=e.getActionMasked();
    if(action==MotionEvent.ACTION_DOWN){
      if(active||settling)cancel();
      eatStream=false;clearCandidate();
      if(a.page==null||a.pager==null||a.pager.busy())return false;
      View v=findTouch(a.page.view,e.getRawX(),e.getRawY());if(v==null&&a.dockHost!=null&&a.dockHost.isShown())v=findTouch(a.dockHost,e.getRawX(),e.getRawY());IconSurface.Binding b=v==null?null:binding(v);
      if(b==null||b.item==null||!b.surface.active())return false;
      if(IconLayout.APPS.equals(b.surface.container)&&!layout().custom)return false;
      candidate=b;candidateView=v;pointer=e.getPointerId(0);downTime=e.getDownTime();
      downX=x=e.getRawX();downY=y=e.getRawY();
      a.h.postDelayed(arm,ViewConfiguration.getLongPressTimeout());
      return false;
    }
    if(eatStream){if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)eatStream=false;return true;}
    if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_POINTER_UP||e.getPointerCount()>1){
      boolean consumed=active;cancel();eatStream=consumed&&action!=MotionEvent.ACTION_UP;return consumed;
    }
    if(remote||settling)return false;
    if(candidate==null&&!active)return false;
    int p=e.findPointerIndex(pointer);
    if(p<0){boolean was=active;cancel();eatStream=was;return was;}
    x=e.getRawX()+e.getX(p)-e.getX();y=e.getRawY()+e.getY(p)-e.getY();
    // A swipe before the long press remains scrolling/paging, even if held
    // for a fraction of the timeout. Only a completed hold lifts an icon.
    if(!active&&action==MotionEvent.ACTION_MOVE&&moved()){clearCandidate();return false;}
    if(active){
      if(velocity!=null)velocity.addMovement(e);
      if(action==MotionEvent.ACTION_CANCEL){cancel();return true;}
      if(held!=null){
        if(moved()){
          held=null;heldView=null;a.h.removeCallbacks(tick);a.h.post(tick);
        }else{
          if(action==MotionEvent.ACTION_UP)releaseMenu();
          return true;
        }
      }
      if(action==MotionEvent.ACTION_UP){
        if(IconLayout.folder(container)){
          // Judge the release point itself, so a stale hover from an earlier move can't decide the drop.
          IconSurface out=ejectSurface();
          if(out!=null){eject=true;target=out;clearHover();}
          else if(eject){eject=false;clearHover();hover();}
        }
        drop();return true;
      }
      if(action==MotionEvent.ACTION_MOVE){follow();hover();return true;}
      return true;
    }
    if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)clearCandidate();
    return false;
  }
  boolean begin(IconSurface.Binding b,View v,boolean byRemote){
    if(b==null||b.item==null||b.surface.destroyed||!b.surface.active())return false;
    if(IconLayout.APPS.equals(b.surface.container)&&!layout().custom){
      Toast.makeText(a,"Choose Custom order to move Apps icons",Toast.LENGTH_SHORT).show();return false;
    }
    if(!b.surface.eligible(b.item))return false;
    View cell=b.surface.view(b.item.id);if(cell!=null)v=cell;
    IconLayout.State initial=layout();expected=IconLayout.signature(a.sp);
    if(!IconLayout.validSource(initial,b.surface.container,b.item.id))return false;
    try{
      int w=v.getWidth(),h=v.getHeight();if(w<=0||h<=0)return false;
      Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);v.draw(new Canvas(image));
      ImageView g=new ImageView(a);g.setImageBitmap(image);g.layout(0,0,w,h);
      g.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View view,android.graphics.Outline outline){outline.setRoundRect(0,0,w,h,a.dp(12));}});
      g.setElevation(a.dp(1));
      ViewGroup decor=(ViewGroup)a.getWindow().getDecorView();decor.getOverlay().add(g);ghost=g;
      RectF pos=IconSurface.visual(v);
      if(byRemote){x=pos.centerX();y=pos.centerY();}
      offsetX=x-pos.left;offsetY=y-pos.top;
      draft=initial.copy();container=b.surface.container;itemId=b.item.id;target=b.surface;
      remote=byRemote;active=true;settling=false;serial++;
      if(byRemote)Toast.makeText(a,"Move: arrows reorder, OK drops, Menu groups, Back cancels",Toast.LENGTH_LONG).show();
      clearCandidate();a.root.requestDisallowInterceptTouchEvent(true);disallowDockAncestors(true);
      for(IconSurface s:surfaces())if(s instanceof IconDock)((IconDock)s).reveal();
      v.setAlpha(0);follow();ghostSprings.lift(g,true,a.dp(16));
      a.h.post(tick);return true;
    }catch(RuntimeException failure){cancel();return false;}
  }
  void beginRemote(View v){
    IconSurface.Binding b=binding(v);if(b==null)return;
    a.h.post(()->{if(!a.isFinishing()&&!a.isDestroyed()&&!busy())begin(b,v,true);});
  }
  void follow(){
    if(ghost==null)return;int[] p=new int[2];a.getWindow().getDecorView().getLocationOnScreen(p);
    ghost.setTranslationX(x-offsetX-p[0]);ghost.setTranslationY(y-offsetY-p[1]);
  }
  final Runnable tick=new Runnable(){public void run(){
    if(!active)return;
    if(!valid()){cancel();return;}
    if(held!=null)return; // stationary lift must not auto-scroll, group, or reorder
    if(!remote&&!transfer){if(target!=null)target.scroll(y);hover();}
    a.h.postDelayed(this,40);
  }};
  boolean valid(){
    if(!active||a.isFinishing()||a.isDestroyed()||!IconLayout.signature(a.sp).equals(expected))return false;
    IconLayout.Item i=draft.find(itemId);if(i==null)return false;
    if(IconLayout.folder(i.key))return true;
    if(HiddenApps.get(a.sp).contains(i.key))return false;
    try{a.getPackageManager().getApplicationInfo(i.key,0);return true;}catch(Exception e){return false;}
  }
  void clearHover(){
    if(hoverId!=null)for(IconSurface s:surfaces()){View v=s.view(hoverId);if(v!=null)v.setPressed(false);}
    groupId=null;groupContainer=null;hoverId=null;hoverSince=0;
  }
  void hover(){
    if(!active||transfer)return;
    long now=SystemClock.uptimeMillis();
    if(IconLayout.folder(container)){
      // The header/margin drop region wins over the page-edge flip, so holding near '< Folder' never pages away.
      IconSurface out=ejectSurface();
      if(out!=null){edgeDir=0;eject=true;target=out;clearHover();return;}
    }
    // The hosted side dock sits outside the pager: its hit area wins over the page-edge flip, so it can be dropped on.
    boolean overSide=a.dockHost!=null&&a.dockHost.getVisibility()==View.VISIBLE&&a.dockHost.isShown()&&IconSurface.visual(a.dockHost).contains(x,y);
    RectF pb=IconSurface.visual(a.pager);int direction=overSide?0:x<pb.left+a.dp(28)?-1:x>pb.right-a.dp(28)?1:0;
    if(direction!=0&&a.neighbor(direction)!=null){
      if(direction!=edgeDir){edgeDir=direction;edgeSince=now;}
      else if(now-edgeSince>=600){edgeDir=0;edgeSince=now;flip(direction);}
      return;
    }
    edgeDir=0;eject=false;
    IconSurface found=null;
    for(IconSurface s:surfaces())if(s.active()&&IconSurface.visual(s.root()).contains(x,y)){found=s;break;}
    if(found==null){
      // Folder header or other page area outside the grid: a drop here pulls the app out of the folder.
      IconSurface home=ejectSurface();
      if(home!=null){eject=true;target=home;clearHover();return;}
      target=null;clearHover();return;
    }
    if(IconLayout.APPS.equals(found.container)&&!draft.custom){target=null;clearHover();return;}
    target=found;
    // A header is scrollable content, never an icon slot or grouping target.
    if(found instanceof IconGrid){
      View header=((IconGrid)found).header;
      if(header!=null&&header.isAttachedToWindow()&&IconSurface.visual(header).contains(x,y)){clearHover();return;}
    }
    IconLayout.Item hovered=null;View hv=null;int raw=-1;
    if(found instanceof IconDock){
      IconDock dock=(IconDock)found;
      for(int n=0;n<dock.slots.size();n++)if(IconSurface.bounds(dock.slots.get(n)).contains(x,y)){raw=n;hovered=found.model().get(n);hv=dock.slots.get(n);break;}
    }else for(IconLayout.Item i:found.visible){View v=found.view(i.id);if(v!=null&&IconSurface.bounds(v).contains(x,y)){hovered=i;hv=v;raw=found.model().indexOf(i);break;}}
    if(hovered!=null&&!hovered.id.equals(itemId)&&hv!=null){
      RectF r=IconSurface.bounds(hv);float centerX=Math.abs(x-r.centerX()),centerY=Math.abs(y-r.centerY());
      IconLayout.Item moving=draft.find(itemId);
      if(moving!=null&&!IconLayout.folder(moving.key)&&centerX<r.width()*.24f&&centerY<r.height()*.3f){
        if(!hovered.id.equals(hoverId)){clearHover();hoverId=hovered.id;hoverSince=now;}
        if(now-hoverSince>=650){groupId=hovered.id;groupContainer=found.container;hv.setPressed(true);}
        return;
      }
    }
    clearHover();
    if(hovered!=null&&hovered.id.equals(itemId))return;
    if(raw<0){
      if(found instanceof IconDock)return;
      raw=found.model().size();
    }else if(!(found instanceof IconDock)&&hv!=null&&x>IconSurface.bounds(hv).centerX())raw++;
    moveTo(found,raw);
  }
  /** The open folder's surface when the pointer is on the page but outside its grid (header or margin). */
  IconSurface ejectSurface(){
    if(!active||remote||container==null||!IconLayout.folder(container)||a.page==null||a.page.view==null||a.pager==null)return null;
    if(!IconSurface.visual(a.page.view).contains(x,y)||!IconSurface.visual(a.pager).contains(x,y))return null;
    for(IconSurface s:surfaces())if(container.equals(s.container)&&s.active()&&!IconSurface.visual(s.root()).contains(x,y))return s;
    return null;
  }
  void moveTo(IconSurface surface,int raw){
    if(!active)return;
    IconLayout.State before=draft.copy();
    String oldContainer=container,oldId=itemId;
    int old=draft.index(container,itemId);
    if(container.equals(surface.container)&&(raw==old||(!(surface instanceof IconDock)&&raw==old+1)))return;
    if(!IconLayout.move(draft,container,itemId,surface.container,raw,2*a.dockCols()))return;
    if(IconLayout.APPS.equals(oldContainer)&&!IconLayout.APPS.equals(surface.container)){
      // The catalog stays in place. Its newly created placement becomes the moving identity.
      IconLayout.Item placed=null;
      for(IconLayout.Item i:draft.row(surface.container))if(i!=null&&i.id.startsWith("new")&&before.find(i.id)==null){placed=i;break;}
      if(placed==null){draft=before;return;}itemId=placed.id;
    }
    if(IconLayout.APPS.equals(surface.container)&&!IconLayout.APPS.equals(oldContainer)){
      IconLayout.Item oldItem=before.find(oldId);
      for(IconLayout.Item i:draft.row(IconLayout.APPS))if(i!=null&&i.key.equals(oldItem.key)){itemId=i.id;break;}
    }
    String actual=draft.container(itemId);
    if(actual==null){draft=before;itemId=oldId;container=oldContainer;return;}
    container=actual;target=surface;refresh();
  }
  void flip(int direction){
    if(!active||transfer||a.pager==null)return;
    clearHover();transfer=true;final int generation=serial;
    if(!a.pager.flipForIcon(direction,()->{
      if(!active||serial!=generation){transfer=false;return;}
      transfer=false;target=null;edgeSince=SystemClock.uptimeMillis();edgeDir=0;
      for(IconSurface s:surfaces()){s.reload();if(s instanceof IconDock)((IconDock)s).reveal();}
      if(remote)chooseRemoteSurface();
    }))transfer=false;
  }
  void chooseRemoteSurface(){
    IconSurface best=null;
    for(IconSurface s:surfaces())if(s.active()&&(!IconLayout.APPS.equals(s.container)||draft.custom)){best=s;break;}
    target=best;
    if(best!=null){moveTo(best,0);remotePosition(best);}
  }
  void remotePosition(final IconSurface surface){
    final int generation=serial;
    surface.root().getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
      public boolean onPreDraw(){
        if(surface.root().getViewTreeObserver().isAlive())surface.root().getViewTreeObserver().removeOnPreDrawListener(this);
        if(!active||!remote||generation!=serial||surface.destroyed||ghost==null)return true;
        View v=surface.view(itemId);
        if(v!=null){RectF r=IconSurface.bounds(v);x=r.centerX();y=r.centerY();int[] loc=new int[2];a.getWindow().getDecorView().getLocationOnScreen(loc);ghostSprings.follow(ghost,r.left-loc[0],r.top-loc[1]);}
        else if(surface instanceof IconGrid){IconGrid grid=(IconGrid)surface;int n=-1;for(int k=0;k<grid.visible.size();k++)if(grid.visible.get(k).id.equals(itemId))n=k;if(n>=0){grid.lm.scrollToPosition(grid.adapterPosition(n));a.h.post(()->{if(active&&remote&&!surface.destroyed)remotePosition(surface);});}}
        return true;
      }
    });
  }
  /** Visible index (dock: slot index) whose view centre is nearest the given screen y. -1 when none. */
  private int nearestVisible(IconSurface s,IconDock dock,float screenY){
    int best=-1;float bd=Float.MAX_VALUE;
    int n=dock!=null?dock.slots.size():s.visible.size();
    for(int i=0;i<n;i++){
      View v;if(dock!=null)v=dock.slots.get(i);else{IconLayout.Item item=s.visible.get(i);v=item==null?null:s.view(item.id);}
      if(v==null||!v.isAttachedToWindow())continue;
      RectF r=IconSurface.visual(v);float d=Math.abs(r.centerY()-screenY);
      if(d<bd){bd=d;best=i;}
    }
    return best;
  }
  boolean key(KeyEvent e){
    int k=e.getKeyCode();
    if(e.getAction()==KeyEvent.ACTION_UP&&eatenKeys.remove(k))return true;
    if(!active||!remote)return eatenKeys.contains(k);
    boolean direction=k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT||k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN;
    boolean ok=k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_NUMPAD_ENTER||k==KeyEvent.KEYCODE_BUTTON_A;
    boolean back=k==KeyEvent.KEYCODE_BACK||k==KeyEvent.KEYCODE_ESCAPE||k==KeyEvent.KEYCODE_BUTTON_B;
    if(k==KeyEvent.KEYCODE_MENU||"options".equals(RemoteMap.actionFor(a,e))){
      if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){
        eatenKeys.add(k);
        new OsdDialog.Builder(a).setTitle("Move icon").setItems(new String[]{"Drop here", "Group with adjacent icon", "Cancel move"},(d,w)->{
          if(!active)return;
          if(w==2){cancel();return;}
          if(w==1){
            if(remoteNeighbor==null||draft.find(remoteNeighbor)==null){Toast.makeText(a,"Move beside an app or folder first",Toast.LENGTH_SHORT).show();return;}
            groupId=remoteNeighbor;groupContainer=remoteNeighborContainer;
          }
          drop();
        }).show();
      }
      return true;
    }
    if(!direction&&!ok&&!back)return false;
    if(e.getAction()!=KeyEvent.ACTION_DOWN)return true;
    eatenKeys.add(k);
    if(ok){if(e.getRepeatCount()==0)drop();return true;}
    if(back){cancel();return true;}
    if(transfer)return true;
    IconSurface s=target;
    if(s==null){chooseRemoteSurface();s=target;if(s==null){if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT)flip(k==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);return true;}}
    int current=draft.index(s.container,itemId);
    int currentVisible=-1;
    for(int n=0;n<s.visible.size();n++)if(s.visible.get(n)!=null&&s.visible.get(n).id.equals(itemId))currentVisible=n;
    boolean sideDock=a.dockHost!=null&&a.page!=null&&a.page.dockVertical;
    if(sideDock){
      boolean horizontal=k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT;
      boolean towardDock=k==(a.dockRight()?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT);
      IconDock dockSurface=null;IconSurface gridSurface=null;
      for(IconSurface o:surfaces())if(o.active()){if(o instanceof IconDock)dockSurface=(IconDock)o;else if(o!=s||s instanceof IconGrid)gridSurface=gridSurface==null?o:gridSurface;}
      if(s instanceof IconDock){
        if(horizontal){
          int rowCount=s.columns;
          if(currentVisible>=0 && ((towardDock && currentVisible<rowCount)||(!towardDock && currentVisible>=rowCount))){
            int p=currentVisible+(towardDock?rowCount:-rowCount);
            IconLayout.Item to=s.visible.get(p);remoteNeighbor=to==null?null:to.id;remoteNeighborContainer=s.container;
            moveTo(s,p);clearHover();remotePosition(s);return true;
          }
          if(!towardDock&&gridSurface!=null){
            int at=nearestVisible(gridSurface,null,y);
            if(at>=0){IconLayout.Item to=gridSurface.visible.get(at);int raw=gridSurface.model().indexOf(to);
              if(gridSurface.container.equals(container)&&draft.index(gridSurface.container,itemId)>=0&&raw>draft.index(gridSurface.container,itemId))raw++;
              remoteNeighbor=to.id;remoteNeighborContainer=gridSurface.container;moveTo(gridSurface,raw);clearHover();remotePosition(gridSurface);}
          }
          return true;
        }
        int step=k==KeyEvent.KEYCODE_DPAD_UP?-1:1;int p=currentVisible<0?0:currentVisible+step;
        if(p<0||p>=s.visible.size() || (currentVisible>=0 && p/s.columns!=currentVisible/s.columns))return true;
        IconLayout.Item to=s.visible.get(p);remoteNeighbor=to==null?null:to.id;remoteNeighborContainer=s.container;
        moveTo(s,p);clearHover();remotePosition(s);return true;
      }
      if(!(s instanceof IconDock)&&dockSurface!=null){
        int col=currentVisible<0?0:currentVisible%Math.max(1,s.columns);
        boolean gridEdge=currentVisible>=0&&(a.dockRight()?(col==s.columns-1||currentVisible==s.visible.size()-1):col==0);
        if(horizontal&&towardDock&&gridEdge){moveTo(dockSurface,nearestVisible(dockSurface,dockSurface,y));clearHover();remotePosition(dockSurface);return true;}
        if(!horizontal){
          int p=currentVisible<0?0:currentVisible+(k==KeyEvent.KEYCODE_DPAD_UP?-s.columns:s.columns);
          if(p<0||p>=s.visible.size())return true; // never jumps into the side dock
        }
      }
    }
    int delta=k==KeyEvent.KEYCODE_DPAD_LEFT?-1:k==KeyEvent.KEYCODE_DPAD_RIGHT?1:k==KeyEvent.KEYCODE_DPAD_UP?-s.columns:s.columns;
    int pos=currentVisible<0?0:currentVisible+delta;
    if(pos<0||pos>=s.visible.size()){
      if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT){flip(delta<0?-1:1);return true;}
      // Up/down between the Home grid and the two-row dock uses the same move reducer.
      for(IconSurface other:surfaces())if(other!=s&&other.active()){
        s=other;pos=delta<0?Math.max(0,s.visible.size()-s.columns):0;break;
      }
    }
    if(pos<0||pos>=s.visible.size()){
      if(s.visible.isEmpty()&&!(s instanceof IconDock))moveTo(s,0);
      return true;
    }
    IconLayout.Item to=s.visible.get(pos);
    int raw=s instanceof IconDock?pos:s.model().indexOf(to);
    if(!(s instanceof IconDock)&&s.container.equals(container)&&current>=0&&raw>current)raw++;
    remoteNeighbor=to==null?null:to.id;remoteNeighborContainer=s.container;
    moveTo(s,raw);clearHover();
    remotePosition(s);
    return true;
  }
  void drop(){
    if(!active)return;
    if(transfer){a.pager.settleNow();transfer=false;}
    if(!valid()||target==null||!target.active()){cancel();return;}
    String groupedKey=null;
    if(groupId!=null){
      IconLayout.Item groupTarget=draft.find(groupId);
      if(groupTarget==null||!target.eligible(groupTarget)){cancel();return;}
      Set<String> oldNames=new HashSet<String>(draft.names);
      if(!IconLayout.group(draft,container,itemId,groupContainer,groupId)){cancel();return;}
      if(IconLayout.folder(groupTarget.key))groupedKey=groupTarget.key;
      else for(String n:draft.names)if(!oldNames.contains(n))groupedKey=IconLayout.folderKey(n);
    }
    if(eject&&!IconLayout.eject(draft,container,itemId)){cancel();return;}
    IconLayout.State result=draft;
    if(!IconLayout.commit(a.sp,expected,result)){cancel();return;}
    if(eject){
      // The committed app now lives in the Apps root: close the folder only after the drag state is released.
      serial++;a.h.removeCallbacks(tick);itemId=null;cached=null;draft=null;cleanup();
      a.openFolder=null;a.select(a.cur);return;
    }
    float vx=0,vy=0;
    if(velocity!=null){velocity.computeCurrentVelocity(1000,a.dp(2500));vx=velocity.getXVelocity(pointer);vy=velocity.getYVelocity(pointer);}
    active=false;settling=true;serial++;a.h.removeCallbacks(tick);clearCandidate();recycleVelocity();
    cached=null;draft=null;
    // Refresh from committed state, then resolve the final cell by key after layout.
    String finalKey=groupedKey!=null?groupedKey:result.find(itemId)==null?null:result.find(itemId).key;
    int slot=-1;
    for(int n=0;n<result.row(target.container).size();n++){
      IconLayout.Item i=result.row(target.container).get(n);
      if(i!=null&&(i.id.equals(itemId)||(groupedKey!=null&&i.key.equals(groupedKey)))){slot=n;break;}
    }
    final int finalSlot=slot;
    itemId=null;
    final IconSurface destination=target;final float releaseX=vx,releaseY=vy;final boolean restoreFocus=remote;
    for(IconSurface s:surfaces())s.reload();
    a.h.post(()->{
      if(!settling||ghost==null){cleanup();return;}
      View cell=null;
      if(destination.destroyed){cleanup();return;}
      if(finalKey!=null&&finalSlot>=0&&finalSlot<destination.model().size()){
        IconLayout.Item i=destination.model().get(finalSlot);
        if(i!=null&&finalKey.equals(i.key)){itemId=i.id;cell=destination.view(i.id);}
      }
      if(cell==null){cleanup();return;}
      cell.setAlpha(0);
      if(restoreFocus)IconGrid.focusCell(cell);
      int[] loc=new int[2];a.getWindow().getDecorView().getLocationOnScreen(loc);RectF r=IconSurface.bounds(cell);
      ghostSprings.drop(ghost,r.left-loc[0],r.top-loc[1],releaseX,releaseY,()->cleanup());
      // Animator-duration zero and detached windows must not leave an invisible icon behind.
      a.h.postDelayed(settleTimeout,1800);
    });
  }
  final Runnable settleTimeout=()->{if(settling)cleanup();};
  void pageDestroyed(PageRecord p){
    if(active&&!transfer&&target!=null&&target.owner==p)cancel();
  }
  void cancel(){
    // Idle lifecycle cancellation still invalidates the model and clears pending
    // input, but has no drag preview to undo. Keep already-bound cells in place.
    boolean restore=active||settling||draft!=null;
    if(active&&!remote)eatStream=true;
    serial++;active=false;settling=false;draft=null;cached=null;cleanup();
    if(restore)refresh();
  }
  void recycleVelocity(){if(velocity!=null){velocity.recycle();velocity=null;}}
  void cleanup(){
    active=false;settling=false;transfer=false;remote=false;eject=false;held=null;heldView=null;clearCandidate();clearHover();
    a.h.removeCallbacks(tick);a.h.removeCallbacks(settleTimeout);recycleVelocity();
    View oldGhost=ghost;ghost=null;
    if(oldGhost!=null){ghostSprings.reset(oldGhost);((ViewGroup)a.getWindow().getDecorView()).getOverlay().remove(oldGhost);if(oldGhost instanceof ImageView)((ImageView)oldGhost).setImageDrawable(null);}
    ghostSprings.clear();draft=null;itemId=null;container=null;target=null;remoteNeighbor=null;remoteNeighborContainer=null;
    if(a.root!=null)a.root.requestDisallowInterceptTouchEvent(false);disallowDockAncestors(false);
    for(IconSurface s:surfaces())for(IconLayout.Item i:s.visible)if(i!=null){View v=s.view(i.id);if(v!=null){v.setAlpha(1);v.setPressed(false);}}
  }
}
