package com.android.cts.kitsunebihome;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowProcess;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class ShizukuOperationServiceRobolectricTest {
    @Test @Config(sdk={21,22,23}) public void olderApiReturnsUnavailableWithoutTouchingContext(){
        assertNull(BackendOperationConnections.bindAuthorizedShizuku(null));
    }
    @Test(expected=IllegalStateException.class) public void bindingCannotTouchProviderOnMainThread(){
        BackendOperationConnections.bindAuthorizedShizuku(null);
    }
    @Test(expected=SecurityException.class) public void serviceRejectsForeignContextEvenUnderRoot(){
        ShadowProcess.setUid(0);
        new ShizukuOperationService(RuntimeEnvironment.getApplication());
    }
    @Test public void noUnverifiedNoArgFallback()throws Exception{
        try{ShizukuOperationService.class.getConstructor();fail("Ungated constructor");}
        catch(NoSuchMethodException expected){}
    }
}
