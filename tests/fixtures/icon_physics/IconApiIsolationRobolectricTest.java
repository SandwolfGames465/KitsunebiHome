package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.os.Build;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,24,26,33},manifest=Config.NONE,application=TabletTestApplication.class)
public class IconApiIsolationRobolectricTest {
  Application context; Resources resources; ApplicationInfo app;
  @Before public void init(){
    context=RuntimeEnvironment.getApplication();resources=context.getResources();
    app=new ApplicationInfo();app.packageName="fixture.icons";
    app.sourceDir=System.getProperty("tablet.resourceArchive");
  }
  int id(String name,String type){int value=resources.getIdentifier(name,type,"com.android.cts.kitsunebihome");assertTrue(value!=0);return value;}
  @Test public void outerClassAndOldTypeSignaturesResolveOnEverySupportedTier() throws Exception {
    assertTrue(AppIcon.class.getDeclaredMethods().length>0);
    assertEquals(-1,AppIcon.quality(null));
    assertEquals(1000000,AppIcon.quality(new ColorDrawable(Color.BLUE)));
    for(java.lang.reflect.Method method:AppIcon.class.getDeclaredMethods()){
      assertFalse(method.getReturnType().getName().contains("Adaptive"));
      for(Class<?> type:method.getParameterTypes())assertFalse(type.getName().contains("Adaptive"));
    }
  }
  @Test public void densitySelectionAndTinySourceQualityStayUnchanged(){
    Drawable large=AppIcon.resource(resources,app,id("fixture_icon_density","mipmap"),192,160);
    assertTrue(large instanceof BitmapDrawable);
    assertEquals(192,AppIcon.quality(large));
    Drawable tiny=AppIcon.resource(resources,app,id("fixture_icon_tiny","drawable"),192,480);
    assertEquals(24,AppIcon.quality(tiny));
    assertSame(large,AppIcon.better(large,tiny));
    assertEquals(192,AppIcon.render(tiny,192).getWidth());
  }
  @Test public void missingResourcesAndRecursionLimitRetainNullFallback(){
    assertNull(AppIcon.resource(resources,app,0,192,160));
    assertNull(AppIcon.resource(resources,app,id("fixture_icon_density","mipmap"),192,160,9));
  }
  @Test public void ordinaryXmlStaysVectorAndDoesNotBecomeAdaptive(){
    int vector=id("fixture_icon_vector","drawable");
    assertTrue(AppIcon.xmlResource(resources,vector));
    assertTrue(AppIcon.resource(resources,app,vector,192,480) instanceof VectorDrawable);
  }
  @Test @Config(sdk={26,33})
  public void versionedAdaptiveHelperKeepsLayerQualityAndRendering(){
    Drawable source=AppIcon.resource(resources,app,id("fixture_icon_adaptive_tiny","drawable"),192,480);
    assertTrue(source instanceof AdaptiveIconDrawable);
    assertEquals(24,AppIcon.quality(source));
    assertEquals(192,AppIcon.render(source,192).getWidth());
  }
  @Test @Config(sdk=33)
  public void api33ResourceAndDrawRetainTheMonochromeLayer(){
    Drawable source=AppIcon.resource(resources,app,id("fixture_icon_monochrome","drawable"),192,480);
    assertTrue(source instanceof AdaptiveIconDrawable);
    AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)source;
    assertNotNull(adaptive.getMonochrome());
    assertEquals(24,AppIcon.quality(adaptive.getMonochrome()));
    // Rendering must traverse the API33 clamping branch without changing the selected source.
    assertEquals(192,AppIcon.render(source,192).getWidth());
    assertNotNull(adaptive.getMonochrome());
  }
}
