package com.android.cts.kitsunebihome;
import android.app.*;import android.content.pm.*;import android.content.res.*;import android.graphics.drawable.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk={21,24},manifest=Config.NONE,application=TabletTestApplication.class)
public class IconRecoveryCompatRobolectricTest{
 @Test public void recoverySignaturesDoNotExposeNewerFrameworkTypes(){for(java.lang.reflect.Method m:AppIcon.class.getDeclaredMethods()){assertFalse(m.getReturnType().getName().contains("Adaptive"));for(Class<?> t:m.getParameterTypes())assertFalse(t.getName().contains("Adaptive"));}}
 @Test public void bitmapWrapperResolvesToUnscaledPixelsOnLegacyApis(){Application c=RuntimeEnvironment.getApplication();Resources r=c.getResources();int id=r.getIdentifier("fixture_icon_wrapper","drawable","com.android.cts.kitsunebihome");assertTrue(id!=0);ApplicationInfo a=new ApplicationInfo();a.sourceDir="/no-base.apk";Drawable d=AppIcon.resource(r,a,id,144,480);assertTrue(d instanceof BitmapDrawable);assertEquals(24,((BitmapDrawable)d).getBitmap().getWidth());assertNull(AppIcon.unscaled(r,id,9));}
 @Test public void renderIdentityInvalidatesEarlierTransparentDiskSuccesses(){assertEquals("AppIcon-v2-visible-recovery-no-upscale",AppIconDiskCache.RENDERER);}
}
