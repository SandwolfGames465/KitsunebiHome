package com.android.cts.kitsunebihome;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

/** Private change signal only. No state reads, files, network or mutation on binder/main threads. */
public final class UpdaterAvailabilityProvider extends ContentProvider {
    static Uri uri(Context c){return Uri.parse("content://"+c.getPackageName()+".updateavailability/changed");}
    static void changed(Context c){
        if(c==null)return;
        try{c.getContentResolver().notifyChange(uri(c),null);}catch(RuntimeException unavailable){}
    }
    static void ownUid(){if(Binder.getCallingUid()!=android.os.Process.myUid())throw new SecurityException();}
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        ownUid();
        if(!"changed".equals(method))throw new IllegalArgumentException("Unsupported operation");
        changed(getContext());return Bundle.EMPTY;
    }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String sort){ownUid();return null;}
    @Override public String getType(Uri u){ownUid();return null;}
    @Override public Uri insert(Uri u,ContentValues v){ownUid();throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){ownUid();throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){ownUid();throw new UnsupportedOperationException();}
}
