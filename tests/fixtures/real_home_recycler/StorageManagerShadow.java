package com.android.cts.kitsunebihome;

import android.os.Environment;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowEnvironment;

/** Robolectric API 30+ has no storage volumes, so the framework call indexes an empty array. */
@Implements(value=Environment.class)
public class StorageManagerShadow extends ShadowEnvironment {
  @Implementation protected static boolean isExternalStorageManager(){return true;}
}
