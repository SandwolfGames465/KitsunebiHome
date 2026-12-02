package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.ContentObserver;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.TextView;
import java.util.*;

/** Stock search text only. Observers are held only while the launcher is started. */
final class NowPlaying {
  final Context context; final Handler main=new Handler(Looper.getMainLooper());
  final MediaSessionManager manager; final ComponentName listener;
  final ArrayList<Watch> external=new ArrayList<Watch>();
  Watch own; boolean running,registered; TextView stock; CharSequence fallback;
  final MediaSessionManager.OnActiveSessionsChangedListener sessions=new MediaSessionManager.OnActiveSessionsChangedListener(){
    public void onActiveSessionsChanged(List<MediaController> controllers){if(running&&access())replaceExternal(controllers);}
  };
  final ContentObserver observer=new ContentObserver(main){
    @Override public void onChange(boolean self){if(running){refreshOwn();refreshAccess();}}
  };
  final class Watch extends MediaController.Callback {
    final MediaController controller;
    Watch(MediaController c){controller=c;c.registerCallback(this,main);}
    @Override public void onMetadataChanged(MediaMetadata m){render();}
    @Override public void onPlaybackStateChanged(PlaybackState s){render();}
    @Override public void onSessionDestroyed(){
      close();
      if(own==this)own=null;else external.remove(this);
      render();
    }
    void close(){try{controller.unregisterCallback(this);}catch(RuntimeException ignored){}}
    String line(){
      try {
        PlaybackState p=controller.getPlaybackState();MediaMetadata m=controller.getMetadata();
        if(p==null||p.getState()!=PlaybackState.STATE_PLAYING||m==null)return "";
        String t=clean(m.getString(MediaMetadata.METADATA_KEY_TITLE));
        if(t.isEmpty())t=clean(m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        return format(t,m.getString(MediaMetadata.METADATA_KEY_ARTIST),m.getString(MediaMetadata.METADATA_KEY_ALBUM));
      }catch(RuntimeException e){return "";}
    }
  }
  NowPlaying(Context c){
    context=c;manager=(MediaSessionManager)c.getSystemService(Context.MEDIA_SESSION_SERVICE);
    listener=new ComponentName(c,RecoListener.class);
  }
  static String clean(String s){if(s==null)return "";s=s.trim().replace('\n',' ').replace('\r',' ');return s.length()>512?s.substring(0,512):s;}
  static String format(String title,String artist,String album){
    title=clean(title);artist=clean(artist);album=clean(album);
    if(title.isEmpty())return "";
    return "Now Playing: "+title+(artist.isEmpty()?"":" by "+artist)+(album.isEmpty()?"":" from the album "+album);
  }
  boolean access(){
    String enabled=Settings.Secure.getString(context.getContentResolver(),"enabled_notification_listeners");
    if(enabled==null)return false;
    for(String s:enabled.split(":")){ComponentName c=ComponentName.unflattenFromString(s);if(listener.equals(c))return true;}
    return false;
  }
  void bind(TextView v){
    restore();stock=v;fallback=v.getText();v.setSingleLine(true);v.setMarqueeRepeatLimit(-1);
    render();
  }
  void unbind(){stop();restore();stock=null;fallback=null;}
  void start(){
    if(running||stock==null)return;running=true;
    context.getContentResolver().registerContentObserver(NowPlayingProvider.uri(context),false,observer);
    context.getContentResolver().registerContentObserver(Settings.Secure.getUriFor("enabled_notification_listeners"),false,observer);
    refreshOwn();refreshAccess();
  }
  void refreshOwn(){
    MediaSession.Token token=null;
    try{Bundle b=context.getContentResolver().call(NowPlayingProvider.uri(context),"get",null,null);if(b!=null)token=(MediaSession.Token)b.getParcelable("token");}catch(RuntimeException ignored){}
    if(own!=null&&own.controller.getSessionToken().equals(token)){render();return;}
    if(own!=null){own.close();own=null;}
    if(token!=null)try{own=new Watch(new MediaController(context,token));}catch(RuntimeException ignored){}
    render();
  }
  void refreshAccess(){
    if(!running)return;
    if(!access()||manager==null){clearExternal();unregisterSessions();render();return;}
    try{
      if(!registered){manager.addOnActiveSessionsChangedListener(sessions,listener,main);registered=true;}
      replaceExternal(manager.getActiveSessions(listener));
    }catch(RuntimeException e){clearExternal();unregisterSessions();render();}
  }
  void replaceExternal(List<MediaController> list){
    clearExternal();
    if(list!=null)for(MediaController c:list){
      if(external.size()>=64)break;
      if(c==null||context.getPackageName().equals(c.getPackageName()))continue;
      try{external.add(new Watch(c));}catch(RuntimeException ignored){}
    }
    render();
  }
  void clearExternal(){for(Watch w:external)w.close();external.clear();}
  void unregisterSessions(){if(registered){try{manager.removeOnActiveSessionsChangedListener(sessions);}catch(RuntimeException ignored){}registered=false;}}
  void render(){
    if(stock==null)return;
    String s=running&&own!=null?own.line():"";
    if(running&&s.isEmpty()&&access())for(Watch w:external){s=w.line();if(!s.isEmpty())break;}
    if(s.isEmpty())restore();else{
      if(!TextUtils.equals(stock.getText(),s))stock.setText(s);
      stock.setEllipsize(TextUtils.TruncateAt.MARQUEE);stock.setSelected(true);
    }
  }
  void restore(){if(stock!=null){if(!TextUtils.equals(stock.getText(),fallback))stock.setText(fallback);stock.setEllipsize(TextUtils.TruncateAt.END);stock.setSelected(false);}}
  void stop(){
    if(!running)return;running=false;
    context.getContentResolver().unregisterContentObserver(observer);unregisterSessions();clearExternal();
    if(own!=null){own.close();own=null;}restore();
  }
}
