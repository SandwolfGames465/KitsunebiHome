package com.android.cts.kitsunebihome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

/** API21-loadable shim, also disabled by resource below 24. No Shizuku types in outer signatures. */
public final class BackendShizukuProvider extends ContentProvider {
  private ContentProvider delegate;
  public boolean onCreate() {
    if(Build.VERSION.SDK_INT<24) return false;
    ProviderInfo info=new ProviderInfo();
    info.authority=getContext().getPackageName()+".shizuku";
    info.exported=true; info.multiprocess=false;
    delegate=Api24.create(getContext(),info);
    return true;
  }
  public Bundle call(String method,String arg,Bundle extras) {
    if(Build.VERSION.SDK_INT<24 || delegate==null) return null;
    return delegate.call(method,arg,extras);
  }
  public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
  public String getType(Uri u){return null;}
  public Uri insert(Uri u,ContentValues v){return null;}
  public int delete(Uri u,String s,String[] a){return 0;}
  public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
  private static final class Api24 {
    static ContentProvider create(android.content.Context c,ProviderInfo info) {
      rikka.shizuku.ShizukuProvider.disableAutomaticSuiInitialization();
      ContentProvider p=new rikka.shizuku.ShizukuProvider();
      p.attachInfo(c,info);
      return p;
    }
  }
}
