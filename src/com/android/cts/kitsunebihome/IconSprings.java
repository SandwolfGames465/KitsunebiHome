package com.android.cts.kitsunebihome;

import android.view.View;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import java.util.*;

/** Only attached cells have springs. Animation frames never mutate layout or persistent state. */
final class IconSprings {
  final Map<View,Pair> cells=new IdentityHashMap<View,Pair>();
  static final class Pair {
    final SpringAnimation x,y,sx,sy,z;
    float vx,vy;
    long generation;
    Drop drop;
    Pair(View v) {
      x=spring(v,SpringAnimation.TRANSLATION_X,0);y=spring(v,SpringAnimation.TRANSLATION_Y,0);
      sx=spring(v,SpringAnimation.SCALE_X,1);sy=spring(v,SpringAnimation.SCALE_Y,1);
      z=spring(v,SpringAnimation.TRANSLATION_Z,0);
      x.addUpdateListener((a,value,velocity)->vx=velocity);y.addUpdateListener((a,value,velocity)->vy=velocity);
    }
    static SpringAnimation spring(View v,androidx.dynamicanimation.animation.FloatPropertyCompat<View> p,float end) {
      return new SpringAnimation(v,p,end).setSpring(new SpringForce(end).setDampingRatio(.75f).setStiffness(420f));
    }
    void detachDrop(){
      generation++;
      Drop old=drop;drop=null;
      if(old!=null){x.removeEndListener(old);y.removeEndListener(old);}
    }
    void stopTranslations(){detachDrop();x.cancel();y.cancel();}
    void cancel(){stopTranslations();sx.cancel();sy.cancel();z.cancel();}
  }
  /** One-shot pair completion. A retarget/reset detaches BEFORE cancel can deliver old events. */
  static final class Drop implements DynamicAnimation.OnAnimationEndListener {
    final Pair pair;final long generation;final Runnable done;
    boolean endedX,endedY;
    Drop(Pair pair,Runnable done){this.pair=pair;this.generation=pair.generation;this.done=done;}
    public void onAnimationEnd(DynamicAnimation animation,boolean canceled,float value,float velocity){
      if(pair.drop!=this||pair.generation!=generation)return;
      if(canceled){pair.detachDrop();return;}
      if(animation==pair.x)endedX=true;if(animation==pair.y)endedY=true;
      if(endedX&&endedY){pair.detachDrop();done.run();}
    }
  }
  Pair pair(View v){Pair p=cells.get(v);if(p==null){p=new Pair(v);cells.put(v,p);}return p;}
  void lift(View v,boolean lift,float elevation){Pair p=pair(v);p.sx.animateToFinalPosition(lift?1.09f:1);p.sy.animateToFinalPosition(lift?1.09f:1);p.z.animateToFinalPosition(lift?elevation:0);}
  void follow(View v,float x,float y){Pair p=pair(v);p.detachDrop();p.x.animateToFinalPosition(x);p.y.animateToFinalPosition(y);}
  void rebase(View v,float x,float y){
    Pair p=pair(v);float vx=p.vx,vy=p.vy;
    p.stopTranslations();v.setTranslationX(x);v.setTranslationY(y);
    p.x.setStartVelocity(vx).animateToFinalPosition(0);p.y.setStartVelocity(vy).animateToFinalPosition(0);
  }
  void drop(View v,float x,float y,float vx,float vy,Runnable done){
    Pair p=pair(v);p.stopTranslations();p.x.setStartVelocity(vx);p.y.setStartVelocity(vy);
    Drop listener=new Drop(p,done);p.drop=listener;
    p.x.addEndListener(listener);p.y.addEndListener(listener);
    p.x.animateToFinalPosition(x);p.y.animateToFinalPosition(y);
    lift(v,false,0);
  }
  void reset(View v){Pair p=cells.remove(v);if(p!=null)p.cancel();v.setTranslationX(0);v.setTranslationY(0);v.setTranslationZ(0);v.setScaleX(1);v.setScaleY(1);v.setAlpha(1);v.setPressed(false);}
  void clear(){for(View v:new ArrayList<View>(cells.keySet()))reset(v);}
}
