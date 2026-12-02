package com.android.cts.kitsunebihome;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=28)
public class ShizukuInstallConnectionRobolectricTest {
    @Test @Config(sdk={21,22,23}) public void pre24ReturnsUnavailableWithoutReadingContext(){
        assertNull(ShizukuInstallConnections.openAuthorized(null));
    }
    @Test(expected=IllegalStateException.class) public void bindingRejectsMainThreadBeforeProviderOrContext(){
        ShizukuInstallConnections.openAuthorized(null);
    }
    @Test public void noUnauthenticatedConstructorOrServiceComponent()throws Exception{
        try{ShizukuInstallConnection.class.getConstructor();fail();}catch(NoSuchMethodException expected){}
        assertFalse(android.app.Service.class.isAssignableFrom(ShizukuOperationService.class));
    }
}
