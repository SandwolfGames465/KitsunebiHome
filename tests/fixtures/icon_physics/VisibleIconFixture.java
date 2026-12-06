package com.android.cts.kitsunebihome;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowCanvas;
import org.robolectric.shadows.ShadowLegacyCanvas;
import org.robolectric.util.ReflectionHelpers;
/**
 * An explicitly visible test icon. LEGACY Canvas records rectangle draw calls
 * but does not paint them. Populate this fixture's target too, so real
 * output-alpha validation runs in API21 metadata/scheduler tests.
 * Native graphics tests separately exercise real rasterization and alpha checks.
 */
class VisibleIconFixture extends ColorDrawable {
  @org.robolectric.annotation.Implements(className="android.app.ApplicationPackageManager",isInAndroidSdk=false)
  public static class Defaults extends org.robolectric.shadows.ShadowApplicationPackageManager {
    @org.robolectric.annotation.Implementation protected android.graphics.drawable.Drawable getDefaultActivityIcon(){return new VisibleIconFixture(Color.BLUE);}
  }
  VisibleIconFixture(int color){super(color);}
  @Override public void draw(Canvas canvas){
    super.draw(canvas);
    ShadowCanvas shadow=Shadows.shadowOf(canvas);
    if(shadow instanceof ShadowLegacyCanvas){
      Bitmap target=ReflectionHelpers.getField(shadow,"targetBitmap");
      if(target!=null)target.eraseColor(getColor());
    }
  }
}
