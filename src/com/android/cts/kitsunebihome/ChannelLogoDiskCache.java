package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.view.*;
import android.widget.ImageView;
import java.lang.ref.WeakReference;

/** Independent raw logo snapshot. No downloads, decoding, bitmap conversion or UI-thread IO here. */
final class ChannelLogoDiskCache extends AppIconDiskCache {
  // Separate per-file quota, never deducted from the app-icon quota.
  static final long LOGO_MAX_BYTES=16L*1024*1024;
  private static ChannelLogoDiskCache shared;
  static synchronized ChannelLogoDiskCache shared(Context c) {
    if(shared==null)shared=new ChannelLogoDiskCache(c,LOGO_MAX_BYTES,MAX_ENTRIES);return shared;
  }
  ChannelLogoDiskCache(Context c,long bytes,int entries){super(c,bytes,entries,"Channelogos.db");}
  Key key(String url) {
    workerOnly();if(url==null||url.isEmpty())return null;
    State before=state.get();StringBuilder identity=new StringBuilder();
    field(identity,"ChannelLogo-raw-v1");field(identity,url);field(identity,Build.FINGERPRINT);field(identity,Build.VERSION.SDK_INT);
    field(identity,context.getResources().getDisplayMetrics().densityDpi);field(identity,context.getResources().getConfiguration().toString());
    // Zero means original rectangular dimensions, not an app-icon square slot.
    return new Key(url,hash(url)+"_"+hash(identity.toString()),0,before.all.value,before.revision(url).value);
  }
  static boolean visible(ImageView v) {
    if(v==null||!v.isAttachedToWindow()||!v.isShown()||!v.getGlobalVisibleRect(new Rect()))return false;
    for(View p=v;p!=null;){if(p.getAlpha()<=0)return false;ViewParent parent=p.getParent();p=parent instanceof View?(View)parent:null;}
    return true;
  }
  void publish(Activity a,ImageView view,Object tag,Bitmap bitmap,Key key) {
    view.setImageDrawable(key==null?new BitmapDrawable(view.getResources(),bitmap):new DrawnLogo(a,view,tag,bitmap,key));
  }
  final class DrawnLogo extends BitmapDrawable implements Runnable {
    final WeakReference<Activity> activity;final WeakReference<ImageView> target;final Object tag;final Key key;
    boolean accepted;
    DrawnLogo(Activity a,ImageView v,Object tag,Bitmap bitmap,Key key){super(v.getResources(),bitmap);activity=new WeakReference<Activity>(a);target=new WeakReference<ImageView>(v);this.tag=tag;this.key=key;}
    boolean current(){Activity a=activity.get();ImageView v=target.get();return a!=null&&!a.isFinishing()&&!a.isDestroyed()&&visible(v)&&v.getDrawable()==this&&tag.equals(v.getTag())&&valid(key);}
    public void run(){if(!accepted&&current()){accepted=afterDraw(key,getBitmap());if(!accepted)retry(this);}}
    @Override public void draw(Canvas canvas){Rect clip=new Rect();boolean eligible=!accepted&&current()&&getAlpha()>0&&canvas.getClipBounds(clip)&&Rect.intersects(clip,getBounds());super.draw(canvas);if(eligible&&current())run();}
  }
}
