package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Non-live only. Reads the same VLC owner; never creates a decoder. */
final class PlayerTransport {
  interface Port {
    long position(); long duration(); boolean playing(); boolean seekable();
    void seek(long ms); void toggle(); void stop(); void previous(); void next();
  }
  final LinearLayout view;
  final TextView position;
  final SeekBar seek;
  final Button play;
  final Port port;
  boolean dragging;
  PlayerTransport(Activity a, FrameLayout root, Port p) {
    port=p; view=new LinearLayout(a); view.setOrientation(LinearLayout.VERTICAL);
    view.setPadding(dp(a,16),dp(a,8),dp(a,16),dp(a,12)); view.setBackgroundColor(0xee101c2b);
    position=new TextView(a); position.setTextColor(Color.WHITE); position.setTextSize(16); view.addView(position);
    seek=new SeekBar(a); seek.setMax(1000); seek.setKeyProgressIncrement(10); seek.setContentDescription("Playback position"); view.addView(seek,new LinearLayout.LayoutParams(-1,-2));
    LinearLayout row=new LinearLayout(a); row.setGravity(Gravity.CENTER); view.addView(row);
    button(a,row,"Previous",new Runnable(){public void run(){port.previous();}});
    button(a,row,"−10s",new Runnable(){public void run(){skip(-10000);}});
    play=button(a,row,"Pause",new Runnable(){public void run(){port.toggle();refresh();}});
    button(a,row,"+10s",new Runnable(){public void run(){skip(10000);}});
    button(a,row,"Next",new Runnable(){public void run(){port.next();}});
    button(a,row,"Stop",new Runnable(){public void run(){port.stop();}});
    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
      public void onStartTrackingTouch(SeekBar b){dragging=true;}
      public void onStopTrackingTouch(SeekBar b){dragging=false;commit(b.getProgress());}
      public void onProgressChanged(SeekBar b,int n,boolean user){if(user&&!dragging)commit(n);}
    });
    root.addView(view,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
    view.setVisibility(View.GONE);
  }
  static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
  Button button(Activity a,LinearLayout row,String label,final Runnable r){
    Button b=new Button(a); b.setText(label); b.setTextSize(12); b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(2,0,2,0);
    b.setFocusable(true); b.setContentDescription(label);
    b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){r.run();refresh();}});
    row.addView(b,new LinearLayout.LayoutParams(0,dp(a,48),1));return b;
  }
  static long clamp(long n,long length){return Math.max(0,length>0?Math.min(n,length):n);}
  static String time(long ms){
    long s=Math.max(0,ms)/1000;
    return s>=3600?String.format(Locale.US,"%d:%02d:%02d",s/3600,(s/60)%60,s%60):String.format(Locale.US,"%d:%02d",s/60,s%60);
  }
  void skip(long delta){if(port.seekable())port.seek(clamp(port.position()+delta,port.duration()));refresh();}
  void commit(int n){long d=port.duration();if(port.seekable()&&d>0)port.seek(clamp(d/1000*n+(d%1000)*n/1000,d));refresh();}
  void refresh(){
    long d=Math.max(0,port.duration()),p=clamp(port.position(),d);
    position.setText(time(p)+" / "+(d>0?time(d):"Unknown duration"));
    seek.setEnabled(d>0&&port.seekable());
    if(!dragging)seek.setProgress(d>0?(int)Math.min(1000,(double)p/d*1000):0);
    play.setText(port.playing()?"Pause":"Play");
  }
  void show(){view.setVisibility(View.VISIBLE);refresh();}
  void hide(){if(!view.hasFocus())view.setVisibility(View.GONE);}
  void detach(FrameLayout root){root.removeView(view);}
}
