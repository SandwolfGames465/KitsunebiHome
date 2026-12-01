package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.res.AssetManager;

/** Give manifest-free legacy fixtures the same compiled production dimensions as the app. */
public class TabletTestApplication extends Application {
  @Override public void onCreate() {
    super.onCreate();
    try {
      int cookie = (Integer) AssetManager.class.getMethod("addAssetPath", String.class)
          .invoke(getResources().getAssets(), System.getProperty("tablet.resourceArchive"));
      if (cookie == 0) throw new IllegalStateException("production test resources did not load");
    } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
  }
}
