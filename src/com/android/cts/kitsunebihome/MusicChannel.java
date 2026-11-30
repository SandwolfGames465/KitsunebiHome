package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** Original cable music-channel typography over the existing player's audio output. */
final class MusicChannel {
  final Activity a; final FrameLayout view; final ImageView art;
  final TextView title,artist,album,placeholder;
  final Handler main=new Handler(Looper.getMainLooper());
  final ThreadPoolExecutor io=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
  Bitmap bitmap; String artUri=""; volatile int generation; boolean closed;
  MusicChannel(Activity activity,FrameLayout root) {
    a=activity;view=new FrameLayout(a);view.setBackgroundColor(0xff101d2b);
    LinearLayout all=new LinearLayout(a);all.setPadding(dp(24),dp(30),dp(24),dp(30));all.setOrientation(LinearLayout.VERTICAL);all.setGravity(Gravity.CENTER_VERTICAL);
    TextView brand=text(19,0xffffb54a);brand.setText("VulpoSAT   /   MUSIC");brand.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",1));all.addView(brand);
    LinearLayout body=new LinearLayout(a);body.setGravity(Gravity.CENTER_VERTICAL);
    boolean wide=a.getResources().getConfiguration().screenWidthDp>=600;
    body.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
    FrameLayout sleeve=new FrameLayout(a);sleeve.setBackgroundColor(0xff234050);
    placeholder=text(60,0xffffb54a);placeholder.setText("♫");placeholder.setGravity(Gravity.CENTER);sleeve.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));
    art=new ImageView(a);art.setScaleType(ImageView.ScaleType.FIT_CENTER);sleeve.addView(art,new FrameLayout.LayoutParams(-1,-1));
    int available=Math.max(100,a.getResources().getConfiguration().screenHeightDp-250);
    int edge=dp(wide?Math.min(220,Math.max(64,available-100)):Math.min(120,Math.max(48,available-220)));LinearLayout.LayoutParams cover=new LinearLayout.LayoutParams(edge,edge);cover.setMargins(0,dp(12),dp(20),dp(12));body.addView(sleeve,cover);
    LinearLayout words=new LinearLayout(a);words.setOrientation(LinearLayout.VERTICAL);
    TextView label=text(13,0xffffb54a);label.setText("NOW ON YOUR MUSIC CHANNEL");words.addView(label);
    title=text(wide?32:23,-1);title.setMaxLines(3);words.addView(title);
    artist=text(21,0xffb8d8e8);artist.setMaxLines(2);words.addView(artist);
    album=text(16,0xffb8c6d2);album.setMaxLines(2);words.addView(album);
    body.addView(words,new LinearLayout.LayoutParams(wide?0:-1,-2,wide?1:0));all.addView(body);
    TextView footer=text(12,0xff9badbc);footer.setText("YOUR LIBRARY. YOUR SOUND.");all.addView(footer);
    view.addView(all,new FrameLayout.LayoutParams(-1,-1));
    FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-1);lp.topMargin=dp(110);lp.bottomMargin=dp(140);
    root.addView(view,lp);
  }
  int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
  TextView text(int sp,int c){TextView t=new TextView(a);t.setTextSize(sp);t.setTextColor(c);t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;}
  static String clean(String s){return s==null?"":s.trim();}
  void update(String t,String ar,String al,String uri){
    title.setText(clean(t).isEmpty()?"Unknown track":clean(t));artist.setText(clean(ar));album.setText(clean(al));
    artist.setVisibility(clean(ar).isEmpty()?View.GONE:View.VISIBLE);album.setVisibility(clean(al).isEmpty()?View.GONE:View.VISIBLE);
    final String next=clean(uri);if(next.equals(artUri)||closed)return;artUri=next;
    final int token=++generation;release();
    if(next.isEmpty())return;
    io.execute(new Runnable(){public void run(){
      Bitmap b=null;try{b=readArt(a,Uri.parse(next));}catch(Exception e){}catch(OutOfMemoryError e){}
      final Bitmap result=b;
      main.post(new Runnable(){public void run(){
        if(closed||token!=generation){if(result!=null)result.recycle();return;}
        bitmap=result;art.setImageBitmap(result);placeholder.setVisibility(result==null?View.VISIBLE:View.GONE);
      }});
    }});
  }
  static Bitmap readArt(android.content.Context c,Uri u)throws IOException {
    String scheme=u.getScheme();if(!"file".equals(scheme)&&!"content".equals(scheme))return null;
    byte[] data;
    try(InputStream in=c.getContentResolver().openInputStream(u);ByteArrayOutputStream out=new ByteArrayOutputStream()){
      if(in==null)return null;byte[] block=new byte[8192];int n,total=0;
      while((n=in.read(block))!=-1){total+=n;if(total>8*1024*1024)throw new IOException("Artwork too large");out.write(block,0,n);}
      data=out.toByteArray();
    }
    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,o);
    if(o.outWidth<=0||o.outHeight<=0)return null;
    o.inSampleSize=1;while(o.outWidth/o.inSampleSize>512||o.outHeight/o.inSampleSize>512)o.inSampleSize*=2;
    o.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(data,0,data.length,o);
  }
  void release(){art.setImageDrawable(null);placeholder.setVisibility(View.VISIBLE);if(bitmap!=null){bitmap.recycle();bitmap=null;}}
  void close(){closed=true;generation++;io.getQueue().clear();io.shutdownNow();release();}
}
