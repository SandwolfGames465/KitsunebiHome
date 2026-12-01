package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.Cursor;
import android.media.session.MediaSession;
import android.net.Uri;
import android.os.*;

/** Private, ephemeral token handoff from :player to the launcher process. No persistent playback claims. */
public final class NowPlayingProvider extends ContentProvider {
  MediaSession.Token token;
  static Uri uri(Context c){return Uri.parse("content://"+c.getPackageName()+".nowplaying/session");}
  @Override public boolean onCreate(){return true;}
  @Override public synchronized Bundle call(String method,String arg,Bundle extras){
    if(Binder.getCallingUid()!=android.os.Process.myUid())throw new SecurityException();
    if("set".equals(method)){
      token=extras==null?null:(MediaSession.Token)extras.getParcelable("token");
      PlaybackPresence.set(extras==null?null:extras.getBinder("lifetime"));
      getContext().getContentResolver().notifyChange(uri(getContext()),null);
    }else if("clear".equals(method)){
      MediaSession.Token old=extras==null?null:(MediaSession.Token)extras.getParcelable("token");
      if(token!=null&&token.equals(old)){PlaybackPresence.clear(extras.getBinder("lifetime"));token=null;getContext().getContentResolver().notifyChange(uri(getContext()),null);}
    }
    Bundle b=new Bundle();b.putParcelable("token",token);return b;
  }
  @Override public Cursor query(Uri u,String[] p,String s,String[] args,String sort){return null;}
  @Override public String getType(Uri u){return null;}
  @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
  @Override public int delete(Uri u,String s,String[] args){throw new UnsupportedOperationException();}
  @Override public int update(Uri u,ContentValues v,String s,String[] args){throw new UnsupportedOperationException();}
}
