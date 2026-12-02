package com.android.cts.kitsunebihome;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.Bundle;

/** Metadata surface for the existing VLC owner, not a playback engine. */
final class PlayerNowPlaying {
  final Context context; final MediaSession session;
  String lastTitle="",lastArtist="",lastAlbum=""; int lastState=-1;
  boolean closed;
  final android.os.IBinder lifetime;
  PlayerNowPlaying(Context c){
    context=c;lifetime=LauncherProbe.lifetime(c);session=new MediaSession(c,"KitsunebiHome");
    Bundle b=new Bundle();b.putParcelable("token",session.getSessionToken());b.putBinder("lifetime",lifetime);
    try{c.getContentResolver().call(NowPlayingProvider.uri(c),"set",null,b);}catch(RuntimeException ignored){}
  }
  void update(boolean playing,String title,String artist,String album,long position) {
    if(closed)return;
    title=NowPlaying.clean(title);artist=NowPlaying.clean(artist);album=NowPlaying.clean(album);
    if(!title.equals(lastTitle)||!artist.equals(lastArtist)||!album.equals(lastAlbum)){
      lastTitle=title;lastArtist=artist;lastAlbum=album;
      session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
          .putString(MediaMetadata.METADATA_KEY_ARTIST,artist).putString(MediaMetadata.METADATA_KEY_ALBUM,album).build());
    }
    int state=playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED;
    if(state!=lastState){lastState=state;session.setPlaybackState(new PlaybackState.Builder().setState(state,Math.max(0,position),playing?1:0).build());session.setActive(playing);}
  }
  void close(){
    if(closed)return;closed=true;
    Bundle b=new Bundle();b.putParcelable("token",session.getSessionToken());b.putBinder("lifetime",lifetime);
    try{context.getContentResolver().call(NowPlayingProvider.uri(context),"clear",null,b);}catch(RuntimeException ignored){}
    session.release();
  }
}
