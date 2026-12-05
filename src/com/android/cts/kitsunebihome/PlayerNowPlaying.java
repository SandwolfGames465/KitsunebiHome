package com.android.cts.kitsunebihome;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.Bundle;

/** Metadata surface for the existing VLC owner, not a playback engine. */
final class PlayerNowPlaying {
  final Context context; MediaSession session;
  final PlayerWorker worker = new PlayerWorker("player-session");
  String lastTitle="",lastArtist="",lastAlbum=""; int lastState=-1;
  volatile boolean closed;
  android.os.IBinder lifetime;
  PlayerNowPlaying(Context c) {
    context = c.getApplicationContext();
    worker.submit("init", new Runnable() { public void run() {
      if (closed) return;
      checkWorker();
      lifetime = LauncherProbe.lifetime(context); session = new MediaSession(context, "KitsunebiHome");
      Bundle b = new Bundle(); b.putParcelable("token", session.getSessionToken()); b.putBinder("lifetime", lifetime);
      try { context.getContentResolver().call(NowPlayingProvider.uri(context), "set", null, b); } catch (RuntimeException ignored) { }
    }});
  }
  void update(final boolean playing, final String title, final String artist, final String album, final long position) {
    if (closed) return;
    worker.submit("update", new Runnable() { public void run() {
      if (!closed && session != null) updateOnWorker(playing, title, artist, album, position);
    }});
  }
  void updateOnWorker(boolean playing,String title,String artist,String album,long position) {
    checkWorker();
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
  void checkWorker() {
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
      throw new IllegalStateException("MediaSession work must not run on main");
  }
  void close() {
    if (closed) return;
    closed = true; worker.clear();
    worker.submit("close", new Runnable() { public void run() {
      try {
        checkWorker();
        if (session == null) return;
        Bundle b = new Bundle(); b.putParcelable("token", session.getSessionToken()); b.putBinder("lifetime", lifetime);
        try { context.getContentResolver().call(NowPlayingProvider.uri(context), "clear", null, b); } catch (RuntimeException ignored) { }
        session.release(); session = null;
      } finally { worker.close(); }
    }});
  }
}
